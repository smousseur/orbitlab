package com.smousseur.orbitlab.ui.mission.wizard.step.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The inclination proposed for a launch site, which has to stand once the user makes it theirs:
 * written with three decimals, the latitude itself can fall just under what the site reaches.
 */
class EarthOrbitInclinationTest {

  /** A hundredth of a degree from which the ascent is flown to a plane instead of falling in it. */
  private static final double COMMANDED_PLANE_THRESHOLD_DEG = 0.01;

  @ParameterizedTest
  @CsvSource({
    "5.236, 5.236",
    "28.562, 28.562",
    "45.965, 45.965",
    "34.632, 34.632",
    "30.400, 30.400"
  })
  void isTheLatitudeOfEachSiteOfTheList(double latitude, String proposed) {
    assertEquals(proposed, EarthOrbitDynamicParameters.proposedInclination(latitude));
  }

  @ParameterizedTest
  @CsvSource({"28.5624, 28.563", "-28.5624, 28.563", "0, 0.000", "90, 90.000", "89.9996, 90.000"})
  void isTheSmallestOneTheSiteReaches(double latitude, String proposed) {
    assertEquals(proposed, EarthOrbitDynamicParameters.proposedInclination(latitude));
  }

  @Test
  void isReachedFromEveryLatitudeAndFliesTheSamePlane() {
    for (int i = 0; i <= 900_000; i += 7) {
      double latitude = i / 10_000.0;
      double proposed =
          Double.parseDouble(EarthOrbitDynamicParameters.proposedInclination(latitude));

      LaunchPlane.ofDegrees(proposed).requireReachableFrom(latitude);
      assertTrue(
          proposed - latitude < COMMANDED_PLANE_THRESHOLD_DEG,
          () -> "a plane of its own from " + latitude);
    }
  }

  @ParameterizedTest
  @CsvSource({
    "5.236, 5.236 to 174.764 deg",
    "28.562, 28.562 to 151.438 deg",
    "28.5624, 28.563 to 151.437 deg",
    "45.965, 45.965 to 134.035 deg"
  })
  void theBandNamesTwoBoundsTheFieldAccepts(double latitude, String band) {
    assertEquals(band, EarthOrbitDynamicParameters.reachableBand(latitude));

    String[] bounds = band.replace(" deg", "").split(" to ");
    LaunchPlane.ofDegrees(Double.parseDouble(bounds[0])).requireReachableFrom(latitude);
    LaunchPlane.ofDegrees(Double.parseDouble(bounds[1])).requireReachableFrom(latitude);
  }
}
