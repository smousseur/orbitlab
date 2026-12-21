package com.smousseur.orbitlab.states.camera;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.view.FocusView;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.app.view.TransitionTarget;
import com.smousseur.orbitlab.app.view.ViewMode;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.CameraTransitionConfig;
import com.smousseur.orbitlab.engine.scene.PlanetRadius;
import com.smousseur.orbitlab.engine.scene.graph.SceneGraph;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.states.mission.MissionRenderer;
import java.util.Objects;
import java.util.Optional;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Animates the camera between focus states instead of cutting to them.
 *
 * <p>Every way of changing the focus — the {@code R} key, clicking a planet, clicking a mission's
 * spacecraft — goes through one of the {@code requestXxx} methods rather than mutating {@link
 * FocusView} directly. That is what centralises the two guards this state owns: a request while a
 * transition is already in flight is dropped, and so is a request for the focus already in effect.
 *
 * <p><b>The focus state itself is left untouched until the very last frame.</b> {@code FocusView}
 * decides which body {@link FloatingOriginAppState} centres the rendered frame on, and switching it
 * mid-animation would move the ground under the interpolation. Only the pivot and the distance are
 * animated; the mode, body and mission flip over atomically at the end (see {@link #finish}).
 *
 * <p><b>An object is flown to in its own frame.</b> Its vertical is up on the screen on arrival,
 * and the camera is brought to its place around it in the frame of where it is ({@link
 * LocalHorizon}), over its ground the whole way. The view itself turns from what was on the screen
 * to the object over the first third of the flight; leaving an object turns it back north up the
 * same way.
 *
 * <p><b>Attach order matters.</b> This state must run before {@link FloatingOriginAppState} so that
 * on the frame the focus flips, the floating origin re-centres the scene within the same frame —
 * see {@link #finish} for why anything else shows a one-frame jump.
 */
public final class CameraTransitionAppState extends BaseAppState {

  private static final Logger LOGGER = LogManager.getLogger(CameraTransitionAppState.class);

  /**
   * Multiple of a body's radius the camera settles at when focusing it. Was inlined in {@code
   * PlanetPoseAppState.onSelectPlanet} before the call site delegated the framing here.
   */
  private static final double PLANET_FOCUS_RADII = 5.0;

  /**
   * Shortest travel, in solar units, that still carries a usable bearing to turn towards. One
   * nanometre of a solar unit is one metre — well under the shortest real transition, a launch pad
   * to the centre of its planet.
   */
  private static final float MIN_TRAVEL_FOR_BEARING = 1e-9f;

  private final ApplicationContext context;
  private final CameraTransitionConfig config;

  private CameraTransition active;

  /** The frame {@link #active} places the camera in: the object's it flies to, or the world's. */
  private LocalHorizon horizon = LocalHorizon.WORLD;

  /** The attitude the camera took off with, or {@code null} for a flight between planets. */
  private Quaternion departure;

  /**
   * Creates the transition state.
   *
   * @param context the application context, read for the focus view, the scene graph and the orbit
   *     camera
   */
  public CameraTransitionAppState(ApplicationContext context) {
    this.context = Objects.requireNonNull(context, "context");
    this.config = Objects.requireNonNull(context.getEngineConfig().cameraTransition(), "config");
  }

  /**
   * Whether a transition is currently playing. Consumed by the orbit camera to ignore mouse input
   * for the duration.
   *
   * @return {@code true} while the camera is animating
   */
  public boolean isActive() {
    return active != null;
  }

  /**
   * Requests a transition back to the whole-system view.
   *
   * @return {@code true} if a transition was started
   */
  public boolean requestSolar() {
    return request(new TransitionTarget.Solar());
  }

  /**
   * Requests a transition to a celestial body.
   *
   * @param body the body to focus
   * @return {@code true} if a transition was started
   */
  public boolean requestPlanet(SolarSystemBody body) {
    return request(new TransitionTarget.Planet(body));
  }

  /**
   * Requests a transition to one object of a mission — its primary or a debris (SEL-1).
   *
   * @param object the object to follow
   * @param parentBody the body that object's trajectory is expressed about
   * @return {@code true} if a transition was started
   */
  public boolean requestSpacecraft(FollowedObject object, SolarSystemBody parentBody) {
    return request(new TransitionTarget.Spacecraft(object, parentBody));
  }

  /**
   * Drops an in-flight transition heading for a given mission, and puts the camera back where the
   * transition started.
   *
   * <p>Called when that mission disappears. A transition applies its target only on its last frame,
   * so without this a mission deleted mid-flight would still be handed to {@link
   * FocusView#viewSpacecraft} a couple of seconds later — focusing an entry that no longer exists.
   *
   * @param missionId the mission that is going away
   */
  public void cancelIfTargeting(MissionId missionId) {
    CameraTransition transition = active;
    if (transition == null
        || !(transition.target() instanceof TransitionTarget.Spacecraft spacecraft)
        || !spacecraft.object().mission().equals(missionId)) {
      return;
    }
    active = null;
    context.focusView().endTransition();
    context.focusView().setCameraDistance(transition.sourceDistance());
    OrbitCameraAppState orbitCam = context.orbitCamera();
    if (orbitCam != null) {
      orbitCam.setOrientation(transition.sourceOrientation());
      orbitCam.land();
    }
    LOGGER.debug("Camera transition to {} cancelled: the mission is gone", transition.target());
  }

  private boolean request(TransitionTarget target) {
    if (isActive()) {
      LOGGER.debug("Camera transition to {} ignored: one is already playing", target);
      return false;
    }
    if (isCurrentFocus(target)) {
      LOGGER.debug("Camera transition to {} ignored: already focused", target);
      return false;
    }

    FocusView focusView = context.focusView();
    OrbitCameraAppState orbitCam = context.orbitCamera();
    if (orbitCam == null) {
      // No camera to animate yet (requests can only reach us after boot, but the context is filled
      // in by the application and this keeps the state usable in isolation): apply straight away.
      applyFocus(target);
      focusView.setCameraDistance(arrivalStation(target, Vector3f.ZERO, Vector3f.ZERO).distance());
      return false;
    }

    // The camera's own last pivot rather than the origin: that is what keeps a panned view from
    // snapping back when the transition starts.
    Vector3f from = orbitCam.pivotWorldPosition();
    Vector3f destinationNow = pivotOf(target);
    Vector3f camera = from.add(orbitCam.offsetFromPivot());

    active =
        new CameraTransition(
            target,
            () -> pivotOf(target),
            approachStation(camera.subtract(destinationNow)),
            arrivalStation(target, from, destinationNow),
            new CameraStation(focusView.getCameraDistance(), orbitCam.orientation()),
            config);
    horizon = LocalHorizon.WORLD;
    boolean aboutAnObject =
        focusView.getMode() == ViewMode.SPACECRAFT || target.mode() == ViewMode.SPACECRAFT;
    departure = aboutAnObject ? orbitCam.attitude() : null;

    orbitCam.fly(this::reference);
    // Announce the destination before the focus flips, so the rules that decide what the scene
    // shows can already account for it — otherwise everything keyed on the focus catches up in one
    // step on the final frame.
    focusView.beginTransition(target.mode(), target.anchorBody(), objectOf(target));
    LOGGER.debug("Camera transition to {} started over {} s", target, config.durationSec());
    return true;
  }

  private static FollowedObject objectOf(TransitionTarget target) {
    return target instanceof TransitionTarget.Spacecraft spacecraft ? spacecraft.object() : null;
  }

  /** What the camera is placed about this frame, the floating origin having centred it. */
  private CameraReference reference() {
    CameraTransition transition = active;
    GroundStop ground =
        FollowedSight.of(context, objectOf(transition.target()))
            .map(sight -> sight.ground(sight.middle()))
            .orElse(null);
    return new CameraReference(
        transition.currentPivot(), horizon, ground, departure, transition.orientationProgress());
  }

  @Override
  public void update(float tpf) {
    CameraTransition transition = active;
    if (transition == null) {
      return;
    }
    transition.advance(tpf);
    horizon =
        FollowedSight.of(context, objectOf(transition.target()))
            .map(sight -> sight.horizon(horizon))
            .orElse(horizon);
    if (isTimeToHandOver(transition)) {
      context.focusView().handOverToDestination();
    }
    context.focusView().setCameraDistance(transition.currentDistance());
    OrbitCameraAppState orbitCam = context.orbitCamera();
    if (orbitCam != null) {
      orbitCam.setOrientation(transition.currentOrientation(horizon));
    }
    if (transition.isFinished()) {
      finish(transition);
    }
  }

  /**
   * Whether the rendered frame is better centred on the destination from this frame on.
   *
   * <p>For an object, that is as for a planet once the body it flies about is the larger of the two
   * on screen. When that body is the centre already, it is once the camera is within a radius of
   * the object, which has to be the origin before the last metres: placed from the centre of the
   * Earth, a camera moves by half metres, which forty metres from a satellite is twenty pixels. The
   * solar view never takes the frame over: it ends far from everything.
   */
  private boolean isTimeToHandOver(CameraTransition transition) {
    return switch (transition.target()) {
      case TransitionTarget.Solar ignored -> false;
      case TransitionTarget.Planet planet -> outweighsTheCentre(planet.body(), transition);
      case TransitionTarget.Spacecraft spacecraft ->
          FollowedSight.of(context, spacecraft.object())
              .map(FollowedSight::body)
              .filter(
                  body ->
                      isWithinARadiusOf(body, transition) || outweighsTheCentre(body, transition))
              .isPresent();
    };
  }

  private static boolean isWithinARadiusOf(SolarSystemBody body, CameraTransition transition) {
    return transition.currentDistance() * RenderContext.SOLAR_METERS_PER_UNIT
        <= PlanetRadius.radiusFor(body);
  }

  /**
   * Whether the planet flown to, or the one the object flown to is about, has become the larger of
   * the two bodies on screen — the moment the near viewport's single globe is better spent on it.
   *
   * <p><b>Why the crossing of apparent sizes and not a fraction of the duration.</b> Measured over
   * the transitions the application can play, the two are never large at once except between the
   * Earth and its Moon: everywhere else the source falls under the level-of-detail threshold within
   * a frame or two of the start and the destination only reaches it past two thirds of the way, so
   * any rule landing in that window is invisible. This one lands in it, and on the Earth-Moon pair
   * — where no such window exists — it lands where the globe given up is the smaller of the two.
   */
  private boolean outweighsTheCentre(SolarSystemBody destination, CameraTransition transition) {
    SolarSystemBody centre = centreBody();
    if (centre == destination) {
      return false;
    }
    Vector3f offset = horizon.toWorld(transition.currentOrientation(horizon).offsetDirection());
    Vector3f camera =
        transition.currentPivot().addLocal(offset.multLocal(transition.currentDistance()));
    float toDestination = camera.distance(inTheFrame(destination, Vector3f.ZERO));
    float toCentre = camera.distance(inTheFrame(centre, Vector3f.ZERO));
    if (toDestination <= 0f || toCentre <= 0f) {
      return false;
    }
    // Radii in metres against distances in solar units on both sides: the ratio of the two ratios
    // is what decides, and it carries no unit.
    return PlanetRadius.radiusFor(destination) / toDestination
        >= PlanetRadius.radiusFor(centre) / toCentre;
  }

  /**
   * Hands the view over to the target focus, on the same frame the pivot reached it.
   *
   * <p>In most cases there is nothing left to move: the frame was handed over to the destination
   * earlier in the flight, so flipping the focus makes {@link FloatingOriginAppState} centre on
   * what it is already centred on.
   *
   * <p>For the solar view, and from an object to the planet it flies about, the frame is still the
   * source's, and the switch is visually free because the two moves cancel. Flipping the focus
   * shifts the whole scene so the new centre lands on the origin, by minus the pivot; taking the
   * camera back on the same frame drops its pivot to that origin by the same amount. The camera
   * therefore keeps looking at the same point in space, and the scene has not moved relative to it.
   * Both halves are required — losing either one is a one-frame jump of the full distance between
   * the two.
   */
  private void finish(CameraTransition transition) {
    TransitionTarget target = transition.target();
    applyFocus(target);
    context.focusView().endTransition();
    // The exact endpoint, not the interpolated approximation, so a transition always settles on the
    // same distance regardless of how the frames happened to fall.
    context.focusView().setCameraDistance(transition.targetDistance());
    OrbitCameraAppState orbitCam = context.orbitCamera();
    if (orbitCam != null) {
      orbitCam.setOrientation(transition.targetOrientation());
      orbitCam.land();
    }
    active = null;
    LOGGER.debug("Camera transition to {} finished", target);
  }

  private void applyFocus(TransitionTarget target) {
    FocusView focusView = context.focusView();
    if (target instanceof TransitionTarget.Planet planet) {
      focusView.viewPlanet(planet.body());
    } else if (target instanceof TransitionTarget.Spacecraft spacecraft) {
      focusView.viewSpacecraft(spacecraft.object(), spacecraft.parentBody());
    } else {
      focusView.reset();
    }
  }

  /**
   * Where the camera already stands, expressed about the destination rather than about the pivot it
   * was orbiting — which is what the transition now ramps down from.
   *
   * <p>Restating the same point in the destination's terms is what makes the first frame draw the
   * camera where it already is: distance and bearing change, the position does not. The bearing is
   * in the world's axes, whatever frame the flight ends in.
   *
   * @param offset where the camera is from the destination, in solar units
   */
  private static CameraStation approachStation(Vector3f offset) {
    return new CameraStation(
        Math.max(offset.length(), MIN_TRAVEL_FOR_BEARING),
        CameraOrientation.fromOffsetDirection(offset));
  }

  private boolean isCurrentFocus(TransitionTarget target) {
    FocusView focusView = context.focusView();
    if (target instanceof TransitionTarget.Planet planet) {
      return focusView.getMode() == ViewMode.PLANET && focusView.getBody() == planet.body();
    }
    if (target instanceof TransitionTarget.Spacecraft spacecraft) {
      return focusView.getMode() == ViewMode.SPACECRAFT
          && spacecraft.object().equals(focusView.getFocusedObject());
    }
    return focusView.getMode() == ViewMode.SOLAR;
  }

  /**
   * Where the camera settles, which also gives the bearing it turns to over the first third of the
   * transition. Three rules, because the three kinds of destination want different things.
   *
   * <p>Flying to a planet means putting it straight ahead: the camera takes up station on the near
   * side of it and watches it grow.
   *
   * <p>Flying back <em>out</em> to the solar view has no such destination. Aiming along that travel
   * would end the move in the plane of the ecliptic staring into the Sun, the system seen edge-on;
   * the answer there is simply the orientation the view is meant to be seen from, which is the one
   * {@link CameraOrientation#defaults()} already defines and the camera boots with.
   *
   * <p>An object has a place to be looked at from, which depends on where it is and not on where
   * the camera comes from ({@link FollowedSight#arrival}). One whose trajectory is being recomputed
   * has none: it is flown to as its planet is.
   *
   * @param target what the transition is heading for
   * @param from the pivot the camera starts at
   * @param to the pivot it will end at
   */
  private CameraStation arrivalStation(TransitionTarget target, Vector3f from, Vector3f to) {
    return switch (target) {
      case TransitionTarget.Solar ignored ->
          new CameraStation(
              context.getEngineConfig().orbitCamera().defaultDistance(),
              CameraOrientation.defaults());
      case TransitionTarget.Planet planet -> {
        double radius = PlanetRadius.radiusFor(planet.body());
        yield new CameraStation(
            (float) (radius * PLANET_FOCUS_RADII / RenderContext.SOLAR_METERS_PER_UNIT),
            CameraOrientation.facingAlong(to.subtract(from)));
      }
      case TransitionTarget.Spacecraft spacecraft ->
          FollowedSight.of(context, spacecraft.object())
              .map(FollowedSight::arrival)
              .orElseGet(
                  () ->
                      new CameraStation(
                          MissionRenderer.SPACECRAFT_FOCUS_DISTANCE_SOLAR_UNITS,
                          CameraOrientation.facingAlong(to.subtract(from))));
    };
  }

  /**
   * Where a target sits in the rendered frame, in solar units: the centre of a body, or the middle
   * of what is drawn of an object. The body an object's offset is added to is the one its sample is
   * about, not the one it was flying about when it was clicked: a spacecraft that has crossed into
   * the lunar sphere of influence since would be missed by the whole Earth-Moon distance.
   *
   * <p>Falls back to the parent body while the trajectory is unavailable (a mission being
   * recomputed), which is the same degradation {@code FloatingOriginAppState} accepts.
   */
  private Vector3f pivotOf(TransitionTarget target) {
    return FollowedSight.of(context, objectOf(target))
        .map(sight -> inTheFrame(sight.body(), sight.position()).addLocal(sight.middle()))
        .orElseGet(() -> inTheFrame(target.anchorBody(), Vector3f.ZERO));
  }

  /**
   * Where a place given from a body sits in the rendered frame, in solar units.
   *
   * <p>Derived from the scene graph's <em>local</em> translations rather than read back as a world
   * translation, for two reasons. The local values are the ones {@code PlanetPoseAppState} has
   * already written this frame, whereas world transforms are only refreshed after every state has
   * run, so reading them here would lag by a frame. And the offset {@link FloatingOriginAppState}
   * applies is fully determined by the frame's centre: the far root carries minus that body's own
   * position, so subtracting it here reproduces exactly what will be drawn — the centre at the
   * origin, everything else around it. Reading the <em>centre</em> and not the focus is what keeps
   * this correct across the handover, which moves one without the other.
   *
   * <p>A frame centred on an object has that object at its origin and not its body, which is as far
   * off as the object is from the body's centre. While its trajectory is being recomputed the frame
   * stays where it was, which the near frame still tells.
   *
   * @param body the body
   * @param offset the place, from that body's centre, in the world's axes, in solar units
   */
  private Vector3f inTheFrame(SolarSystemBody body, Vector3f offset) {
    Vector3f centreOffset =
        centreObject()
            .map(FollowedSight::position)
            .orElseGet(
                () ->
                    context
                        .sceneGraph()
                        .nearFrame()
                        .getLocalTranslation()
                        .divide(-(float) RenderContext.ratioSolarToPlanetPerUnit()));
    return bodyLocal(body)
        .subtractLocal(bodyLocal(centreBody()))
        .addLocal(offset.subtract(centreOffset));
  }

  /** The body at, or under what is at, the centre of the rendered frame. */
  private SolarSystemBody centreBody() {
    return centreObject()
        .map(FollowedSight::body)
        .orElseGet(() -> context.focusView().renderCentreBody());
  }

  private Optional<FollowedSight> centreObject() {
    FocusView focusView = context.focusView();
    return focusView.renderCentreMode() == ViewMode.SPACECRAFT
        ? FollowedSight.of(context, focusView.renderCentreObject())
        : Optional.empty();
  }

  /** The body anchor's position under the far bodies node, or the origin if it has none yet. */
  private Vector3f bodyLocal(SolarSystemBody body) {
    SceneGraph sceneGraph = context.sceneGraph();
    Spatial spatial = body == null ? null : sceneGraph.getBodySpatial(body);
    return spatial == null ? new Vector3f() : spatial.getLocalTranslation().clone();
  }

  @Override
  protected void initialize(Application app) {}

  @Override
  protected void cleanup(Application app) {
    active = null;
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}
}
