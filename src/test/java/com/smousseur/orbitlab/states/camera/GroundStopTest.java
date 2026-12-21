package com.smousseur.orbitlab.states.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.smousseur.orbitlab.engine.view.JmeVectorAdapter;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The camera never goes under the ground: it slides over it, around what it looks at. */
class GroundStopTest {

  private static final double RADIUS = 6_378_137.0;
  private static final double CLEARANCE = 10.0;

  private static final Vector3f UP = new Vector3f(1f, 2f, -0.5f).normalizeLocal();
  private static final LocalHorizon HORIZON =
      LocalHorizon.of(UP, new Vector3f(-3f, 1f, 4f), LocalHorizon.WORLD);

  private static GroundStop at(double height) {
    Vector3D pivot = JmeVectorAdapter.toVector3D(UP).normalize().scalarMultiply(RADIUS + height);
    return new GroundStop(pivot, place -> place.getNorm() - RADIUS);
  }

  private static CameraOrientation looking(double yawDeg, double elevationDeg) {
    return new CameraOrientation(
        (float) Math.toRadians(yawDeg), (float) -Math.toRadians(elevationDeg));
  }

  private static double heightOf(GroundStop ground, CameraOrientation orientation, double meters) {
    Vector3D offset =
        JmeVectorAdapter.toVector3D(HORIZON.toWorld(orientation.offsetDirection())).normalize();
    return ground.heightAbove().applyAsDouble(ground.pivot().add(meters, offset));
  }

  @Test
  void aCameraOverTheGroundIsLeftAlone() {
    CameraOrientation wanted = looking(30, 5);

    assertSame(wanted, at(50).above(HORIZON, wanted, 350));
  }

  @Test
  void inOrbitTheCameraMayGoUnderTheRocket() {
    CameraOrientation wanted = looking(30, -80);

    assertSame(wanted, at(400_000).above(HORIZON, wanted, 350));
  }

  @ParameterizedTest
  @ValueSource(doubles = {-5, -20, -45, -70, -89})
  void onThePadTheCameraStopsTenMetresOverTheGround(double elevation) {
    GroundStop ground = at(50);

    CameraOrientation kept = ground.above(HORIZON, looking(30, elevation), 350);

    double height = heightOf(ground, kept, 350);
    if (elevation > -6) {
      assertTrue(height >= CLEARANCE, "height " + height);
    } else {
      assertEquals(CLEARANCE, height, 0.5);
    }
    assertEquals(Math.toRadians(30), kept.yawRad(), 1e-6);
  }

  @ParameterizedTest
  @ValueSource(doubles = {1e3, 1e5, 3.9e5, 4.5e5, 1e6, 5e6, 1.2e7, 5e7, 1e9})
  void zoomingOutFromUnderAnOrbitGoesRoundTheEarth(double distance) {
    GroundStop ground = at(400_000);

    CameraOrientation kept = ground.above(HORIZON, looking(-120, -85), distance);

    double height = heightOf(ground, kept, distance);
    // The angles are floats, worth a metre from twelve thousand kilometres away.
    assertTrue(height >= CLEARANCE - 0.5 - 1e-7 * distance, "height " + height);
  }

  @Test
  void theGroundItMeetsIsTheOneUnderTheCameraAndNotUnderTheRocket() {
    Vector3D pivot = JmeVectorAdapter.toVector3D(UP).normalize().scalarMultiply(RADIUS + 50);
    GroundStop slope =
        new GroundStop(pivot, place -> place.getNorm() - RADIUS - 0.2 * place.distance(pivot));

    CameraOrientation kept = slope.above(HORIZON, looking(0, -60), 350);

    assertEquals(CLEARANCE, heightOf(slope, kept, 350), 0.5);
  }

  @Test
  void aGroundNobodyKnowsYetStopsNothing() {
    GroundStop unknown = new GroundStop(new Vector3D(RADIUS, 0, 0), place -> Double.NaN);
    CameraOrientation wanted = looking(0, -60);

    assertSame(wanted, unknown.above(HORIZON, wanted, 350));
  }
}
