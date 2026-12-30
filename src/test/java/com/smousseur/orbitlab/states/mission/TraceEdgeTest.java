package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.HoverConfig;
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
 * The dark edge of a trace and of its markers, without which neither can be told from the sky of
 * the Earth by day. The trace's is a wider ribbon under it, drawn first for the whole trace: drawn
 * together with it, the edge of each turn of a low orbit would hide the turn beside it.
 */
class TraceEdgeTest {

  private static final AbsoluteDate T0 = AbsoluteDate.J2000_EPOCH;
  private static final float TOLERANCE = 1e-6f;

  private Node orbits;
  private MissionTrajectoryRenderer trace;
  private Geometry edge;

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
    trace = new MissionTrajectoryRenderer("m", ColorRGBA.Orange, HoverConfig.defaults());
    trace.initialize(orbits);
    edge = (Geometry) orbits.getChild("MissionTraceEdge-m");
  }

  @Test
  void theEdgeIsADarkerRibbonAPixelWiderOnEachSide() {
    float beyond = 0.5f * (widthOf(edge) - widthOf(trace.geometry()));
    assertTrue(beyond >= 1f && beyond <= 1.5f, "beyond the trace on each side: " + beyond);

    ColorRGBA dark = colorOf(edge);
    assertTrue(Math.max(dark.r, Math.max(dark.g, dark.b)) < 0.05f, "not dark: " + dark);
    assertTrue(dark.a > 0.8f, "seen through: " + dark);
  }

  @Test
  void theEdgeIsTheWholeTraceDrawnBeforeIt() {
    draw();

    assertSame(trace.geometry().getMesh(), edge.getMesh());
    assertEquals(Bucket.Transparent, edge.getLocalQueueBucket());
    assertTrue(orbits.getChildIndex(edge) < orbits.getChildIndex(trace.geometry()));
    // The bucket is sorted by the distance to the centre of these: at the same one, what was
    // attached first is drawn first.
    assertEquals(trace.geometry().getWorldBound().getCenter(), edge.getWorldBound().getCenter());
  }

  @Test
  void theEdgeWidensWithALitTrace() {
    float beyond = widthOf(edge) - widthOf(trace.geometry());

    trace.setHoverLook(1f, 1f);

    assertEquals(beyond, widthOf(edge) - widthOf(trace.geometry()), TOLERANCE);
  }

  @Test
  void theEdgeFadesWithItsTrace() {
    float atRest = colorOf(edge).a;

    trace.setHoverLook(0f, 0.35f);
    assertEquals(0.35f * atRest, colorOf(edge).a, TOLERANCE);

    trace.setOpacity(0.5f);
    assertEquals(0.175f * atRest, colorOf(edge).a, TOLERANCE);
  }

  @Test
  void theEdgeIsHiddenWithItsTrace() {
    trace.setVisible(false);
    assertEquals(CullHint.Always, edge.getLocalCullHint());

    trace.setVisible(true);
    assertEquals(CullHint.Inherit, edge.getLocalCullHint());
  }

  @Test
  void theEdgeGoesWithItsTrace() {
    trace.cleanup();

    assertEquals(0, orbits.getQuantity());
  }

  @Test
  void theMarkersHaveTheEdgeOfTheTrace() {
    Geometry markers = (Geometry) orbits.getChild("MissionPhaseNodes-m");

    float beyond = 0.5f * (widthOf(edge) - widthOf(trace.geometry()));
    assertEquals(beyond, markers.getMaterial().<Float>getParamValue("EdgePx"), TOLERANCE);
    ColorRGBA dark = markers.getMaterial().getParamValue("EdgeColor");
    assertEquals(colorOf(edge).r, dark.r, TOLERANCE);
    assertEquals(colorOf(edge).g, dark.g, TOLERANCE);
    assertEquals(colorOf(edge).b, dark.b, TOLERANCE);
  }

  private void draw() {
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
              TrajectoryArc.earth()));
    }
    TrajectoryPolyline trail = new MissionEphemeris(points).displayTrail();
    Vector3D tip = trail.positionAt(5, SolarSystemBody.EARTH);
    trace.update(
        trail,
        5,
        tip,
        tip,
        Vector3D.ZERO,
        0.0,
        RenderContext.planet(SolarSystemBody.EARTH),
        trail.timeAt(5));
    orbits.updateGeometricState();
  }

  private static float widthOf(Geometry ribbon) {
    return ribbon.getMaterial().<Float>getParamValue("WidthPx");
  }

  private static ColorRGBA colorOf(Geometry ribbon) {
    return ribbon.getMaterial().getParamValue("Color");
  }
}
