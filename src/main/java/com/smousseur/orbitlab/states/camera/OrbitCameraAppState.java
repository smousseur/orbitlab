package com.smousseur.orbitlab.states.camera;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.AnalogListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.input.controls.MouseAxisTrigger;
import com.jme3.input.controls.MouseButtonTrigger;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.view.FocusView;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.app.view.ViewMode;
import com.smousseur.orbitlab.engine.OrbitCameraConfig;
import com.smousseur.orbitlab.engine.view.JmeVectorAdapter;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Blender-like orbit camera using a turntable model for 3D scene navigation.
 *
 * <p>Supports the following interaction modes:
 *
 * <ul>
 *   <li>Right mouse button (MMB) drag: orbit around the pivot point
 *   <li>Shift + MMB drag: pan (translates the pivot in the screen plane)
 *   <li>Mouse wheel: dolly zoom (exponential distance scaling)
 * </ul>
 *
 * <p>A wheel turn or a right press over a free window or a modal belongs to the UI and is ignored.
 * Only the press counts: a drag started in the scene goes on when the cursor crosses a window.
 *
 * <p>The camera orbits around a target pivot, which can be set as a {@link Spatial} or a {@code
 * Supplier<Vector3f>} providing world-space coordinates. If the target is null or contains
 * non-finite coordinates, the camera falls back to the provided fallback pivot supplier. The field
 * of view adapts dynamically based on the zoom level, narrowing when close and widening when far.
 *
 * <p><b>The planets and the solar system are looked at north up; a followed object is not.</b> In
 * spacecraft view the orientation is counted in the frame of the place the object is at ({@link
 * FollowedView}): its vertical is up on the screen, and a camera nobody touches keeps its place
 * around the object while it goes round its planet. It also stays over the ground ({@link
 * GroundStop}), whether the user pushes it down or the object comes down.
 */
public final class OrbitCameraAppState extends BaseAppState
    implements ActionListener, AnalogListener {

  static final String ACTION_MMB = "orbitcam.mmb";
  static final String ACTION_SHIFT = "orbitcam.shift";

  static final String ANALOG_MOUSE_X_POS = "orbitcam.mouseX+";
  private static final String ANALOG_MOUSE_X_NEG = "orbitcam.mouseX-";
  static final String ANALOG_MOUSE_Y_POS = "orbitcam.mouseY+";
  private static final String ANALOG_MOUSE_Y_NEG = "orbitcam.mouseY-";

  static final String ANALOG_WHEEL_UP = "orbitcam.wheelUp";
  static final String ANALOG_WHEEL_DOWN = "orbitcam.wheelDown";

  private final OrbitCameraConfig config;
  private final Supplier<Vector3f> fallbackPivotWorldSupplier;
  private final BooleanSupplier uiWantsMouse;
  private final BooleanSupplier cursorOverUi;
  private final BooleanSupplier rightButtonDown;

  private InputManager inputManager;
  private Camera cam;

  private Spatial targetSpatial;
  private Supplier<Vector3f> targetWorldSupplier;

  /**
   * What the camera is placed about while a transition plays; {@code null} the rest of the time.
   */
  private Supplier<CameraReference> flight;

  /** The view of the object followed, in spacecraft view. */
  private final FollowedView followed = new FollowedView();

  /** The object as it was last seen while followed; {@code null} in every other view. */
  private FollowedSight sight;

  /** What the camera was last placed about. */
  private CameraReference reference = CameraReference.northUp(new Vector3f());

  private boolean mmbDown;
  private boolean shiftDown;

  private float yawRad;
  private float pitchRad;

  private final ApplicationContext context;

  /** Dynamic minimum far plane, applied after adaptive frustum calculation. */
  private volatile float farFloor = 0f;

  /**
   * Creates a new orbit camera state.
   *
   * @param context the context
   * @param fallbackPivotWorldSupplier supplier for the fallback pivot position in world space, used
   *     when no target is set or the target position is invalid
   * @param uiWantsMouse supplier that returns {@code true} when the UI is capturing mouse input,
   *     causing the camera to ignore mouse events
   * @param cursorOverUi supplier that returns {@code true} when the cursor is over a window or a
   *     modal, read on a wheel turn and on a right press only: unlike {@code uiWantsMouse}, it does
   *     not stop a drag already in progress
   * @param rightButtonDown supplier that returns {@code true} while the right button is held, read
   *     on every update to end a drag whose release the UI consumed
   */
  public OrbitCameraAppState(
      ApplicationContext context,
      Supplier<Vector3f> fallbackPivotWorldSupplier,
      BooleanSupplier uiWantsMouse,
      BooleanSupplier cursorOverUi,
      BooleanSupplier rightButtonDown) {
    this.context = Objects.requireNonNull(context, "context");
    this.config = Objects.requireNonNull(context.getEngineConfig().orbitCamera(), "config");
    this.fallbackPivotWorldSupplier =
        Objects.requireNonNull(fallbackPivotWorldSupplier, "fallbackPivotWorldSupplier");
    this.uiWantsMouse = Objects.requireNonNull(uiWantsMouse, "uiWantsMouse");
    this.cursorOverUi = Objects.requireNonNull(cursorOverUi, "cursorOverUi");
    this.rightButtonDown = Objects.requireNonNull(rightButtonDown, "rightButtonDown");

    reset();
  }

  /**
   * Sets the camera's orbit target to a scene spatial. The camera will orbit around the spatial's
   * world translation. Clears any previously set supplier-based target.
   *
   * @param spatial the spatial to orbit around
   */
  public void setTarget(Spatial spatial) {
    this.targetSpatial = spatial;
    this.targetWorldSupplier = null;
  }

  /**
   * Sets the camera's orbit target to a dynamic world-space position supplier. The camera will
   * orbit around the position returned by the supplier each frame. Clears any previously set
   * spatial-based target.
   *
   * @param pivotWorldSupplier supplier providing the pivot position in world space
   */
  private void setTarget(Supplier<Vector3f> pivotWorldSupplier) {
    this.targetWorldSupplier = pivotWorldSupplier;
    this.targetSpatial = null;
  }

  /**
   * Clears the current orbit target. The camera will fall back to the fallback pivot supplier until
   * a new target is set.
   */
  public void clearTarget() {
    this.targetSpatial = null;
    this.targetWorldSupplier = null;
  }

  /**
   * Hands the camera over to a transition: until {@link #land()}, it is placed about what the
   * transition says, orientation included.
   *
   * @param about what to place the camera about, read on every frame
   */
  void fly(Supplier<CameraReference> about) {
    this.flight = Objects.requireNonNull(about, "about");
  }

  /** Takes the camera back from a transition, on whatever the focus is now. */
  void land() {
    this.flight = null;
    clearTarget();
  }

  /**
   * Returns a copy of the last computed pivot position in world space.
   *
   * @return a clone of the pivot world position vector
   */
  public Vector3f pivotWorldPosition() {
    return reference.pivot().clone();
  }

  /**
   * Where the camera stands around its pivot, as last drawn.
   *
   * @return the offset from the pivot, in the world's axes, in solar units
   */
  Vector3f offsetFromPivot() {
    return offsetDirection().multLocal(context.focusView().getCameraDistance());
  }

  /** The camera's attitude, as last drawn. */
  Quaternion attitude() {
    return cam == null ? new Quaternion() : cam.getRotation().clone();
  }

  /**
   * Whether the user is moving the camera by hand: the right button is held, which turns it, or
   * pans it with shift. Read by the hover, which freezes for the duration so that an icon or an
   * orbit sweeping under a still cursor does not light up.
   *
   * @return {@code true} while the right button drags the camera
   */
  public boolean isRotating() {
    return mmbDown;
  }

  /**
   * Returns the camera's current turntable orientation, counted in the frame of what it looks at:
   * north up for a planet, the local vertical up for a followed object.
   *
   * @return the current yaw and pitch
   */
  public CameraOrientation orientation() {
    return new CameraOrientation(yawRad, pitchRad);
  }

  /**
   * Sets the camera's turntable orientation, clamping the pitch to the configured limits.
   *
   * <p>Driven frame by frame by {@link CameraTransitionAppState} while a transition plays; the
   * mouse is locked out for the duration, so the two never write it on the same frame.
   *
   * @param orientation the orientation to apply
   */
  public void setOrientation(CameraOrientation orientation) {
    this.yawRad = orientation.yawRad();
    this.pitchRad =
        FastMath.clamp(orientation.pitchRad(), config.pitchMinRad(), config.pitchMaxRad());
  }

  /**
   * Resets the camera orientation and distance to their default values as defined by the
   * configuration and by {@link CameraOrientation#defaults()}.
   */
  public void reset() {
    setOrientation(CameraOrientation.defaults());
    float distance =
        FastMath.clamp(config.defaultDistance(), config.minDistance(), config.maxDistance());
    context.focusView().setCameraDistance(distance);
  }

  @Override
  protected void initialize(Application app) {
    this.inputManager = app.getInputManager();
    this.cam = app.getCamera();
    registerInputs();

    // Apply initial pose immediately
    readReference(0f);
    applyCameraPose();
    applyFrustum();
  }

  @Override
  protected void cleanup(Application app) {
    unregisterInputs();
    inputManager = null;
    cam = null;
  }

  @Override
  protected void onEnable() {
    // nothing special
  }

  @Override
  protected void onDisable() {
    // Release any active drag state when disabled
    mmbDown = false;
    shiftDown = false;
  }

  @Override
  public void update(float tpf) {
    mmbDown = mmbDown && rightButtonDown.getAsBoolean();
    if (cam == null) {
      return;
    }
    // Always keep pose consistent with moving targets (planets, origin shifting, etc.)
    readReference(tpf);
    applyCameraPose();
    applyFrustum();
  }

  @Override
  public void onAction(String name, boolean isPressed, float tpf) {
    if (uiWantsMouse.getAsBoolean()) {
      // If UI captures mouse, drop drag states to avoid "stuck" camera.
      mmbDown = false;
      shiftDown = false;
      return;
    }

    switch (name) {
      case ACTION_MMB -> mmbDown = isPressed && !cursorOverUi.getAsBoolean();
      case ACTION_SHIFT -> shiftDown = isPressed;
      default -> {
        // ignore
      }
    }
  }

  @Override
  public void onAnalog(String name, float value, float tpf) {
    if (uiWantsMouse.getAsBoolean()) {
      return;
    }

    // Wheel zoom must work without holding MMB.
    if (ANALOG_WHEEL_UP.equals(name) || ANALOG_WHEEL_DOWN.equals(name)) {
      if (cursorOverUi.getAsBoolean()) {
        return;
      }
      applyWheelZoom(name, value);
      applyCameraPose();
      applyFrustum();
      return;
    }

    // Orbit/pan require MMB down.
    if (!mmbDown) {
      return;
    }

    boolean panning = shiftDown;
    boolean orbiting = !shiftDown;

    float dx = 0f;
    float dy = 0f;

    switch (name) {
      case ANALOG_MOUSE_X_POS -> dx = +value;
      case ANALOG_MOUSE_X_NEG -> dx = -value;
      case ANALOG_MOUSE_Y_POS -> dy = +value;
      case ANALOG_MOUSE_Y_NEG -> dy = -value;
      default -> {
        return;
      }
    }

    if (orbiting) {
      orbitByMouseDelta(dx, dy);
      applyCameraPose();
      applyFrustum();
    } else if (panning) {
      panByMouseDelta(dx, dy);
      applyCameraPose();
      applyFrustum();
    }
  }

  /**
   * Sets a minimum floor for the far clip plane. The adaptive frustum will never produce a far
   * value below this floor. Set to 0 to disable.
   *
   * @param farFloor minimum far clip plane in world units
   */
  public void setFarFloor(float farFloor) {
    this.farFloor = Math.max(0f, farFloor);
  }

  private void applyWheelZoom(String name, float value) {
    if (uiWantsMouse.getAsBoolean()) {
      return;
    }

    float wheelDelta = 0f;
    if (ANALOG_WHEEL_UP.equals(name)) {
      wheelDelta = +value;
    } else if (ANALOG_WHEEL_DOWN.equals(name)) {
      wheelDelta = -value;
    }

    // Convention: wheel up = zoom in (distance decreases)
    if (config.invertZoom()) {
      wheelDelta = -wheelDelta;
    }

    // Many platforms send very small wheel deltas (smooth scrolling / trackpads),
    // which makes zoom feel "dead". Snap tiny deltas to a single "tick".
    float abs = Math.abs(wheelDelta);
    if (abs > 0f && abs < 0.10f) {
      wheelDelta = Math.signum(wheelDelta);
    }

    // Exponential dolly
    float distance = context.focusView().getCameraDistance();
    double scale = Math.exp(-wheelDelta * config.zoomSpeed());
    float next = (float) (distance * scale);
    setOrientation(orientationOverTheGround());
    context
        .focusView()
        .setCameraDistance(FastMath.clamp(next, config.minDistance(), config.maxDistance()));
    setOrientation(orientationOverTheGround());
  }

  private void orbitByMouseDelta(float dx, float dy) {
    // From where the camera is, which the ground may have raised since the last move: the mouse
    // would otherwise have to make up for it before the view followed it again.
    setOrientation(orientationOverTheGround());
    // dx/dy are in "analog units" from input system; treat as pixels-ish.
    setOrientation(
        new CameraOrientation(
            yawRad - dx * config.rotateSpeedRadPerPixel(),
            pitchRad + dy * config.rotateSpeedRadPerPixel()));
    setOrientation(orientationOverTheGround());
  }

  private void panByMouseDelta(float dx, float dy) {
    // Pan in screen plane (camera right/up), speed scales with distance.
    Vector3f right = cam.getLeft().negate(); // JME stores left; right = -left
    Vector3f up = cam.getUp();

    float panSpeed = config.panFactor() * context.focusView().getCameraDistance();

    // Mouse Y is usually inverted vs screen; keep it feeling "editor-like".
    Vector3f delta = right.mult(dx * panSpeed).addLocal(up.mult(-dy * panSpeed));

    if (sight != null) {
      followed.pan(delta);
      keepThePivotOverTheGround();
      reference = followedReference();
    } else {
      setPivotWorldDirect(computePivotWorld().addLocal(delta));
      readReference(0f);
    }
  }

  /**
   * Raises what the user moved aside of the object when it has gone under the ground, by the mouse
   * or because the object is coming down: there would be no place around it to look at it from. It
   * may stay as low as the object itself is, which lies on the ground once landed.
   */
  private void keepThePivotOverTheGround() {
    GroundStop aside = sight.ground(followed.pivot());
    double least =
        Math.min(GroundStop.CLEARANCE_METERS, sight.heightOverTheGround(followed.onTheObject()));
    double missing = least - aside.pivotHeight();
    if (missing > 0.0) {
      followed.pan(
          JmeVectorAdapter.toVector3f(aside.pivot().normalize())
              .multLocal((float) (missing / RenderContext.SOLAR_METERS_PER_UNIT)));
    }
  }

  private void setPivotWorldDirect(Vector3f newPivotWorld) {
    // When panning, we need a mutable pivot. Switching to a supplier target keeps it simple:
    Vector3f stored = newPivotWorld.clone();
    setTarget(() -> stored);
  }

  /**
   * Reads what the camera is placed about this frame: the transition that plays, the object
   * followed, or the pivot of the planet and solar views. An object whose trajectory is being
   * recomputed is nowhere to be read: the camera stays where it is until it is back, or at the
   * centre of the frame when it has just been flown to.
   */
  private void readReference(float tpf) {
    if (flight != null) {
      sight = null;
      followed.stop();
      reference = flight.get();
      return;
    }
    FocusView focus = context.focusView();
    if (focus.getMode() == ViewMode.SPACECRAFT) {
      FollowedSight seen = FollowedSight.of(context, focus.getFocusedObject()).orElse(null);
      if (seen != null) {
        sight = seen;
        followed.follow(seen.subject(followed.horizon()), tpf);
        keepThePivotOverTheGround();
        reference = followedReference();
      } else if (sight == null) {
        reference = CameraReference.northUp(new Vector3f());
      }
      return;
    }
    if (sight != null) {
      // The focus was dropped without a flight, its mission being gone: the camera keeps the side
      // it looked from, counted in the frame of the view it falls back to.
      setOrientation(LocalHorizon.WORLD.orientationOf(offsetDirection()));
      sight = null;
      followed.stop();
    }
    reference = CameraReference.northUp(computePivotWorld());
  }

  private CameraReference followedReference() {
    return CameraReference.following(
        followed.pivot(), followed.horizon(), sight.ground(followed.pivot()));
  }

  /** The orientation to draw: the one chosen, raised if it would take the camera underground. */
  private CameraOrientation orientationOverTheGround() {
    GroundStop ground = reference.ground();
    return ground == null
        ? orientation()
        : ground.above(reference.horizon(), orientation(), distanceMeters());
  }

  private double distanceMeters() {
    return context.focusView().getCameraDistance() * RenderContext.SOLAR_METERS_PER_UNIT;
  }

  private Vector3f offsetDirection() {
    return reference.horizon().toWorld(orientationOverTheGround().offsetDirection());
  }

  private void applyCameraPose() {
    Vector3f pivot = reference.pivot();
    cam.setLocation(pivot.add(offsetFromPivot()));
    cam.lookAt(pivot, reference.horizon().up());
    if (reference.departure() != null && reference.turned() < 1f) {
      cam.setRotation(
          new Quaternion()
              .slerp(reference.departure(), cam.getRotation(), reference.turned())
              .normalizeLocal());
    }
  }

  /**
   * Writes the far camera's frustum for the current distance — near plane, far plane and adaptive
   * field of view, in the single call {@link FarFrustum#applyTo} makes. Every path that moves the
   * camera ends here; see {@link FarFrustum} for why the three cannot be written separately.
   */
  private void applyFrustum() {
    FarFrustum.of(config, context.focusView().getCameraDistance(), farFloor).applyTo(cam);
  }

  private Vector3f computePivotWorld() {
    Vector3f pivot = null;

    if (targetWorldSupplier != null) {
      pivot = targetWorldSupplier.get();
    } else if (targetSpatial != null) {
      pivot = targetSpatial.getWorldTranslation();
    }

    if (pivot == null
        || !Float.isFinite(pivot.x)
        || !Float.isFinite(pivot.y)
        || !Float.isFinite(pivot.z)) {
      pivot = fallbackPivotWorldSupplier.get();
    }
    if (pivot == null
        || !Float.isFinite(pivot.x)
        || !Float.isFinite(pivot.y)
        || !Float.isFinite(pivot.z)) {
      pivot = Vector3f.ZERO;
    }
    return pivot.clone();
  }

  private void registerInputs() {
    // Buttons / modifiers
    inputManager.addMapping(ACTION_MMB, new MouseButtonTrigger(MouseInput.BUTTON_RIGHT));
    inputManager.addMapping(
        ACTION_SHIFT, new KeyTrigger(KeyInput.KEY_LSHIFT), new KeyTrigger(KeyInput.KEY_RSHIFT));

    // Mouse move (split into + and - so we can reconstruct dx/dy cleanly)
    inputManager.addMapping(ANALOG_MOUSE_X_POS, new MouseAxisTrigger(MouseInput.AXIS_X, false));
    inputManager.addMapping(ANALOG_MOUSE_X_NEG, new MouseAxisTrigger(MouseInput.AXIS_X, true));
    inputManager.addMapping(ANALOG_MOUSE_Y_POS, new MouseAxisTrigger(MouseInput.AXIS_Y, false));
    inputManager.addMapping(ANALOG_MOUSE_Y_NEG, new MouseAxisTrigger(MouseInput.AXIS_Y, true));

    // Wheel
    inputManager.addMapping(ANALOG_WHEEL_UP, new MouseAxisTrigger(MouseInput.AXIS_WHEEL, false));
    inputManager.addMapping(ANALOG_WHEEL_DOWN, new MouseAxisTrigger(MouseInput.AXIS_WHEEL, true));

    inputManager.addListener(this, ACTION_MMB, ACTION_SHIFT);

    inputManager.addListener(
        this,
        ANALOG_MOUSE_X_POS,
        ANALOG_MOUSE_X_NEG,
        ANALOG_MOUSE_Y_POS,
        ANALOG_MOUSE_Y_NEG,
        ANALOG_WHEEL_UP,
        ANALOG_WHEEL_DOWN);
  }

  private void unregisterInputs() {
    if (inputManager == null) {
      return;
    }

    inputManager.removeListener(this);

    // Safe even if already removed
    inputManager.deleteMapping(ACTION_MMB);
    inputManager.deleteMapping(ACTION_SHIFT);

    inputManager.deleteMapping(ANALOG_MOUSE_X_POS);
    inputManager.deleteMapping(ANALOG_MOUSE_X_NEG);
    inputManager.deleteMapping(ANALOG_MOUSE_Y_POS);
    inputManager.deleteMapping(ANALOG_MOUSE_Y_NEG);

    inputManager.deleteMapping(ANALOG_WHEEL_UP);
    inputManager.deleteMapping(ANALOG_WHEEL_DOWN);
  }
}
