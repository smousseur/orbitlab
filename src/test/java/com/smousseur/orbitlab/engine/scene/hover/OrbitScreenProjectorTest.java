package com.smousseur.orbitlab.engine.scene.hover;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.scene.RibbonMeshBuilder;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The projection of orbit ribbons and of mission traces onto the screen, on a headless camera and
 * meshes written by {@link RibbonMeshBuilder} exactly as the application writes them.
 *
 * <p>Only what passes by the cursor is projected, so what is read here is how far a place of the
 * screen is from the line.
 */
class OrbitScreenProjectorTest {

  private static final float PIXEL_TOLERANCE = 1e-2f;
  private static final float MARGIN_PX = 12f;

  /** How far a place is from a line that does not pass by it. */
  private static final float NOWHERE = Float.POSITIVE_INFINITY;

  private static final HoverSubject ROCKET =
      new HoverSubject.Craft(new FollowedObject.Primary(MissionId.newId()));

  /** A ring in the plane z = 0, in front of a camera that sits on +z looking at the origin. */
  private static final float[] SQUARE_RING = {10f, 0f, 0f, 0f, 10f, 0f, -10f, 0f, 0f, 0f, -10f, 0f};

  private final OrbitScreenProjector projector = new OrbitScreenProjector();
  private Camera camera;
  private Node root;

  @BeforeEach
  void setUp() {
    camera = new Camera(1280, 720);
    camera.setFrustumPerspective(45f, 1280f / 720f, 1f, 1000f);
    camera.setLocation(new Vector3f(0f, 0f, 100f));
    camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
    root = new Node("root");
  }

  // ---------------------------------------------------------------------------------------------
  // Where a line is
  // ---------------------------------------------------------------------------------------------

  /** Checked against the camera's own projection of every point, all over the screen. */
  @Test
  void findsATraceWhereTheCameraDrawsIt() {
    float[] xyz = spiral(300);
    Geometry trace = trace(xyz);

    assertSameDistances(xyz, (x, y) -> distanceToTrace(trace, x, y));
  }

  @Test
  void findsAnOrbitWhereTheCameraDrawsIt() {
    float[] xyz = spiral(300);
    Geometry mars = attach(SolarSystemBody.MARS, null, xyz);
    float[] closed = Arrays.copyOf(xyz, xyz.length + 3);
    System.arraycopy(xyz, 0, closed, xyz.length, 3);

    assertSameDistances(closed, (x, y) -> distanceToOrbit(mars, 1, x, y));
  }

  @Test
  void appliesTheTranslationOfAParentNode() {
    Vector3f earth = new Vector3f(5f, 3f, 0f);
    Geometry moon = attach(SolarSystemBody.MOON, earth, SQUARE_RING);

    for (int i = 0; i < SQUARE_RING.length / 3; i++) {
      Vector3f corner = camera.getScreenCoordinates(point(SQUARE_RING, i).add(earth));
      assertEquals(0f, distanceToOrbit(moon, 1, corner.x, corner.y), PIXEL_TOLERANCE);
    }
  }

  /** One point in three draws chords: a point read is on the line, one skipped is beside it. */
  @Test
  void readsEveryKthPointAndTheClosingOne() {
    float[] ring = circle(10);
    Geometry mars = attach(SolarSystemBody.MARS, null, ring);
    Vector3f third = camera.getScreenCoordinates(point(ring, 3));
    Vector3f skipped = camera.getScreenCoordinates(point(ring, 1));
    Vector3f closing =
        camera.getScreenCoordinates(point(ring, 9).add(point(ring, 0)).multLocal(0.5f));

    assertEquals(0f, distanceToOrbit(mars, 1, skipped.x, skipped.y), PIXEL_TOLERANCE);
    assertEquals(0f, distanceToOrbit(mars, 3, third.x, third.y), PIXEL_TOLERANCE);
    assertTrue(distanceToOrbit(mars, 3, skipped.x, skipped.y) > 5f, "point 1 is not read");
    assertEquals(
        0f, distanceToOrbit(mars, 3, closing.x, closing.y), PIXEL_TOLERANCE, "from 9 to the seam");
  }

  /** With one point in five, the seam itself falls on the stride. */
  @Test
  void closesARingWhoseSeamFallsOnTheStride() {
    float[] ring = circle(10);
    Geometry mars = attach(SolarSystemBody.MARS, null, ring);
    Vector3f start = camera.getScreenCoordinates(point(ring, 0));
    Vector3f opposite = camera.getScreenCoordinates(point(ring, 5));

    assertEquals(0f, distanceToOrbit(mars, 5, start.x, start.y), PIXEL_TOLERANCE);
    assertEquals(0f, distanceToOrbit(mars, 5, opposite.x, opposite.y), PIXEL_TOLERANCE);
    assertEquals(0f, distanceToOrbit(mars, 5, 640f, 360f), PIXEL_TOLERANCE, "there and back");
  }

  // ---------------------------------------------------------------------------------------------
  // What the camera does not draw
  // ---------------------------------------------------------------------------------------------

  /** A line that goes past the camera is seen up to the edge of the screen, and answers there. */
  @Test
  void followsALinePastTheCamera() {
    Geometry trace = trace(0f, 0f, 0f, 0f, 60f, 300f);
    Vector3f seen = camera.getScreenCoordinates(new Vector3f(0f, 10f, 50f));

    assertEquals(5f, distanceToTrace(trace, seen.x + 5f, seen.y), PIXEL_TOLERANCE);
  }

  @Test
  void aLineBehindTheCameraIsNowhere() {
    assertEquals(NOWHERE, distanceToTrace(trace(0f, -3f, 110f, 0f, 3f, 110f), 640f, 360f));
  }

  @Test
  void aLineCloserThanTheNearPlaneIsNowhere() {
    assertEquals(NOWHERE, distanceToTrace(trace(0f, -3f, 99.5f, 0f, 3f, 99.5f), 640f, 360f));
  }

  /**
   * Zoomed onto the inner planets, the far side of Pluto's ring is within the screen, not drawn.
   */
  @Test
  void aLineIsSeenUpToTheFarPlane() {
    float[] ring = {-300f, 0f, -500f, -300f, 100f, -1500f, 300f, 100f, -1500f, 300f, 0f, -500f};
    Geometry pluto = attach(SolarSystemBody.PLUTO, null, ring);
    Vector3f before = camera.getScreenCoordinates(new Vector3f(-300f, 35f, -850f));
    Vector3f beyond = camera.getScreenCoordinates(new Vector3f(-300f, 50f, -1000f));

    assertEquals(0f, distanceToOrbit(pluto, 1, before.x, before.y), PIXEL_TOLERANCE);
    assertEquals(NOWHERE, distanceToOrbit(pluto, 1, beyond.x, beyond.y));
  }

  @Test
  void skipsAnOrbitWhoseParentIsCulled() {
    Geometry mars = attach(SolarSystemBody.MARS, null, SQUARE_RING);
    Vector3f corner = camera.getScreenCoordinates(point(SQUARE_RING, 0));

    mars.getParent().setCullHint(Spatial.CullHint.Always);
    assertEquals(NOWHERE, distanceToOrbit(mars, 1, corner.x, corner.y));

    mars.getParent().setCullHint(Spatial.CullHint.Inherit);
    assertEquals(0f, distanceToOrbit(mars, 1, corner.x, corner.y), PIXEL_TOLERANCE);
  }

  @Test
  void skipsATraceThatIsCulled() {
    Geometry trace = trace(0f, -30f, 0f, 0f, 30f, 0f);
    trace.setCullHint(Spatial.CullHint.Always);

    assertEquals(NOWHERE, distanceToTrace(trace, 640f, 360f));
  }

  // ---------------------------------------------------------------------------------------------
  // What hides it
  // ---------------------------------------------------------------------------------------------

  /** What the far view draws lies behind all that the near view shows. */
  @Test
  void anOrbitLiesBehindAllThatTheNearViewShows() {
    Geometry mars = attach(SolarSystemBody.MARS, null, SQUARE_RING);
    Vector3f corner = camera.getScreenCoordinates(point(SQUARE_RING, 0));

    projector.lookAround(corner.x, corner.y, MARGIN_PX);
    projector.addOrbits(camera, Map.of(SolarSystemBody.MARS, mars), 1);

    ProjectedOrbit orbit = projector.projected().get(0);
    assertEquals(NOWHERE, orbit.distanceTo(corner.x, corner.y, MARGIN_PX, (x, y) -> 1e12f));
  }

  /** The depth of a trace is what tells the globe in front of it from the globe behind it. */
  @Test
  void aTraceLiesAtTheDepthItIsDrawnAt() {
    projector.lookAround(640f, 360f, MARGIN_PX);
    projector.addTrace(camera, ROCKET, trace(0f, -30f, 20f, 0f, 30f, 20f));

    ProjectedOrbit trace = projector.projected().get(0);
    assertEquals(0f, trace.distanceTo(640f, 360f, MARGIN_PX, (x, y) -> 80.1f), PIXEL_TOLERANCE);
    assertEquals(NOWHERE, trace.distanceTo(640f, 360f, MARGIN_PX, (x, y) -> 79.9f));
  }

  // ---------------------------------------------------------------------------------------------
  // The list
  // ---------------------------------------------------------------------------------------------

  /** The orbits come in body order, whatever the map's, and the traces after them. */
  @Test
  void listsTheOrbitsInBodyOrderThenTheTraces() {
    Map<SolarSystemBody, Geometry> orbits = new LinkedHashMap<>();
    orbits.put(SolarSystemBody.MARS, attach(SolarSystemBody.MARS, null, SQUARE_RING));
    orbits.put(SolarSystemBody.EARTH, attach(SolarSystemBody.EARTH, null, SQUARE_RING));
    Vector3f corner = camera.getScreenCoordinates(point(SQUARE_RING, 0));

    projector.lookAround(corner.x, corner.y, MARGIN_PX);
    projector.addOrbits(camera, orbits, 1);
    projector.addTrace(camera, ROCKET, trace(10f, -30f, 0f, 10f, 30f, 0f));

    assertEquals(
        List.of(
            new HoverSubject.Body(SolarSystemBody.EARTH),
            new HoverSubject.Body(SolarSystemBody.MARS),
            ROCKET),
        projector.projected().stream().map(ProjectedOrbit::subject).toList());
  }

  @Test
  void leavesOutWhatPassesFarFromTheCursor() {
    projector.lookAround(700f, 360f, MARGIN_PX);
    projector.addTrace(camera, ROCKET, trace(0f, -30f, 0f, 0f, 30f, 0f));

    assertTrue(projector.projected().isEmpty());
  }

  @Test
  void forgetsThePreviousFrame() {
    projector.lookAround(640f, 360f, MARGIN_PX);
    projector.addTrace(camera, ROCKET, trace(0f, -30f, 0f, 0f, 30f, 0f));
    assertEquals(1, projector.projected().size());

    projector.lookAround(640f, 360f, MARGIN_PX);

    assertTrue(projector.projected().isEmpty());
  }

  /**
   * Once the outputs have grown to size, a frame allocates nothing — measured as the bytes the
   * thread allocates during the second one, on a ring small enough on the screen for all of its 4
   * 096 points to pass by the cursor.
   */
  @Test
  void allocatesNothingOnceItsOutputsHaveGrown() {
    float[] ring = circle(4_096);
    for (int i = 0; i < ring.length; i++) {
      ring[i] *= 0.05f;
    }
    Map<SolarSystemBody, Geometry> orbits = new EnumMap<>(SolarSystemBody.class);
    orbits.put(SolarSystemBody.MARS, attach(SolarSystemBody.MARS, null, ring));
    Geometry trace = trace(ring);
    com.sun.management.ThreadMXBean threads =
        (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    long thread = Thread.currentThread().threadId();

    lookAt(orbits, trace);
    ProjectedOrbit first = projector.projected().get(0);
    threads.getThreadAllocatedBytes(thread);
    long before = threads.getThreadAllocatedBytes(thread);
    lookAt(orbits, trace);
    long allocated = threads.getThreadAllocatedBytes(thread) - before;

    assertEquals(2, projector.projected().size());
    assertSame(first, projector.projected().get(0));
    assertTrue(allocated < 1_024, "the second frame allocated " + allocated + " bytes");
  }

  private void lookAt(Map<SolarSystemBody, Geometry> orbits, Geometry trace) {
    projector.lookAround(640f, 360f, MARGIN_PX);
    projector.addOrbits(camera, orbits, 1);
    projector.addTrace(camera, ROCKET, trace);
  }

  // ---------------------------------------------------------------------------------------------
  // Helpers
  // ---------------------------------------------------------------------------------------------

  /** How far a place of the screen is found to be from a line. */
  @FunctionalInterface
  private interface Distance {
    float from(float x, float y);
  }

  private float distanceToTrace(Geometry trace, float x, float y) {
    projector.lookAround(x, y, MARGIN_PX);
    projector.addTrace(camera, ROCKET, trace);
    return found(x, y);
  }

  private float distanceToOrbit(Geometry orbit, int stride, float x, float y) {
    projector.lookAround(x, y, MARGIN_PX);
    projector.addOrbits(camera, Map.of(SolarSystemBody.MARS, orbit), stride);
    return found(x, y);
  }

  private float found(float x, float y) {
    List<ProjectedOrbit> projected = projector.projected();
    return projected.isEmpty()
        ? NOWHERE
        : projected.get(0).distanceTo(x, y, MARGIN_PX, ScreenCover.NONE);
  }

  private void assertSameDistances(float[] line, Distance found) {
    int near = 0;
    for (int x = 7; x < 1280; x += 41) {
      for (int y = 5; y < 720; y += 37) {
        double expected = distanceOnTheScreen(line, x, y);
        if (expected <= MARGIN_PX) {
          near++;
          assertEquals(expected, found.from(x, y), 0.05, "from " + x + ", " + y);
        } else {
          assertEquals(NOWHERE, found.from(x, y), "from " + x + ", " + y);
        }
      }
    }
    assertTrue(near > 50, "only " + near + " places near the line");
  }

  /** From the camera's own projection of every point of a line. */
  private double distanceOnTheScreen(float[] xyz, float x, float y) {
    double best = Double.POSITIVE_INFINITY;
    Vector3f from = camera.getScreenCoordinates(point(xyz, 0));
    for (int i = 1; i < xyz.length / 3; i++) {
      Vector3f to = camera.getScreenCoordinates(point(xyz, i));
      double dx = to.x - from.x;
      double dy = to.y - from.y;
      double t =
          Math.clamp(((x - from.x) * dx + (y - from.y) * dy) / (dx * dx + dy * dy), 0.0, 1.0);
      best = Math.min(best, Math.hypot(from.x + t * dx - x, from.y + t * dy - y));
      from = to;
    }
    return best;
  }

  /** A line that winds all over the screen, nearer to the camera and farther. */
  private static float[] spiral(int points) {
    float[] xyz = new float[points * 3];
    for (int i = 0; i < points; i++) {
      double a = 0.11 * i;
      xyz[i * 3] = (float) (0.2 * i * Math.cos(a));
      xyz[i * 3 + 1] = (float) (0.12 * i * Math.sin(a));
      xyz[i * 3 + 2] = (float) (40 * Math.sin(0.3 * a));
    }
    return xyz;
  }

  private static float[] circle(int points) {
    float[] xyz = new float[points * 3];
    for (int i = 0; i < points; i++) {
      double a = 2 * Math.PI * i / points;
      xyz[i * 3] = (float) (10 * Math.cos(a));
      xyz[i * 3 + 1] = (float) (10 * Math.sin(a));
    }
    return xyz;
  }

  /** A mission's trace, whose points are not closed into a ring. */
  private Geometry trace(float... xyz) {
    int points = xyz.length / 3;
    Mesh mesh = RibbonMeshBuilder.allocate(points, false, true);
    RibbonMeshBuilder.write(mesh, xyz, points, false);
    Geometry geometry = new Geometry("MissionTrajectory-rocket", mesh);
    root.attachChild(geometry);
    root.updateGeometricState();
    return geometry;
  }

  /**
   * Hangs a ribbon under its own orbit node, as {@code SceneGraph.OrbitLayer} does, optionally
   * translated as the Moon's node is onto the Earth.
   */
  private Geometry attach(SolarSystemBody body, Vector3f nodeTranslation, float[] xyz) {
    int points = xyz.length / 3;
    Mesh mesh = RibbonMeshBuilder.allocate(points, true, false);
    RibbonMeshBuilder.write(mesh, xyz, points, true);
    Geometry geometry = new Geometry("OrbitLine-" + body.name(), mesh);
    Node orbitNode = new Node("Orbit-" + body.name());
    if (nodeTranslation != null) {
      orbitNode.setLocalTranslation(nodeTranslation);
    }
    orbitNode.attachChild(geometry);
    root.attachChild(orbitNode);
    root.updateGeometricState();
    return geometry;
  }

  private static Vector3f point(float[] xyz, int i) {
    return new Vector3f(xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2]);
  }
}
