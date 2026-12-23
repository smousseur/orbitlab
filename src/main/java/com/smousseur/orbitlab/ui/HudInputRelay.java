package com.smousseur.orbitlab.ui;

import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.simsilica.lemur.event.DefaultRawInputListener;
import com.smousseur.orbitlab.app.HudWindows;
import com.smousseur.orbitlab.app.WindowPlaces;
import com.smousseur.orbitlab.ui.form.WindowDragHandler;
import java.util.Objects;
import java.util.Optional;

/**
 * Brings a free window to the front when it is pressed, and drags it while the left ALT key is
 * held.
 *
 * <p>It is a raw input listener registered <em>before</em> Lemur's, because Lemur consumes the
 * events it uses: ahead of it the relay sees every event and may consume the few it needs. A window
 * is found by a ray cast into the GUI frame from the cursor, the way Lemur casts its own, and the
 * first geometry hit decides alone, so a window never reacts through something drawn in front of
 * it.
 *
 * <p>Geometries that are hidden are skipped, since a ray ignores cull hints. What is under {@code
 * modalNode} without being a window is never moved: a press on it is only told to the window list,
 * which puts the modal back in front of the help. Anything that is neither a window nor a modal is
 * left to Lemur untouched.
 *
 * <p>ALT only arms the drag. The press that starts it is consumed, and so is the matching release,
 * and nothing else is: a release with no consumed press before it, such as the one Windows sends
 * late after a focus loss, goes through. The drag itself ends only on the release or when the
 * window closes, so releasing ALT first does not drop the window. No key is ever consumed.
 *
 * <p>The right button is only watched, never consumed: see {@link #isRightButtonDown()}.
 */
public final class HudInputRelay extends DefaultRawInputListener {

  private static final float RAY_ORIGIN_Z = 1000f;

  private enum Kind {
    NONE,
    WINDOW,
    MODAL
  }

  private record Hit(Kind kind, Spatial root) {
    static final Hit NONE = new Hit(Kind.NONE, null);
  }

  private Node guiFrame;
  private Node modalNode;
  private HudWindows windows;
  private WindowPlaces places;
  private Camera camera;

  private boolean altDown;
  private boolean rightDown;
  private boolean pressConsumed;
  private Spatial draggedRoot;
  private Vector3f rootAtStart;
  private int cursorXAtStart;
  private int cursorYAtStart;

  /**
   * Starts relaying. Before this call the relay only follows ALT and the right button, and touches
   * no event.
   *
   * @param guiFrame the node every GUI surface hangs under, which the ray is cast into
   * @param modalNode the node modals live in, a descendant of {@code guiFrame}
   * @param windows the window list that holds the order
   * @param places where a window is kept each time it is dragged
   * @param camera the GUI camera, for the bounds of a drag
   */
  public void connect(
      Node guiFrame, Node modalNode, HudWindows windows, WindowPlaces places, Camera camera) {
    this.guiFrame = Objects.requireNonNull(guiFrame, "guiFrame");
    this.modalNode = Objects.requireNonNull(modalNode, "modalNode");
    this.windows = Objects.requireNonNull(windows, "windows");
    this.places = Objects.requireNonNull(places, "places");
    this.camera = Objects.requireNonNull(camera, "camera");
  }

  /**
   * Tells whether a point of the screen is over a free window or a modal, the places where the
   * mouse wheel must not zoom the scene and a right press must not turn it.
   *
   * @param x cursor x in pixels
   * @param y cursor y in pixels
   * @return {@code true} over a window or a modal; always {@code false} before {@link #connect}
   */
  public boolean isOverWindowOrModal(float x, float y) {
    return hit(x, y).kind() != Kind.NONE;
  }

  /**
   * Tells whether the right button is held. The input mappings cannot: Lemur also delivers a
   * release to the element under the cursor, and a row or a button consumes it, so a drag released
   * there would never end for them.
   *
   * @return {@code true} from the press to the release, wherever each happens
   */
  public boolean isRightButtonDown() {
    return rightDown;
  }

  @Override
  public void onKeyEvent(KeyInputEvent event) {
    if (event.getKeyCode() == KeyInput.KEY_LMENU && !event.isRepeating()) {
      altDown = event.isPressed();
    }
  }

  @Override
  public void onMouseButtonEvent(MouseButtonEvent event) {
    if (event.getButtonIndex() == MouseInput.BUTTON_RIGHT) {
      rightDown = event.isPressed();
    }
    if (guiFrame == null || event.getButtonIndex() != MouseInput.BUTTON_LEFT) {
      return;
    }
    if (event.isPressed()) {
      onLeftPress(event);
    } else if (pressConsumed) {
      pressConsumed = false;
      draggedRoot = null;
      event.setConsumed();
    }
  }

  private void onLeftPress(MouseButtonEvent event) {
    pressConsumed = false;
    draggedRoot = null;
    Hit hit = hit(event.getX(), event.getY());
    if (hit.kind() == Kind.MODAL) {
      windows.pressModal(event.getX(), event.getY());
    }
    if (hit.kind() != Kind.WINDOW) {
      return;
    }
    windows.bringToFront(HudWindowRoot.nameOf(hit.root()));
    if (!altDown) {
      return;
    }
    pressConsumed = true;
    draggedRoot = hit.root();
    rootAtStart = hit.root().getLocalTranslation().clone();
    cursorXAtStart = event.getX();
    cursorYAtStart = event.getY();
    event.setConsumed();
  }

  @Override
  public void onMouseMotionEvent(MouseMotionEvent event) {
    if (draggedRoot == null) {
      return;
    }
    if (!windows.isOpen(HudWindowRoot.nameOf(draggedRoot))) {
      draggedRoot = null;
      return;
    }
    Vector3f before = draggedRoot.getLocalTranslation().clone();
    draggedRoot.setLocalTranslation(
        rootAtStart.x + (event.getX() - cursorXAtStart),
        rootAtStart.y + (event.getY() - cursorYAtStart),
        draggedRoot.getLocalTranslation().z);
    WindowDragHandler.clamp(
        draggedRoot,
        camera.getWidth(),
        camera.getHeight(),
        HudWindowRoot.headerHeightOf(draggedRoot));
    if (!before.equals(draggedRoot.getLocalTranslation())) {
      HudWindowRoot.keep(draggedRoot, places);
    }
  }

  private Hit hit(float x, float y) {
    if (guiFrame == null) {
      return Hit.NONE;
    }
    CollisionResults results = new CollisionResults();
    Ray ray = new Ray(new Vector3f(x, y, RAY_ORIGIN_Z), Vector3f.UNIT_Z.negate());
    guiFrame.collideWith(ray, results);
    for (CollisionResult result : results) {
      if (!isHidden(result.getGeometry())) {
        return classify(result.getGeometry());
      }
    }
    return Hit.NONE;
  }

  private Hit classify(Spatial geometry) {
    Optional<Spatial> window = HudWindowRoot.containing(geometry);
    if (window.isPresent()) {
      return new Hit(Kind.WINDOW, window.get());
    }
    return isUnderModalNode(geometry) ? new Hit(Kind.MODAL, null) : Hit.NONE;
  }

  private static boolean isHidden(Spatial spatial) {
    for (Spatial current = spatial; current != null; current = current.getParent()) {
      if (current.getLocalCullHint() == CullHint.Always) {
        return true;
      }
    }
    return false;
  }

  private boolean isUnderModalNode(Spatial spatial) {
    for (Spatial current = spatial; current != null; current = current.getParent()) {
      if (current == modalNode) {
        return true;
      }
    }
    return false;
  }
}
