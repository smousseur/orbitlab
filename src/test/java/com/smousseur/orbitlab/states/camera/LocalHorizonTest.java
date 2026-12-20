package com.smousseur.orbitlab.states.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import org.junit.jupiter.api.Test;

/** The frame a followed object is looked at in: up is its vertical, ahead is where it flies. */
class LocalHorizonTest {

  private static final float TOLERANCE = 1e-5f;
  private static final double EARTH_RADIUS = 6_378_137.0;

  private static final Vector3f UP = new Vector3f(1f, 2f, -0.5f).normalizeLocal();
  private static final Vector3f FLIGHT = new Vector3f(-3f, 1f, 4f);

  @Test
  void theWorldFrameIsTheTurntableOfThePlanetViews() {
    CameraOrientation orientation = new CameraOrientation(1.2f, -0.4f);

    assertClose(
        orientation.offsetDirection(),
        LocalHorizon.WORLD.toWorld(orientation.offsetDirection()),
        TOLERANCE);
    assertClose(Vector3f.UNIT_Y, LocalHorizon.WORLD.up(), TOLERANCE);
  }

  @Test
  void upIsTheVerticalAndAheadIsTheLevelPartOfTheFlight() {
    LocalHorizon horizon = LocalHorizon.of(UP, FLIGHT, LocalHorizon.WORLD);

    assertClose(UP, horizon.up(), TOLERANCE);
    Vector3f level = FLIGHT.subtract(UP.mult(FLIGHT.dot(UP))).normalizeLocal();
    assertClose(level, horizon.toWorld(Vector3f.UNIT_X), TOLERANCE);
  }

  @Test
  void goingThereAndBackChangesNothing() {
    LocalHorizon horizon = LocalHorizon.of(UP, FLIGHT, LocalHorizon.WORLD);
    Vector3f place = new Vector3f(3f, -2f, 7f);

    assertClose(place, horizon.toLocal(horizon.toWorld(place)), 1e-4f);
  }

  @Test
  void aFlightWithNoHeadingKeepsTheLastOne() {
    LocalHorizon flying = LocalHorizon.of(UP, FLIGHT, LocalHorizon.WORLD);

    LocalHorizon climbing = LocalHorizon.of(UP, UP.mult(200f), flying);

    assertClose(flying.toWorld(Vector3f.UNIT_X), climbing.toWorld(Vector3f.UNIT_X), 1e-4f);
  }

  @Test
  void aHeadingAlongTheLastVerticalStillGivesAFrame() {
    LocalHorizon last = LocalHorizon.of(Vector3f.UNIT_Y, Vector3f.UNIT_X, LocalHorizon.WORLD);

    LocalHorizon horizon = LocalHorizon.of(Vector3f.UNIT_X, Vector3f.ZERO, last);

    assertClose(Vector3f.UNIT_X, horizon.up(), TOLERANCE);
    assertEquals(0f, horizon.toWorld(Vector3f.UNIT_X).dot(horizon.up()), TOLERANCE);
    assertEquals(1f, horizon.toWorld(Vector3f.UNIT_X).length(), TOLERANCE);
  }

  @Test
  void onArrivalTheRocketFliesToTheRightOfTheScreen() {
    LocalHorizon horizon = LocalHorizon.of(UP, FLIGHT, LocalHorizon.WORLD);
    Camera camera = new Camera(1280, 720);
    camera.setFrustumPerspective(20.8f, 1280f / 720f, 0.01f, 1000f);
    camera.setLocation(horizon.toWorld(LocalHorizon.arrivalAt(0).offsetDirection()).mult(10f));
    camera.lookAt(Vector3f.ZERO, horizon.up());

    Vector3f here = camera.getScreenCoordinates(Vector3f.ZERO);
    Vector3f ahead = camera.getScreenCoordinates(horizon.toWorld(Vector3f.UNIT_X));
    Vector3f above = camera.getScreenCoordinates(horizon.up());

    assertEquals(640f, here.x, 1f);
    assertTrue(ahead.x > here.x + 100f, "ahead is on the right: " + ahead);
    assertEquals(here.y, ahead.y, 1f);
    assertEquals(here.x, above.x, 1f);
    assertTrue(above.y > here.y + 100f, "up is up: " + above);
  }

  @Test
  void theHorizonIsFiveDegreesOverTheCentreWhateverTheAltitude() {
    assertEquals(5.0, arrivalElevation(0), 0.1);
    assertEquals(24.8, arrivalElevation(400_000), 0.5);
    assertEquals(86.3, arrivalElevation(35_786_000), 0.5);
  }

  @Test
  void theArrivalNeverStandsRightOverTheObject() {
    assertEquals(89.0, arrivalElevation(400_000_000.0), 0.01);
  }

  private static double arrivalElevation(double altitude) {
    double dip = Math.acos(EARTH_RADIUS / (EARTH_RADIUS + altitude));
    return -Math.toDegrees(LocalHorizon.arrivalAt(dip).pitchRad());
  }

  private static void assertClose(Vector3f expected, Vector3f actual, float tolerance) {
    assertTrue(expected.distance(actual) < tolerance, expected + " but was " + actual);
  }
}
