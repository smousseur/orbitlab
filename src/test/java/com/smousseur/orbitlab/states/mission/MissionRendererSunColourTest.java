package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.scene.GlobeShape;
import com.smousseur.orbitlab.engine.scene.atmosphere.Air;
import com.smousseur.orbitlab.engine.scene.atmosphere.AirModel;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.ephemeris.BodySample;
import com.smousseur.orbitlab.simulation.ephemeris.service.EphemerisService;
import com.smousseur.orbitlab.simulation.ephemeris.service.EphemerisServiceRegistry;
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
import com.smousseur.orbitlab.ui.HeadlessInterface;
import java.util.ArrayList;
import java.util.List;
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

/** A rocket takes the colour of the low Sun, where there is air to give it one. */
class MissionRendererSunColourTest {
  private static final double GROUND =
      GlobeShape.of(SolarSystemBody.EARTH).equatorialRadius() * 1_000.0;

  private static HeadlessInterface app;
  private static AbsoluteDate launch;
  private static Air air;

  /** The Sun is on the far side of the X axis, seen from the Earth. */
  private final EphemerisService service =
      (body, date) ->
          Optional.of(
              new BodySample(
                  date,
                  new PVCoordinates(
                      new Vector3D(body == SolarSystemBody.SUN ? 0 : 1.5e11, 0, 0), Vector3D.ZERO),
                  Rotation.IDENTITY));

  private final Node root = new Node("root");
  private ApplicationContext context;
  private MissionRenderer renderer;
  private MissionEntry mission;

  @BeforeAll
  static void prepareTheAir() throws Exception {
    OrekitService.get().initialize();
    launch = new AbsoluteDate(2026, 12, 21, 14, 0, 0.0, TimeScalesFactory.getUTC());
    app = HeadlessInterface.mount();
    try {
      AssetFactory.init(app.getAssetManager());
    } catch (OrbitlabException alreadyInitialized) {
      // Another test class got there first: its asset manager serves just as well.
    }
    air =
        new Air(
            AirModel.of(SolarSystemBody.EARTH).orElseThrow(),
            GlobeShape.of(SolarSystemBody.EARTH),
            1f);
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void drawAMission() {
    EphemerisServiceRegistry.publish(service);
    context = new ApplicationContext((bucket, model) -> {}, root, new Node("gui"));
    context.focusView().viewPlanet(SolarSystemBody.EARTH);
    mission =
        new MissionEntry(
            MissionSpec.EarthOrbit.dueEast(
                "Evening",
                LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY),
                400_000.0,
                400_000.0,
                "Kourou",
                5.236,
                -52.769,
                0.0,
                null));
    mission.setDebris(
        List.of(
            new DebrisTrack(
                new MissionEphemeris(flight(5.0, TrajectoryArc.earth())), StageRole.BOOSTER, 0)));
    renderer =
        new MissionRenderer(
            mission, context, RenderContext.planet(SolarSystemBody.EARTH), ColorRGBA.White);
    renderer.initialize();
  }

  @AfterEach
  void clear() {
    renderer.cleanup();
    EphemerisServiceRegistry.clear(service);
  }

  @Test
  void aRocketUnderALowSunIsGolden() {
    context.setAir(SolarSystemBody.EARTH, air);

    List<Vector3f> colours = drawn(5.0, TrajectoryArc.earth());

    Vector3f place =
        new Vector3f(0f, 0f, (float) (GROUND / 1_000.0 + 2.0)); // any place, the Sun 5 degrees up
    float sine = (float) Math.sin(Math.toRadians(5.0));
    Vector3f sun = new Vector3f((float) Math.sqrt(1.0 - sine * sine), 0f, sine);
    assertEquals(0f, air.sunColour(place, sun).distance(colours.getFirst()), 0.01f);
    assertTrue(colours.getFirst().z < 0.5f * colours.getFirst().x, "got " + colours.getFirst());
  }

  @Test
  void theStagesItDropsStayWhite() {
    context.setAir(SolarSystemBody.EARTH, air);

    List<Vector3f> colours = drawn(5.0, TrajectoryArc.earth());

    assertEquals(2, colours.size());
    assertEquals(Vector3f.UNIT_XYZ, colours.getLast());
  }

  @Test
  void withoutAnAirItIsWhiteAndBecomesSoAgainWhenTheAirIsTaken() {
    assertEquals(Vector3f.UNIT_XYZ, drawn(5.0, TrajectoryArc.earth()).getFirst());

    context.setAir(SolarSystemBody.EARTH, air);
    drawn(5.0, TrajectoryArc.earth());
    context.clearAirs();

    assertEquals(Vector3f.UNIT_XYZ, drawn(5.0, TrajectoryArc.earth()).getFirst());
  }

  @Test
  void aroundTheMoonItIsWhite() {
    context.setAir(SolarSystemBody.EARTH, air);
    context.focusView().viewPlanet(SolarSystemBody.MOON);

    assertEquals(
        Vector3f.UNIT_XYZ, drawn(5.0, TrajectoryArc.forBody(SolarSystemBody.MOON)).getFirst());
  }

  /** The colours the rocket then each of its pieces are lit with, the Sun at an elevation. */
  private List<Vector3f> drawn(double elevation, TrajectoryArc arc) {
    List<MissionEphemerisPoint> flight = flight(elevation, arc);
    List<Material> materials = new ArrayList<>();
    root.breadthFirstTraversal(
        node -> {
          if (node instanceof Node bucket && node.getName().startsWith("ModelBucket-")) {
            bucket.detachAllChildren();
            Geometry model = new Geometry("model", new Mesh());
            model.setMaterial(
                new Material(app.getAssetManager(), "MatDefs/Light/WrapLighting.j3md"));
            bucket.attachChild(model);
            materials.add(model.getMaterial());
          }
        });
    renderer.updateFromEphemeris(
        new MissionEphemeris(flight),
        flight.get(1),
        1,
        flight.get(1).time(),
        new Camera(1_280, 720),
        1f / 60f);
    return materials.stream()
        .map(material -> material.<Vector3f>getParamValue("SunColour"))
        .toList();
  }

  /** A climb two kilometres over the equator. */
  private static List<MissionEphemerisPoint> flight(double elevation, TrajectoryArc arc) {
    double angle = Math.toRadians(elevation);
    Vector3D up = new Vector3D(-Math.sin(angle), Math.cos(angle), 0.0);
    List<MissionEphemerisPoint> points = new ArrayList<>();
    for (int seconds = 0; seconds < 4; seconds++) {
      double height = 1_900.0 + 100.0 * seconds;
      points.add(
          new MissionEphemerisPoint(
              launch.shiftedBy(seconds),
              up.scalarMultiply(GROUND + height),
              up.scalarMultiply(100.0),
              "Gravity turn",
              true,
              1_000_000.0,
              height,
              arc));
    }
    return points;
  }
}
