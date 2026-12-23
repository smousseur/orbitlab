package com.smousseur.orbitlab.engine.scene.hover;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.smousseur.orbitlab.core.SolarSystemBody;
import org.junit.jupiter.api.Test;

/** The part of the screen the globe hides, and from which depth on. */
class GlobeCoverTest {

  private static final float WIDTH = 1280f;
  private static final float HEIGHT = 720f;
  private static final double RADIUS = 6_378.137;
  private static final double POLAR_RADIUS = 6_356.752;

  /** The cover stops short of the drawn globe by this part of its radius, and no more. */
  private static final double MARGIN = 5e-4;

  @Test
  void hidesWhatIsDeeperThanTheFaceTurnedToTheCamera() {
    Camera camera = camera(20_000f);

    float depth = sphere(camera, Vector3f.ZERO).depthAt(WIDTH / 2, HEIGHT / 2);

    assertEquals(20_000 - RADIUS, depth, RADIUS * MARGIN);
  }

  @Test
  void hidesNothingBesideTheGlobe() {
    Camera camera = camera(20_000f);
    GlobeCover globe = sphere(camera, Vector3f.ZERO);
    double limb = Math.tan(Math.asin(RADIUS / 20_000)) * pixelsPerSlope(camera);

    assertTrue(Float.isFinite(globe.depthAt(WIDTH / 2 + (float) limb - 1f, HEIGHT / 2)));
    assertEquals(Float.POSITIVE_INFINITY, globe.depthAt(WIDTH / 2 + (float) limb + 1f, HEIGHT / 2));
  }

  /** The depth is the one a point is projected with: along the view axis, not along the ray. */
  @Test
  void measuresTheDepthAlongTheViewAxis() {
    Camera camera = camera(20_000f);
    Vector3f onTheFace = new Vector3f(3_000f, 2_000f, 0f);
    onTheFace.z = (float) Math.sqrt(RADIUS * RADIUS - onTheFace.lengthSquared());
    Vector3f screen = camera.getScreenCoordinates(onTheFace);

    float depth = sphere(camera, Vector3f.ZERO).depthAt(screen.x, screen.y);

    assertEquals(20_000 - onTheFace.z, depth, 2 * RADIUS * MARGIN);
  }

  @Test
  void followsTheGlobeWhereItIsDrawn() {
    Camera camera = camera(20_000f);
    Vector3f centre = new Vector3f(-4_000f, 1_000f, -30_000f);
    Vector3f screen = camera.getScreenCoordinates(centre);

    GlobeCover globe = sphere(camera, centre);

    assertEquals(50_000 - RADIUS, globe.depthAt(screen.x, screen.y), 100);
    assertEquals(Float.POSITIVE_INFINITY, globe.depthAt(screen.x + 200f, screen.y));
  }

  @Test
  void aGlobeBehindTheCameraHidesNothing() {
    Camera camera = camera(20_000f);

    GlobeCover globe = sphere(camera, new Vector3f(0f, 0f, 60_000f));

    assertEquals(Float.POSITIVE_INFINITY, globe.depthAt(WIDTH / 2, HEIGHT / 2));
  }

  /** The Earth is drawn flattened: at its pole the globe ends 21 km sooner than at its equator. */
  @Test
  void endsSoonerAtThePolesOfAFlattenedGlobe() {
    Camera camera = camera(20_000f);
    GlobeCover globe = new GlobeCover(camera, Vector3f.ZERO, Vector3f.UNIT_Y, RADIUS, POLAR_RADIUS);
    double equator = Math.tan(Math.asin(RADIUS / 20_000)) * pixelsPerSlope(camera);
    double pole = Math.tan(Math.asin(POLAR_RADIUS / 20_000)) * pixelsPerSlope(camera);

    assertEquals(equator, reach(globe, 1, 0), 0.4);
    assertEquals(pole, reach(globe, 0, 1), 0.4);
  }

  /** A trace that starts on the ground is seen there, at the pole as at the equator. */
  @Test
  void neverHidesItsOwnGroundFromAbove() {
    Camera camera = camera(20_000f);
    camera.setLocation(new Vector3f(0f, 20_000f, 100f));
    camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Z);
    GlobeCover globe = new GlobeCover(camera, Vector3f.ZERO, Vector3f.UNIT_Y, RADIUS, POLAR_RADIUS);
    Vector3f pole = new Vector3f(0f, (float) POLAR_RADIUS, 0f);
    Vector3f screen = camera.getScreenCoordinates(pole);

    float toThePole = camera.getDirection().dot(pole.subtract(camera.getLocation()));

    assertTrue(globe.depthAt(screen.x, screen.y) > toThePole);
  }

  /** The pole of the Earth points up in the scene, and the globe drawn there is WGS84. */
  @Test
  void coversTheEarthAsItIsDrawn() {
    Camera camera = camera(20_000f);
    GlobeCover earth = GlobeCover.of(camera, SolarSystemBody.EARTH, Vector3f.ZERO);

    assertEquals(
        Math.tan(Math.asin(RADIUS / 20_000)) * pixelsPerSlope(camera), reach(earth, 1, 0), 0.4);
    assertEquals(
        Math.tan(Math.asin(POLAR_RADIUS / 20_000)) * pixelsPerSlope(camera),
        reach(earth, 0, 1),
        0.4);
  }

  @Test
  void coversTheMoonAsASphere() {
    Camera camera = camera(5_000f);
    GlobeCover moon = GlobeCover.of(camera, SolarSystemBody.MOON, Vector3f.ZERO);
    double limb = Math.tan(Math.asin(1_737.4 / 5_000)) * pixelsPerSlope(camera);

    assertEquals(limb, reach(moon, 1, 0), 0.4);
    assertEquals(limb, reach(moon, 0, 1), 0.4);
  }

  /** How far from the middle of the screen the globe goes in one direction, in pixels. */
  private static double reach(GlobeCover globe, int dx, int dy) {
    float px = 0f;
    while (Float.isFinite(globe.depthAt(WIDTH / 2 + dx * px, HEIGHT / 2 + dy * px))) {
      px += 0.1f;
    }
    return px;
  }

  private static GlobeCover sphere(Camera camera, Vector3f centre) {
    return new GlobeCover(camera, centre, Vector3f.UNIT_Y, RADIUS, RADIUS);
  }

  private static double pixelsPerSlope(Camera camera) {
    return HEIGHT / 2 * camera.getFrustumNear() / camera.getFrustumTop();
  }

  /** On the z axis, looking at the origin. */
  private static Camera camera(float distance) {
    Camera camera = new Camera((int) WIDTH, (int) HEIGHT);
    camera.setFrustumPerspective(45f, WIDTH / HEIGHT, 1f, 500_000f);
    camera.setLocation(new Vector3f(0f, 0f, distance));
    camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
    return camera;
  }
}
