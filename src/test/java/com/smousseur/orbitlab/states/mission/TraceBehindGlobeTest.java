package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.material.Material;
import com.jme3.material.TechniqueDef;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.HoverConfig;
import com.smousseur.orbitlab.engine.scene.GlobeShape;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryPolyline;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/**
 * A trace and its markers are told which globe hides them, and where it is. From a satellite forty
 * metres from the camera, one step of the depth buffer is wider at the Earth than a low orbit is
 * high: a trace left to the depth test alone breaks up over the globe.
 */
class TraceBehindGlobeTest {

  private static final AbsoluteDate T0 = AbsoluteDate.J2000_EPOCH;

  private Node orbits;
  private MissionTrajectoryRenderer renderer;

  @BeforeAll
  static void initServices() {
    OrekitService.get().initialize();
    try {
      AssetFactory.init(new DesktopAssetManager(true));
    } catch (OrbitlabException alreadyInitialized) {
      // Another test class got there first: its asset manager serves just as well.
    }
  }

  @BeforeEach
  void setUp() {
    orbits = new Node("nearOrbitsNode");
    renderer = new MissionTrajectoryRenderer("probe", ColorRGBA.Blue, HoverConfig.defaults());
    renderer.initialize(orbits);
  }

  @Test
  void theTraceItsEdgeAndItsMarkersAreHiddenByTheGlobeTheyAreDrawnAbout() {
    draw(TrajectoryArc.earth(), SolarSystemBody.EARTH);

    GlobeShape earth = GlobeShape.of(SolarSystemBody.EARTH);
    assertEquals(3, orbits.getQuantity());
    for (Spatial drawn : orbits.getChildren()) {
      Material material = ((Geometry) drawn).getMaterial();
      assertEquals(
          (float) earth.coverRadius(), material.<Float>getParamValue("GlobeRadius"), 1e-3f);
      assertEquals((float) earth.stretch(), material.<Float>getParamValue("GlobeStretch"), 1e-9f);
    }
  }

  /** The globe stands on the origin of the node the trace hangs under, whatever carries both. */
  @Test
  void theGlobeIsWhereTheTraceIsDrawnFrom() {
    draw(TrajectoryArc.earth(), SolarSystemBody.EARTH);

    for (Spatial drawn : orbits.getChildren()) {
      Vector3f centre = ((Geometry) drawn).getMaterial().getParamValue("GlobeCentre");
      assertEquals(Vector3f.ZERO, drawn.localToWorld(centre, null));
    }
  }

  @Test
  void theGlobeFollowsTheBodyTheTraceIsDrawnAbout() {
    draw(TrajectoryArc.earth(), SolarSystemBody.EARTH);
    draw(TrajectoryArc.forBody(SolarSystemBody.MOON), SolarSystemBody.MOON);

    for (Spatial drawn : orbits.getChildren()) {
      Material material = ((Geometry) drawn).getMaterial();
      assertEquals(1_737.4f, material.<Float>getParamValue("GlobeRadius"), 1f);
      assertEquals(0f, material.<Float>getParamValue("GlobeStretch"));
    }
  }

  @Test
  void theGlobeIsWhatSwitchesTheShadersOver() {
    draw(TrajectoryArc.earth(), SolarSystemBody.EARTH);

    for (Spatial drawn : orbits.getChildren()) {
      TechniqueDef technique =
          ((Geometry) drawn)
              .getMaterial()
              .getMaterialDef()
              .getTechniqueDefs(TechniqueDef.DEFAULT_TECHNIQUE_NAME)
              .get(0);
      assertEquals("HAS_GLOBE", technique.getShaderParamDefine("GlobeRadius"));
    }
  }

  /** A planet's orbit is drawn in the far view, which holds no globe. */
  @Test
  void aRibbonIsHiddenByNoGlobeUntilItIsTold() {
    Material orbit = AssetFactory.get().createRibbon(ColorRGBA.Blue, 2.5f, false);

    assertNotNull(orbit.getMaterialDef().getMaterialParam("GlobeRadius"));
    assertNull(orbit.getParam("GlobeRadius"));
  }

  private void draw(TrajectoryArc arc, SolarSystemBody body) {
    List<MissionEphemerisPoint> points = new ArrayList<>();
    for (int i = 0; i < 6; i++) {
      points.add(
          new MissionEphemerisPoint(
              T0.shiftedBy((double) i),
              new Vector3D(7_000_000.0 + i * 1_000.0, 2_000_000.0, -500_000.0),
              new Vector3D(0, 7_500, 0),
              i < 3 ? "Ascent" : "Coast",
              i < 3,
              1_000.0,
              900_000.0,
              arc));
    }
    TrajectoryPolyline trail = new MissionEphemeris(points).displayTrail();
    Vector3D tip = trail.positionAt(5, body);
    renderer.update(
        trail, 5, tip, tip, Vector3D.ZERO, 0.0, RenderContext.planet(body), trail.timeAt(5));
  }
}
