package com.smousseur.orbitlab.states.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.LegacyApplication;
import com.jme3.input.InputManager;
import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.view.AxisConvention;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.app.view.ViewMode;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.scene.body.BodyView;
import com.smousseur.orbitlab.engine.scene.graph.SceneGraph;
import com.smousseur.orbitlab.engine.scene.planet.GroundCorrection;
import com.smousseur.orbitlab.engine.scene.planet.PlanetPresenter;
import com.smousseur.orbitlab.engine.view.JmeVectorAdapter;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.ephemeris.BodySample;
import com.smousseur.orbitlab.simulation.ephemeris.service.EphemerisService;
import com.smousseur.orbitlab.simulation.ephemeris.service.EphemerisServiceRegistry;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.DebrisTrack;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.states.mission.MissionRenderer;
import com.smousseur.orbitlab.states.mission.ObjectFraming;
import com.smousseur.orbitlab.states.scene.PlanetHudMarkersAppState;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.DoubleFunction;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.orekit.bodies.GeodeticPoint;
import org.orekit.frames.Transform;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.PVCoordinates;

/**
 * The camera around a rocket, from the flight that brings it there to the one that takes it away:
 * the three camera states run as in the application, without a window.
 */
class FollowedCameraTest {

  private static final float FRAME = 1f / 60f;
  private static final double EARTH_RADIUS_KM = 6_378.137;
  private static final GeodeticPoint SITE =
      new GeodeticPoint(Math.toRadians(5.236), Math.toRadians(-52.769), 14.0);

  private static AbsoluteDate launch;

  private final EphemerisService service =
      (body, date) ->
          Optional.of(
              new BodySample(
                  date, PVCoordinates.ZERO, toInertial(date).getInverse().getRotation()));

  private final Camera camera = new Camera(1280, 720);
  private final Camera nearCamera = new Camera(1280, 720);
  private final Set<SolarSystemBody> globes = EnumSet.noneOf(SolarSystemBody.class);
  private ApplicationContext context;
  private CameraTransitionAppState flights;
  private OrbitCameraAppState orbit;
  private Screen screen;

  /** An application without a window, for its camera, its mouse and its states. */
  private final class Screen extends LegacyApplication {
    private final InputManager mouse =
        new InputManager(new DummyMouseInput(), new DummyKeyInput(), null, null);

    @Override
    public Camera getCamera() {
      return camera;
    }

    @Override
    public InputManager getInputManager() {
      return mouse;
    }
  }

  /** A planet that only tells whether it may be drawn as a globe rather than as an icon. */
  private final class Globe implements BodyView {
    private final SolarSystemBody body;
    private final Node anchor = new Node();

    private Globe(SolarSystemBody body) {
      this.body = body;
    }

    @Override
    public void updateScreen(Camera cam, boolean allow3d) {
      if (allow3d) {
        globes.add(body);
      } else {
        globes.remove(body);
      }
    }

    @Override
    public Spatial spatial() {
      return anchor;
    }

    @Override
    public Spatial nearSpatial() {
      return anchor;
    }

    @Override
    public void setPositionWorld(Vector3f position) {}

    @Override
    public void setRotationWorld(Quaternion rotation) {}

    @Override
    public void setVisible(boolean visible) {}

    @Override
    public void detach() {}
  }

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
    launch = new AbsoluteDate(2026, 12, 21, 14, 0, 0.0, TimeScalesFactory.getUTC());
  }

  @BeforeEach
  void mountTheCameras() {
    EphemerisServiceRegistry.publish(service);
    context = new ApplicationContext(null, new Node("root"), new Node("gui"));
    Node far = new Node(SceneGraph.PLANETS_BUCKET);
    Node near = new Node(SceneGraph.PLANETS_BUCKET);
    for (SolarSystemBody body : SolarSystemBody.values()) {
      Node anchor = new Node(SceneGraph.PLANET_ANCHOR_PREFIX + body.name());
      anchor.setLocalTranslation(placeOf(body));
      far.attachChild(anchor);
      near.attachChild(new Node(SceneGraph.NEAR_PLANET_ANCHOR_PREFIX + body.name()));
    }
    context.sceneGraph().bodiesNode().attachChild(far);
    context.sceneGraph().nearBodiesNode().attachChild(near);

    flights = new CameraTransitionAppState(context);
    orbit =
        new OrbitCameraAppState(
            context, () -> Vector3f.ZERO, flights::isActive, () -> false, () -> true);
    context.setOrbitCamera(orbit);
    context.setCameraTransition(flights);
    context.clock().pause();

    for (SolarSystemBody body : SolarSystemBody.values()) {
      context.addPlanet(body, new PlanetPresenter(body, new Globe(body)));
    }

    screen = new Screen();
    screen
        .getStateManager()
        .attachAll(
            flights,
            new FloatingOriginAppState(context),
            orbit,
            new PlanetHudMarkersAppState(context),
            new NearCameraSyncAppState(context, nearCamera));
    camera.setFrustumPerspective(20.8f, 1280f / 720f, 0.01f, 1000f);
  }

  @AfterEach
  void clear() {
    EphemerisServiceRegistry.clear(service);
  }

  private static Vector3f placeOf(SolarSystemBody body) {
    return switch (body) {
      case SUN -> new Vector3f();
      case EARTH -> new Vector3f(100f, 3f, 110f);
      case MOON -> new Vector3f(100.38f, 3f, 110f);
      default -> new Vector3f(-200f - 100f * body.ordinal(), 5f, 30f);
    };
  }

  private static Transform toInertial(AbsoluteDate date) {
    return OrekitService.get().itrf().getTransformTo(TrajectoryArc.earth().frame(), date);
  }

  // ---- What flies ----

  private FollowedObject rocket(DoubleFunction<MissionEphemerisPoint> flight, double seconds) {
    MissionEntry mission =
        new MissionEntry(
            MissionSpec.EarthOrbit.dueEast(
                "Launched",
                LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY),
                400_000.0,
                400_000.0,
                "Kourou",
                5.236,
                -52.769,
                SITE.getAltitude(),
                null));
    mission.setEphemeris(sampled(flight, seconds));
    context.missionContext().addMission(mission);
    return new FollowedObject.Primary(mission.id());
  }

  private static MissionEphemeris sampled(
      DoubleFunction<MissionEphemerisPoint> flight, double seconds) {
    List<MissionEphemerisPoint> points = new ArrayList<>();
    for (double t = 0; t <= seconds; t += 5) {
      points.add(flight.apply(t));
    }
    return new MissionEphemeris(points);
  }

  /** At rest on its pad, turning with the Earth. */
  private static MissionEphemerisPoint onThePad(double seconds) {
    AbsoluteDate date = launch.shiftedBy(seconds);
    PVCoordinates flown =
        toInertial(date)
            .transformPVCoordinates(
                new PVCoordinates(OrekitService.get().getEarthEllipsoid().transform(SITE)));
    return point(date, flown.getPosition(), flown.getVelocity(), SITE.getAltitude());
  }

  /** On a circular orbit, 400 km over the equator. */
  private static MissionEphemerisPoint inOrbit(double seconds) {
    double radius = 1000.0 * EARTH_RADIUS_KM + 400_000.0;
    double speed = 7_668.0;
    double angle = speed / radius * seconds;
    Vector3D up = new Vector3D(Math.cos(angle), Math.sin(angle), 0);
    Vector3D ahead = new Vector3D(-Math.sin(angle), Math.cos(angle), 0);
    return point(
        launch.shiftedBy(seconds),
        up.scalarMultiply(radius),
        ahead.scalarMultiply(speed),
        400_000.0);
  }

  /** Into the Moon's sphere after five minutes, two hundred kilometres over its ground. */
  private static MissionEphemerisPoint toTheMoon(double seconds) {
    if (seconds < 300) {
      return inOrbit(seconds);
    }
    double radius = 1_737_400.0 + 200_000.0;
    double angle = 1_590.0 / radius * seconds;
    return new MissionEphemerisPoint(
        launch.shiftedBy(seconds),
        new Vector3D(0, radius * Math.cos(angle), radius * Math.sin(angle)),
        new Vector3D(0, -1_590.0 * Math.sin(angle), 1_590.0 * Math.cos(angle)),
        "Coasting",
        false,
        10_000.0,
        200_000.0,
        TrajectoryArc.forBody(SolarSystemBody.MOON));
  }

  private static MissionEphemerisPoint point(
      AbsoluteDate date, Vector3D position, Vector3D velocity, double altitude) {
    return new MissionEphemerisPoint(
        date, position, velocity, "Coasting", false, 10_000.0, altitude, TrajectoryArc.earth());
  }

  // ---- What is seen ----

  private void frames(int count) {
    for (int i = 0; i < count; i++) {
      screen.getStateManager().update(FRAME);
    }
  }

  private void follow(FollowedObject object) {
    frames(1);
    assertTrue(flights.requestSpacecraft(object, SolarSystemBody.EARTH));
    flyToTheEnd();
    assertEquals(ViewMode.SPACECRAFT, context.focusView().getMode());
  }

  private void flyToTheEnd() {
    for (int i = 0; i < 400 && flights.isActive(); i++) {
      frames(1);
    }
    assertFalse(flights.isActive());
  }

  /** Where the camera is from the Earth's centre, in km, whatever the frame is centred on. */
  private Vector3D cameraFromTheEarth() {
    Vector3D inTheFrame =
        JmeVectorAdapter.toVector3D(camera.getLocation())
            .scalarMultiply(RenderContext.ratioSolarToPlanetPerUnit());
    return inTheFrame.subtract(
        JmeVectorAdapter.toVector3D(context.sceneGraph().nearFrame().getLocalTranslation()));
  }

  /** Where an object is drawn from the Earth's centre, in the scene's axes, in km. */
  private Vector3D placeOf(FollowedObject object) {
    MissionEphemeris ephemeris = context.missionContext().ephemerisOf(object).orElseThrow();
    return AxisConvention.ICRF_TO_JME_Y_UP
        .icrfToJme(MissionRenderer.renderedPointOf(ephemeris, context.clock().now()).position())
        .scalarMultiply(1e-3);
  }

  private void turn(String move, float amount) {
    orbit.onAction(OrbitCameraAppState.ACTION_MMB, true, FRAME);
    orbit.onAnalog(move, amount, FRAME);
  }

  // ---- Arriving ----

  @Test
  void itArrivesAcrossTheFlightWithTheHorizonUnderTheTop() {
    context.clock().seek(launch.shiftedBy(100));
    FollowedObject rocket = rocket(FollowedCameraTest::inOrbit, 600);

    follow(rocket);

    Vector3D seat = cameraFromTheEarth().subtract(placeOf(rocket));
    Vector3D up = placeOf(rocket).normalize();
    assertEquals(0.350, seat.getNorm(), 0.002);
    assertEquals(24.8, 90 - Math.toDegrees(Vector3D.angle(seat, up)), 0.5);
    assertEquals(0f, camera.getLeft().dot(JmeVectorAdapter.toVector3f(up)), 1e-3f);
    MissionEphemerisPoint flown = inOrbit(100);
    Vector3f ahead =
        JmeVectorAdapter.toVector3f(
            AxisConvention.ICRF_TO_JME_Y_UP.icrfToJme(flown.velocity().normalize()));
    assertEquals(-1f, camera.getLeft().dot(ahead), 1e-3f, "it flies to the right");
  }

  @Test
  void theFlightToAPadNeverGoesUnderTheGround() {
    for (int hours = 0; hours < 24; hours += 3) {
      AbsoluteDate date = launch.shiftedBy(-3600.0 * hours);
      context.clock().seek(date);
      context.focusView().viewPlanet(SolarSystemBody.EARTH);
      context.focusView().setCameraDistance(0.032f);
      orbit.setOrientation(new CameraOrientation(0.3f, -0.2f));
      FollowedObject rocket = rocket(FollowedCameraTest::onThePad, 60);
      frames(1);
      flights.requestSpacecraft(rocket, SolarSystemBody.EARTH);

      double lowest = Double.POSITIVE_INFINITY;
      while (flights.isActive()) {
        frames(1);
        lowest = Math.min(lowest, heightOverTheDrawnGround());
      }
      assertTrue(lowest > 8.0, "lowest, " + hours + " h before: " + lowest + " m");
      double height = cameraFromTheEarth().getNorm() - placeOf(rocket).getNorm();
      assertEquals(0.350 * Math.sin(Math.toRadians(5.0)), height, 0.005);
    }
  }

  @Test
  void aFlightStartsFromTheViewOnTheScreen() {
    FollowedObject rocket = rocket(FollowedCameraTest::inOrbit, 600);
    context.clock().seek(launch);
    context.focusView().viewPlanet(SolarSystemBody.EARTH);
    context.focusView().setCameraDistance(0.032f);
    frames(1);
    Vector3D place = cameraFromTheEarth();
    Vector3f sight = camera.getDirection();
    Vector3f left = camera.getLeft();

    flights.requestSpacecraft(rocket, SolarSystemBody.EARTH);
    frames(1);

    assertTrue(cameraFromTheEarth().subtract(place).getNorm() < 0.01 * place.getNorm());
    assertTrue(Math.toDegrees(camera.getDirection().angleBetween(sight)) < 1.0);
    assertTrue(Math.toDegrees(camera.getLeft().angleBetween(left)) < 1.0);
  }

  @Test
  void theEarthIsDrawnAsSoonAsItIsTheLargest() {
    FollowedObject rocket = rocket(FollowedCameraTest::inOrbit, 600);
    context.clock().seek(launch);
    context.focusView().reset();
    frames(1);
    flights.requestSpacecraft(rocket, SolarSystemBody.EARTH);

    float seenFrom = 0f;
    while (flights.isActive() && seenFrom == 0f) {
      frames(1);
      if (globes.contains(SolarSystemBody.EARTH)) {
        seenFrom = context.focusView().getCameraDistance();
      }
    }
    flyToTheEnd();

    assertTrue(seenFrom > 0.1f, "drawn from " + seenFrom * 1e6 + " km only");
    assertEquals(0.350, cameraFromTheEarth().distance(placeOf(rocket)), 0.002);
  }

  /** Placed from the Earth's centre, a camera forty metres from a satellite moves by half one. */
  @Test
  void itsLastMetresAreCountedFromTheRocket() {
    FollowedObject rocket = rocket(FollowedCameraTest::inOrbit, 600);
    context.clock().seek(launch.shiftedBy(100));
    frames(1);
    flights.requestSpacecraft(rocket, SolarSystemBody.EARTH);

    float nearest = Float.POSITIVE_INFINITY;
    while (flights.isActive()) {
      frames(1);
      if (flights.isActive() && context.focusView().getCameraDistance() < 1e-6f) {
        nearest = Math.min(nearest, context.focusView().getCameraDistance());
        assertEquals(
            context.focusView().getCameraDistance(), camera.getLocation().length(), 1e-10f);
      }
    }
    assertTrue(nearest < 1e-6f);
  }

  // ---- Staying ----

  @Test
  void aCameraLeftAloneKeepsItsPlaceAroundTheRocket() {
    FollowedObject rocket = rocket(FollowedCameraTest::inOrbit, 3000);
    context.clock().seek(launch);
    follow(rocket);
    turn(OrbitCameraAppState.ANALOG_MOUSE_X_POS, 0.1f);
    frames(1);
    Vector3D before = cameraFromTheEarth().subtract(placeOf(rocket));
    double beforeUp = before.dotProduct(placeOf(rocket).normalize());

    context.clock().seek(launch.shiftedBy(1400));
    frames(1);

    Vector3D after = cameraFromTheEarth().subtract(placeOf(rocket));
    assertEquals(before.getNorm(), after.getNorm(), 0.002);
    assertEquals(beforeUp, after.dotProduct(placeOf(rocket).normalize()), 0.002);
    assertTrue(after.subtract(before).getNorm() > 0.3, "it went a quarter of the way round");
  }

  @Test
  void theMouseCannotPushTheCameraUnderTheGround() {
    FollowedObject rocket = rocket(FollowedCameraTest::onThePad, 60);
    context.clock().seek(launch);
    follow(rocket);

    for (int i = 0; i < 40; i++) {
      turn(OrbitCameraAppState.ANALOG_MOUSE_Y_POS, 0.02f);
      frames(1);
      assertTrue(heightOverTheDrawnGround() > 8.0, "height " + heightOverTheDrawnGround());
    }
    double lowest = heightOverThePad(rocket);
    turn(OrbitCameraAppState.ANALOG_MOUSE_Y_POS, -0.01f);
    frames(1);

    assertTrue(heightOverThePad(rocket) > lowest + 0.02, "the first move back raises it");
  }

  @Test
  void theWheelCannotPullTheCameraUnderTheGround() {
    FollowedObject rocket = rocket(FollowedCameraTest::inOrbit, 600);
    context.clock().seek(launch);
    follow(rocket);
    for (int i = 0; i < 40; i++) {
      turn(OrbitCameraAppState.ANALOG_MOUSE_Y_POS, 0.02f);
    }
    frames(1);
    assertTrue(heightOverThePad(rocket) < -0.3, "in orbit, it may go under the rocket");

    for (int i = 0; i < 120; i++) {
      orbit.onAnalog(OrbitCameraAppState.ANALOG_WHEEL_DOWN, 1f, FRAME);
      frames(1);
      double height = heightOverTheDrawnGround();
      assertTrue(height > 8.0, "height " + height + " m");
    }
  }

  @Test
  void aViewMovedDownStaysOverTheGround() {
    FollowedObject rocket = rocket(FollowedCameraTest::onThePad, 60);
    context.clock().seek(launch);
    follow(rocket);

    for (int i = 0; i < 60; i++) {
      move(OrbitCameraAppState.ANALOG_MOUSE_Y_POS, 0.1f);
      frames(1);
      assertTrue(heightOverTheDrawnGround() > 8.0, "height " + heightOverTheDrawnGround());
    }
    assertEquals(10.0, pivotHeight(), 0.2);
    move(OrbitCameraAppState.ANALOG_MOUSE_Y_POS, -1f);
    frames(1);
    assertTrue(pivotHeight() > 13.0, "the first move back raises it: " + pivotHeight());

    for (int i = 0; i < 30; i++) {
      orbit.onAnalog(OrbitCameraAppState.ANALOG_WHEEL_UP, 1f, FRAME);
      frames(1);
      assertTrue(heightOverTheDrawnGround() > 8.0, "height " + heightOverTheDrawnGround());
    }
  }

  private void move(String move, float amount) {
    orbit.onAction(OrbitCameraAppState.ACTION_SHIFT, true, FRAME);
    turn(move, amount);
    orbit.onAction(OrbitCameraAppState.ACTION_SHIFT, false, FRAME);
  }

  /** How high what the camera turns about is over the drawn ground, in metres. */
  private double pivotHeight() {
    Vector3D pivot =
        JmeVectorAdapter.toVector3D(orbit.pivotWorldPosition())
            .scalarMultiply(RenderContext.ratioSolarToPlanetPerUnit())
            .subtract(
                JmeVectorAdapter.toVector3D(
                    context.sceneGraph().nearFrame().getLocalTranslation()));
    return GroundCorrection.at(context.clock().now())
        .orElseThrow()
        .heightAbove(AxisConvention.ICRF_TO_JME_Y_UP.jmeToIcrf(pivot.scalarMultiply(1e3)));
  }

  /** The nearest thing drawn is the ground as soon as the camera is down on it. */
  @Test
  void theGroundUnderTheCameraIsNotCut() {
    FollowedObject rocket = rocket(FollowedCameraTest::onThePad, 60);
    context.clock().seek(launch);
    follow(rocket);
    for (int i = 0; i < 40; i++) {
      turn(OrbitCameraAppState.ANALOG_MOUSE_Y_POS, 0.02f);
    }

    for (int i = 0; i < 40; i++) {
      orbit.onAnalog(OrbitCameraAppState.ANALOG_WHEEL_DOWN, 1f, FRAME);
      frames(1);
      double near = nearCamera.getFrustumNear() * 1e3;
      double height = heightOverTheDrawnGround();
      assertTrue(near <= Math.max(5.0, 0.6 * height), near + " m, " + height + " m high");
    }
  }

  /** The poles are 21 km nearer the centre than the equator is. */
  @Test
  void theGroundUnderAPoleIsTheOneThere() {
    Vector3D overThePole = new Vector3D(0, 0, 6_756_752.0);
    MissionEphemerisPoint point = point(launch, overThePole, new Vector3D(7_660, 0, 0), 400_000.0);
    GroundStop ground =
        new FollowedSight(rocket(FollowedCameraTest::inOrbit, 60), ObjectFraming.of(point), launch)
            .ground(new Vector3f());

    Vector3D deep =
        AxisConvention.ICRF_TO_JME_Y_UP.icrfToJme(new Vector3D(0, 0, 6_356_752.0 - 150_000.0));

    assertEquals(-150_000.0, ground.heightAbove().applyAsDouble(deep), 200.0);
  }

  private double heightOverTheDrawnGround() {
    Vector3D camera =
        AxisConvention.ICRF_TO_JME_Y_UP.jmeToIcrf(cameraFromTheEarth().scalarMultiply(1e3));
    return GroundCorrection.at(context.clock().now()).orElseThrow().heightAbove(camera);
  }

  private double heightOverThePad(FollowedObject rocket) {
    return cameraFromTheEarth().getNorm() - placeOf(rocket).getNorm();
  }

  @Test
  void theGlobeIsTheOneItFliesAbout() {
    FollowedObject rocket = rocket(FollowedCameraTest::toTheMoon, 600);
    context.clock().seek(launch);
    follow(rocket);
    assertEquals(Set.of(SolarSystemBody.EARTH), globes);

    context.clock().seek(launch.shiftedBy(400));
    frames(1);

    assertEquals(Set.of(SolarSystemBody.MOON), globes);
  }

  // ---- Leaving ----

  /** Its trajectory is gone while it is computed again, and the camera has stayed there. */
  @Test
  void leavingARocketBeingComputedAgainPullsBackWithoutAJump() {
    FollowedObject rocket = rocket(FollowedCameraTest::inOrbit, 600);
    context.clock().seek(launch);
    follow(rocket);
    context.missionContext().getMissions().get(0).setEphemeris(null);
    frames(1);

    flights.requestPlanet(SolarSystemBody.EARTH);

    assertNoJump();
    assertEquals(5 * EARTH_RADIUS_KM, cameraFromTheEarth().getNorm(), 10.0);
  }

  @Test
  void leavingARocketForItsPlanetPullsBackWithoutAJump() {
    FollowedObject rocket = rocket(FollowedCameraTest::inOrbit, 600);
    context.clock().seek(launch);
    follow(rocket);

    flights.requestPlanet(SolarSystemBody.EARTH);

    assertNoJump();
    assertEquals(5 * EARTH_RADIUS_KM, cameraFromTheEarth().getNorm(), 10.0);
    assertEquals(0f, camera.getLeft().y, 1e-4f, "north is up again");
  }

  @Test
  void goingFromARocketToOneOfItsPiecesFliesToThatPiece() {
    FollowedObject rocket = rocket(FollowedCameraTest::inOrbit, 600);
    MissionEntry mission = context.missionContext().getMissions().get(0);
    mission.setDebris(
        List.of(new DebrisTrack(sampled(t -> inOrbit(t + 100), 600), StageRole.CORE, 0)));
    FollowedObject piece = new FollowedObject.Debris(rocket.mission(), StageRole.CORE, 0);
    context.clock().seek(launch);
    follow(rocket);

    flights.requestSpacecraft(piece, SolarSystemBody.EARTH);

    assertNoJump();
    assertEquals(0.350, cameraFromTheEarth().distance(placeOf(piece)), 0.002);
  }

  /** A flight goes smoothly from a frame to the next, the one it lands on included. */
  private void assertNoJump() {
    Vector3D last = cameraFromTheEarth();
    double lastStep = Double.POSITIVE_INFINITY;
    while (flights.isActive()) {
      frames(1);
      Vector3D place = cameraFromTheEarth();
      double step = place.distance(last);
      assertTrue(flights.isActive() || step <= Math.max(0.02, 2 * lastStep), "landed " + step);
      last = place;
      lastStep = step;
    }
  }

  @Test
  void aFlightGivenUpPutsTheCameraBackWhereItWas() {
    FollowedObject rocket = rocket(FollowedCameraTest::inOrbit, 600);
    context.clock().seek(launch);
    context.focusView().viewPlanet(SolarSystemBody.EARTH);
    context.focusView().setCameraDistance(0.032f);
    frames(1);
    Vector3D place = cameraFromTheEarth();
    Vector3f sight = camera.getDirection();
    flights.requestSpacecraft(rocket, SolarSystemBody.EARTH);
    frames(120);

    flights.cancelIfTargeting(rocket.mission());
    frames(1);

    assertTrue(cameraFromTheEarth().distance(place) < 1.0);
    assertTrue(camera.getDirection().distance(sight) < 1e-4f);
    assertEquals(0f, camera.getLeft().y, 1e-4f);
  }
}
