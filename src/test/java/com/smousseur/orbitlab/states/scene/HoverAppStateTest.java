package com.smousseur.orbitlab.states.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.LegacyApplication;
import com.jme3.input.InputManager;
import com.jme3.input.MouseInput;
import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.material.MatParamTexture;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.component.IconComponent;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.view.AxisConvention;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.scene.RibbonMeshBuilder;
import com.smousseur.orbitlab.engine.scene.body.BodyView;
import com.smousseur.orbitlab.engine.scene.graph.SceneGraph;
import com.smousseur.orbitlab.engine.scene.hover.HoverSubject;
import com.smousseur.orbitlab.engine.scene.hover.HoverTarget;
import com.smousseur.orbitlab.engine.scene.hover.Hoverable;
import com.smousseur.orbitlab.engine.scene.planet.PlanetPresenter;
import com.smousseur.orbitlab.engine.view.JmeVectorAdapter;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.ephemeris.BodySample;
import com.smousseur.orbitlab.simulation.ephemeris.service.EphemerisService;
import com.smousseur.orbitlab.simulation.ephemeris.service.EphemerisServiceRegistry;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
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
import com.smousseur.orbitlab.states.camera.CameraTransitionAppState;
import com.smousseur.orbitlab.states.camera.FloatingOriginAppState;
import com.smousseur.orbitlab.states.camera.NearCameraSyncAppState;
import com.smousseur.orbitlab.states.camera.OrbitCameraAppState;
import com.smousseur.orbitlab.states.mission.MissionOrchestratorAppState;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.PVCoordinates;

/**
 * What the cursor lights in the scene, and what it dims: the missions and the planets under one
 * hover. The cameras, the missions, the hover and the planet markers run as in the application, in
 * its order and without a window; only the planets' views are stand-ins.
 *
 * <p>The Earth is looked at from 80 000 km. Two missions and one orbit are drawn around it, each a
 * straight line facing the camera, far enough apart on the screen for the cursor to be on one only.
 */
class HoverAppStateTest {

  private static final float FRAME = 1f / 60f;
  private static final float TOLERANCE = 1e-3f;
  private static final float DISTANCE = 0.08f;

  private static final float ICON_DIM = 0.5f;
  private static final float LINE_DIM = 0.35f;

  private static final SolarSystemBody ORBITING = SolarSystemBody.MARS;

  private static HeadlessInterface app;
  private static AbsoluteDate launch;

  private final EphemerisService service =
      (body, date) ->
          Optional.of(
              new BodySample(
                  date,
                  new PVCoordinates(
                      new Vector3D(body == SolarSystemBody.SUN ? 0 : 1.5e11, 0, 0), Vector3D.ZERO),
                  Rotation.IDENTITY));

  private final Camera camera = new Camera(1280, 720);
  private final Camera nearCamera = new Camera(1280, 720);
  private final Vector2f cursor = new Vector2f();
  private final Map<SolarSystemBody, Planet> planets = new EnumMap<>(SolarSystemBody.class);

  private final Node gui = new Node("gui");
  private ApplicationContext context;
  private OrbitCameraAppState orbit;
  private CameraTransitionAppState flights;
  private Screen screen;
  private Material marsOrbit;

  /** An application without a window, for its camera, its cursor and its states. */
  private final class Screen extends LegacyApplication {
    private final InputManager mouse =
        new InputManager(new DummyMouseInput(), new DummyKeyInput(), null, null) {
          @Override
          public Vector2f getCursorPosition() {
            return cursor;
          }
        };

    @Override
    public Camera getCamera() {
      return camera;
    }

    @Override
    public InputManager getInputManager() {
      return mouse;
    }
  }

  /** A planet that keeps the look it is given. */
  private static final class Planet implements BodyView {
    private final Node anchor = new Node();
    private boolean globe;
    private float intensity;
    private float dim = 1f;

    @Override
    public boolean isShowing3d() {
      return globe;
    }

    @Override
    public void setHoverIntensity(float intensity) {
      this.intensity = intensity;
    }

    @Override
    public void setHoverDim(float dim) {
      this.dim = dim;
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
    public void updateScreen(Camera cam, boolean allow3d) {}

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
  static void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    launch = new AbsoluteDate(2026, 12, 21, 14, 0, 0.0, TimeScalesFactory.getUTC());
    app = HeadlessInterface.mount();
    try {
      AssetFactory.init(app.getAssetManager());
    } catch (OrbitlabException alreadyInitialized) {
      // Another test class got there first: its asset manager serves just as well.
    }
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void lookAtTheEarth() {
    EphemerisServiceRegistry.publish(service);
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), gui);
    context.setNearCamera(nearCamera);
    context.clock().pause();
    context.clock().seek(launch.shiftedBy(500));
    context.displaySettings().setDebrisVisible(true);
    mountThePlanets();

    flights = new CameraTransitionAppState(context);
    orbit =
        new OrbitCameraAppState(
            context, () -> Vector3f.ZERO, flights::isActive, () -> false, () -> true);
    context.setOrbitCamera(orbit);
    context.setCameraTransition(flights);
    context.focusView().viewPlanet(SolarSystemBody.EARTH);
    context.focusView().setCameraDistance(DISTANCE);
    camera.setFrustumPerspective(20.8f, 1280f / 720f, 0.01f, 1000f);

    screen = new Screen();
    screen
        .getStateManager()
        .attachAll(
            flights,
            new FloatingOriginAppState(context),
            orbit,
            new MissionOrchestratorAppState(context),
            new HoverAppState(context),
            new PlanetHudMarkersAppState(context),
            new NearCameraSyncAppState(context, nearCamera));
    frames(2);
    context.hoverState().setSceneUnderCursor(true);
    cursor.set(5f, 5f);
  }

  @AfterEach
  void clear() {
    screen.getStateManager().cleanup();
    EphemerisServiceRegistry.clear(service);
  }

  private void mountThePlanets() {
    Node far = new Node(SceneGraph.PLANETS_BUCKET);
    Node near = new Node(SceneGraph.PLANETS_BUCKET);
    for (SolarSystemBody body : SolarSystemBody.values()) {
      Node anchor = new Node(SceneGraph.PLANET_ANCHOR_PREFIX + body.name());
      anchor.setLocalTranslation(150f * (body.ordinal() - SolarSystemBody.EARTH.ordinal()), 0f, 0f);
      far.attachChild(anchor);
      near.attachChild(new Node(SceneGraph.NEAR_PLANET_ANCHOR_PREFIX + body.name()));
      Planet planet = new Planet();
      planets.put(body, planet);
      context.addPlanet(body, new PlanetPresenter(body, planet));
    }
    context.sceneGraph().bodiesNode().attachChild(far);
    context.sceneGraph().nearBodiesNode().attachChild(near);
  }

  // ---------------------------------------------------------------------------------------------
  // One hover for the missions and the planets
  // ---------------------------------------------------------------------------------------------

  /** Its rocket, though of the same mission, is dimmed with the rest. */
  @Test
  void aPieceIsLitByItsTraceAndAllTheRestIsDimmed() {
    MissionEntry alpha = missionOnTheLeft();
    MissionEntry bravo = missionOnTheRight();
    drawTheOrbitOfMars(12_000);

    hover(at(-9_000, 0, 0));

    assertDesignated(pieceOf(alpha), HoverTarget.Handle.ORBIT);
    assertLit(pieceOf(alpha));
    assertDimmed(rocketOf(alpha));
    assertDimmed(rocketOf(bravo));
    assertDimmed(pieceOf(bravo));
    planets.forEach((body, planet) -> assertEquals(ICON_DIM, planet.dim, TOLERANCE, body.name()));
    assertEquals(LINE_DIM, alphaOf(marsOrbit), TOLERANCE);
  }

  @Test
  void aRocketIsLitByItsIconAsByItsTrace() {
    MissionEntry alpha = missionOnTheLeft();
    MissionEntry bravo = missionOnTheRight();

    context.hoverState().setSceneUnderCursor(false);
    context.hoverState().iconEntered(craft(rocketOf(alpha)));
    frames(60);

    assertDesignated(rocketOf(alpha), HoverTarget.Handle.ICON);
    assertLit(rocketOf(alpha));
    assertDimmed(pieceOf(alpha));
    assertDimmed(rocketOf(bravo));
  }

  @Test
  void aPlanetLitByItsOrbitDimsTheMissions() {
    MissionEntry alpha = missionOnTheLeft();
    drawTheOrbitOfMars(12_000);

    hover(at(0, 12_000, 9_000));

    assertEquals(1f, planets.get(ORBITING).intensity, TOLERANCE);
    assertEquals(1f, planets.get(ORBITING).dim, TOLERANCE);
    assertEquals(1f, alphaOf(marsOrbit), TOLERANCE);
    assertEquals(0.36f, marsOrbit.<Float>getParamValue("HaloAlpha"), TOLERANCE);
    assertEquals(ICON_DIM, planets.get(SolarSystemBody.VENUS).dim, TOLERANCE);
    assertDimmed(rocketOf(alpha));
    assertDimmed(pieceOf(alpha));
  }

  @Test
  void allIsAsBeforeOnceTheCursorHasLeft() {
    MissionEntry alpha = missionOnTheLeft();
    MissionEntry bravo = missionOnTheRight();
    drawTheOrbitOfMars(12_000);
    hover(at(-12_000, 0, 0));
    assertLit(rocketOf(alpha));

    cursor.set(5f, 5f);
    frames(90);

    assertNothingIsHovered(rocketOf(alpha), pieceOf(alpha), rocketOf(bravo), pieceOf(bravo));
  }

  // ---------------------------------------------------------------------------------------------
  // What does not answer
  // ---------------------------------------------------------------------------------------------

  @Test
  void theGlobeHidesTheTraceBehindItOnly() {
    MissionEntry behind = mission("Behind", at(-3_000, 0, -9_000), at(3_000, 0, -9_000));
    planets.get(SolarSystemBody.EARTH).globe = true;

    hover(at(0, 0, -9_000));
    assertTrue(context.hoverState().target().isEmpty(), "behind the globe");

    MissionEntry before = mission("Before", at(-3_000, 0, 9_000), at(3_000, 0, 9_000));
    hover(at(0, 0, 9_000));
    assertDesignated(rocketOf(before), HoverTarget.Handle.ORBIT);
    assertDimmed(rocketOf(behind));
  }

  @Test
  void aGlobeDrawnAsAnIconHidesNothing() {
    MissionEntry behind = mission("Behind", at(-3_000, 0, -9_000), at(3_000, 0, -9_000));

    hover(at(0, 0, -9_000));

    assertDesignated(rocketOf(behind), HoverTarget.Handle.ORBIT);
  }

  /** The globe is drawn over all of the far view, whatever passes in front of it. */
  @Test
  void anOrbitDoesNotAnswerOnTheGlobe() {
    drawTheOrbitOfMars(0);
    planets.get(SolarSystemBody.EARTH).globe = true;

    hover(at(0, 0, 0));
    assertTrue(context.hoverState().target().isEmpty(), "on the globe");

    hover(at(12_000, 0, 0));
    assertEquals(1f, planets.get(ORBITING).intensity, TOLERANCE, "beside it");
  }

  @Test
  void tracesThatAreNotDrawnDoNotAnswer() {
    missionOnTheLeft();
    context.displaySettings().setDebrisVisible(false);
    hover(at(-9_000, 0, 0));
    assertTrue(context.hoverState().target().isEmpty(), "debris hidden");

    context.displaySettings().setTrajectoriesVisible(false);
    hover(at(-12_000, 0, 0));
    assertTrue(context.hoverState().target().isEmpty(), "trajectories hidden");
  }

  @Test
  void aMissionHiddenOrDeletedWhileLitGivesTheRestItsLookBack() {
    MissionEntry alpha = missionOnTheLeft();
    MissionEntry bravo = missionOnTheRight();
    hover(at(-12_000, 0, 0));
    assertDimmed(rocketOf(bravo));

    alpha.setVisible(false);
    frames(90);
    assertNothingIsHovered(rocketOf(bravo), pieceOf(bravo));

    alpha.setVisible(true);
    frames(90);
    assertLit(rocketOf(alpha));

    context.missionContext().removeMission(alpha.id());
    frames(90);
    assertNothingIsHovered(rocketOf(bravo), pieceOf(bravo));
  }

  // ---------------------------------------------------------------------------------------------
  // A camera in motion
  // ---------------------------------------------------------------------------------------------

  @Test
  void whatIsLitStaysSoWhileTheCameraTurns() {
    MissionEntry alpha = missionOnTheLeft();
    MissionEntry bravo = missionOnTheRight();
    hover(at(-12_000, 0, 0));

    hold(true);
    hover(at(12_000, 0, 0));
    assertLit(rocketOf(alpha));
    assertDimmed(rocketOf(bravo));

    hold(false);
    frames(60);
    assertLit(rocketOf(bravo));
    assertDimmed(rocketOf(alpha));
  }

  @Test
  void nothingLightsWhileTheCameraFlies() {
    MissionEntry alpha = missionOnTheLeft();
    assertTrue(flights.requestSolar());

    cursor.set(onTheScreen(at(-12_000, 0, 0)));
    frames(1);
    assertTrue(flights.isActive());

    assertTrue(context.hoverState().target().isEmpty());
    assertEquals(1f, alphaOf(traceOf(rocketOf(alpha))), TOLERANCE);
  }

  // ---------------------------------------------------------------------------------------------
  // The click
  // ---------------------------------------------------------------------------------------------

  @Test
  void aClickOnALitTraceTakesTheCameraAndTheTelemetryToIt() {
    MissionEntry alpha = missionOnTheLeft();
    hover(at(-9_000, 0, 0));

    pressOnTheScene();
    flyToTheEnd();

    assertEquals(pieceOf(alpha), context.focusView().getFocusedObject());
    assertEquals(pieceOf(alpha), context.missionContext().getTelemetryFocus());
  }

  @Test
  void aClickOnALitOrbitTakesTheCameraToItsPlanet() {
    missionOnTheLeft();
    drawTheOrbitOfMars(12_000);
    hover(at(0, 12_000, 9_000));

    pressOnTheScene();
    flyToTheEnd();

    assertEquals(ORBITING, context.focusView().getBody());
  }

  // ---------------------------------------------------------------------------------------------
  // The icon
  // ---------------------------------------------------------------------------------------------

  /** Its size and its place are set on the same frame, or it would jump by half its growth. */
  @Test
  void theIconOfAMissionGrowsInPlace() {
    MissionEntry alpha = missionOnTheLeft();
    Container icon = iconNamed("Alpha");
    Vector2f place = ringOf(icon);
    float rest = sizeOf(icon);

    context.hoverState().setSceneUnderCursor(false);
    context.hoverState().iconEntered(craft(rocketOf(alpha)));
    for (int i = 0; i < 60; i++) {
      frames(1);
      assertEquals(0f, ringOf(icon).distance(place), 0.05f, "frame " + i);
    }

    assertEquals(16f, rest, TOLERANCE);
    assertEquals(25f, sizeOf(icon), TOLERANCE);
  }

  // ---------------------------------------------------------------------------------------------
  // What is drawn
  // ---------------------------------------------------------------------------------------------

  /** A rocket 12 000 km to the left of the Earth's centre and its booster at 9 000 km. */
  private MissionEntry missionOnTheLeft() {
    return mission(
        "Alpha",
        at(-12_000, -6_000, 0),
        at(-12_000, 6_000, 0),
        at(-9_000, -6_000, 0),
        at(-9_000, 6_000, 0));
  }

  private MissionEntry missionOnTheRight() {
    return mission(
        "Bravo",
        at(12_000, -6_000, 0),
        at(12_000, 6_000, 0),
        at(9_000, -6_000, 0),
        at(9_000, 6_000, 0));
  }

  /** A mission whose rocket flies straight from a place to another, and its booster as well. */
  private MissionEntry mission(String name, Vector3f... places) {
    MissionEntry mission =
        new MissionEntry(
            MissionSpec.EarthOrbit.dueEast(
                name,
                LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY),
                400_000.0,
                400_000.0,
                "Kourou",
                5.236,
                -52.769,
                0.0,
                null));
    mission.setEphemeris(flight(places[0], places[1]));
    if (places.length == 4) {
      mission.setDebris(
          List.of(new DebrisTrack(flight(places[2], places[3]), StageRole.BOOSTER, 0)));
    }
    mission.mission().setStatus(MissionStatus.READY);
    mission.setVisible(true);
    context.missionContext().addMission(mission);
    frames(2);
    return mission;
  }

  /** From one place to the other in 500 s, the date the scene is looked at. */
  private static MissionEphemeris flight(Vector3f from, Vector3f to) {
    Vector3D start = metres(from);
    Vector3D move = metres(to).subtract(start);
    List<MissionEphemerisPoint> points = new ArrayList<>();
    for (int seconds = 0; seconds <= 600; seconds += 10) {
      Vector3D position = start.add(move.scalarMultiply(seconds / 500.0));
      points.add(
          new MissionEphemerisPoint(
              launch.shiftedBy(seconds),
              position,
              move.scalarMultiply(1 / 500.0),
              "Coasting",
              false,
              10_000.0,
              position.getNorm() - 6_378_137.0,
              TrajectoryArc.earth()));
    }
    return new MissionEphemeris(points);
  }

  /** Mars's orbit, across the screen and back, that far above the Earth's centre, in km. */
  private void drawTheOrbitOfMars(float up) {
    int points = 64;
    Node node = context.sceneGraph().orbits().orbitNode(ORBITING);
    float[] xyz = new float[points * 3];
    for (int i = 0; i < points; i++) {
      Vector3f place = at(20_000f - 1_250f * Math.abs(i - 32), up, 9_000).multLocal(1e-6f);
      xyz[i * 3] = place.x;
      xyz[i * 3 + 1] = place.y;
      xyz[i * 3 + 2] = place.z;
    }
    Mesh mesh = RibbonMeshBuilder.allocate(points, true, false);
    RibbonMeshBuilder.write(mesh, xyz, points, true);
    Geometry ribbon = new Geometry("OrbitLine-" + ORBITING.name(), mesh);
    marsOrbit = AssetFactory.get().createRibbon(ColorRGBA.Red, 2.5f, false);
    ribbon.setMaterial(marsOrbit);
    node.attachChild(ribbon);
    frames(1);
  }

  /** A place about the Earth's centre as the camera sees it: right, up and toward it, in km. */
  private Vector3f at(float right, float up, float toward) {
    return nearCamera
        .getLeft()
        .mult(-right)
        .addLocal(nearCamera.getUp().mult(up))
        .addLocal(nearCamera.getDirection().mult(-toward));
  }

  private static Vector3D metres(Vector3f place) {
    return AxisConvention.ICRF_TO_JME_Y_UP
        .jmeToIcrf(JmeVectorAdapter.toVector3D(place))
        .scalarMultiply(1e3);
  }

  // ---------------------------------------------------------------------------------------------
  // The cursor and the frames
  // ---------------------------------------------------------------------------------------------

  private void frames(int count) {
    for (int i = 0; i < count; i++) {
      screen.getStateManager().update(FRAME);
    }
  }

  /** Puts the cursor on a place, and leaves the fades the time to end. */
  private void hover(Vector3f place) {
    cursor.set(onTheScreen(place));
    frames(60);
  }

  private Vector2f onTheScreen(Vector3f place) {
    Vector3f seen = nearCamera.getScreenCoordinates(place);
    return new Vector2f(seen.x, seen.y);
  }

  private void hold(boolean rightButton) {
    orbit.onAction("orbitcam.mmb", rightButton, FRAME);
    assertEquals(rightButton, orbit.isRotating());
  }

  private void pressOnTheScene() {
    Spatial sensor = context.guiGraph().getSceneSensorNode().getChild(0);
    sensor
        .getControl(MouseEventControl.class)
        .mouseButtonEvent(
            new MouseButtonEvent(
                MouseInput.BUTTON_LEFT, true, Math.round(cursor.x), Math.round(cursor.y)),
            sensor,
            sensor);
  }

  private void flyToTheEnd() {
    assertTrue(flights.isActive());
    for (int i = 0; i < 400 && flights.isActive(); i++) {
      frames(1);
    }
    assertFalse(flights.isActive());
  }

  // ---------------------------------------------------------------------------------------------
  // What is seen
  // ---------------------------------------------------------------------------------------------

  private static FollowedObject rocketOf(MissionEntry mission) {
    return new FollowedObject.Primary(mission.id());
  }

  private static FollowedObject pieceOf(MissionEntry mission) {
    return new FollowedObject.Debris(mission.id(), StageRole.BOOSTER, 0);
  }

  private static HoverSubject craft(FollowedObject object) {
    return new HoverSubject.Craft(object);
  }

  private Material traceOf(FollowedObject object) {
    Map<HoverSubject, Hoverable> objects = new HashMap<>();
    context
        .getMissionRenderer(object.mission())
        .forEachHoverable(found -> objects.put(found.subject(), found));
    return objects.get(craft(object)).trace().getMaterial();
  }

  private void assertDesignated(FollowedObject object, HoverTarget.Handle handle) {
    assertEquals(
        Optional.of(new HoverTarget(craft(object), handle)), context.hoverState().target());
  }

  private void assertLit(FollowedObject object) {
    Material trace = traceOf(object);
    assertEquals(0.36f, trace.<Float>getParamValue("HaloAlpha"), TOLERANCE, "halo of " + object);
    assertEquals(1f, alphaOf(trace), TOLERANCE, "opacity of " + object);
  }

  private void assertDimmed(FollowedObject object) {
    Material trace = traceOf(object);
    assertEquals(0f, trace.<Float>getParamValue("HaloAlpha"), TOLERANCE, "halo of " + object);
    assertEquals(LINE_DIM, alphaOf(trace), TOLERANCE, "opacity of " + object);
  }

  private void assertNothingIsHovered(FollowedObject... objects) {
    assertTrue(context.hoverState().target().isEmpty());
    for (FollowedObject object : objects) {
      Material trace = traceOf(object);
      assertEquals(0f, trace.<Float>getParamValue("HaloAlpha"), TOLERANCE, "halo of " + object);
      assertEquals(1f, alphaOf(trace), TOLERANCE, "opacity of " + object);
    }
    planets.forEach((body, planet) -> assertEquals(1f, planet.dim, TOLERANCE, body.name()));
  }

  private static float alphaOf(Material line) {
    return line.<ColorRGBA>getParamValue("Color").a;
  }

  private Container iconNamed(String name) {
    return context.guiGraph().getPlanetBillboardsNode().getChildren().stream()
        .filter(Container.class::isInstance)
        .map(Container.class::cast)
        .filter(icon -> name.equals(((Label) icon.getChild(0)).getText()))
        .findFirst()
        .orElseThrow();
  }

  private static float sizeOf(Container icon) {
    return ((IconComponent) ((Label) icon.getChild(1)).getIcon()).getIconSize().x;
  }

  /** Where the ring of an icon is drawn, from its quad. */
  private Vector2f ringOf(Container icon) {
    gui.updateLogicalState(FRAME);
    gui.updateGeometricState();
    List<Vector3f> rings = new ArrayList<>();
    icon.depthFirstTraversal(
        part -> {
          if (part instanceof Geometry quad && isARing(quad)) {
            rings.add(quad.getWorldBound().getCenter());
          }
        });
    assertEquals(1, rings.size(), "rings drawn");
    return new Vector2f(rings.get(0).x, rings.get(0).y);
  }

  /** The dark edge of the icon is made of copies of the ring, and is no ring. */
  private static boolean isARing(Geometry quad) {
    if (quad.getName().startsWith("icon-edge")) {
      return false;
    }
    MatParamTexture drawing = quad.getMaterial().getTextureParam("ColorMap");
    return drawing != null
        && "white-dot".equals(HeadlessInterface.drawing(drawing.getTextureValue()));
  }
}
