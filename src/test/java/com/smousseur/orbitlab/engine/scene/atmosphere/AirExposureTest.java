package com.smousseur.orbitlab.engine.scene.atmosphere;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** How bright the picture of the air is: from the ground to space, and from noon to night. */
class AirExposureTest {

  private static final double NOON = 60.0;
  private static final double NIGHT = -30.0;

  @Test
  void theSkyIsBrighterOnTheGroundThanInSpace() {
    assertEquals(2.5, AirExposure.seenFrom(0.0, NOON), 1e-9);
    assertEquals(1.13, AirExposure.seenFrom(50.0, NOON), 0.01);
    assertEquals(1.0, AirExposure.seenFrom(400.0, NOON), 1e-3);
  }

  /** The ground is drawn up to half a kilometre too low, and the camera can stand on it. */
  @Test
  void theGroundDrawnTooLowIsStillTheGround() {
    assertEquals(AirExposure.seenFrom(0.0, 3.0), AirExposure.seenFrom(-0.5, 3.0));
  }

  @Test
  void theEyeOpensAsTheSunSetsAndNoFurtherAtNight() {
    assertEquals(AirExposure.seenFrom(0.0, NOON), AirExposure.seenFrom(0.0, 8.0));
    double before = AirExposure.seenFrom(0.0, 8.0);
    for (double sun = 7.0; sun >= -7.0; sun -= 1.0) {
      double now = AirExposure.seenFrom(0.0, sun);
      assertTrue(now > before, "Sun at " + sun);
      before = now;
    }
    assertEquals(AirExposure.seenFrom(0.0, -7.0), AirExposure.seenFrom(0.0, NIGHT));
  }

  /**
   * The light of the sky seen from the pad, measured in the application on the side away from the
   * Sun, where it goes the slowest at first: the picture must not open faster than that light goes,
   * or the sky would brighten again on its way to the night.
   */
  @Test
  void theSkyNeverBrightensAsTheSunSets() {
    double[] sun = {12, 8, 6, 4, 2, 0, -2, -4, -8};
    double[] light = {0.1348, 0.1131, 0.0989, 0.0785, 0.0529, 0.0255, 0.0057, 6.6e-4, 1.3e-5};
    for (int i = 1; i < sun.length; i++) {
      double before = light[i - 1] * AirExposure.seenFrom(0.0, sun[i - 1]);
      double after = light[i] * AirExposure.seenFrom(0.0, sun[i]);
      assertTrue(after < before, "Sun from " + sun[i - 1] + " to " + sun[i]);
    }
  }

  /** Nothing of the night on the ground is left in orbit, where the Sun never leaves the view. */
  @Test
  void theHeightOfTheSunDoesNotMatterInSpace() {
    assertEquals(AirExposure.seenFrom(400.0, NOON), AirExposure.seenFrom(400.0, NIGHT), 1e-3);
  }

  /** A jump would flash on the screen during a climb, or as the days go by in fast motion. */
  @Test
  void nothingJumps() {
    for (double height = -1.0; height < 400.0; height += 0.5) {
      for (double sun = -90.0; sun < 90.0; sun += 0.5) {
        double here = AirExposure.seenFrom(height, sun);
        assertEquals(1.0, AirExposure.seenFrom(height, sun + 0.01) / here, 0.01);
        assertEquals(1.0, AirExposure.seenFrom(height + 0.01, sun) / here, 0.01);
      }
    }
  }
}
