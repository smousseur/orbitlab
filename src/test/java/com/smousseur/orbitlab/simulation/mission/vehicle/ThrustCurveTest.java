package com.smousseur.orbitlab.simulation.mission.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrustCurve;
import org.junit.jupiter.api.Test;

/** The thrust of a solid motor over time, relative to its mean. */
class ThrustCurveTest {

  /** Rises, sags and rises again before its tail-off, like the grain of a large booster. */
  private static final ThrustCurve GRAIN =
      new ThrustCurve(new double[][] {{0, 8}, {10, 10}, {40, 5}, {70, 7}, {90, 6}, {100, 0}});

  @Test
  void aStraightLineHasItsMeanHalfway() {
    ThrustCurve line = new ThrustCurve(new double[][] {{0, 200}, {100, 0}});

    assertEquals(2.0, line.level(0.0), 1e-12);
    assertEquals(1.0, line.level(50.0), 1e-12);
    assertEquals(75.0, line.burnt(50.0), 1e-9);
  }

  @Test
  void theKnotsKeepTheirProportions() {
    double unit = GRAIN.level(0.0) / 8.0;

    assertEquals(10.0 * unit, GRAIN.level(10.0), 1e-12);
    assertEquals(5.0 * unit, GRAIN.level(40.0), 1e-12);
    assertEquals(7.0 * unit, GRAIN.level(70.0), 1e-12);
  }

  /** What makes the declared thrust of the motor its mean: the whole load goes over the burn. */
  @Test
  void theWholeBurnIsWorthItsDurationAtTheMeanThrust() {
    assertEquals(100.0, GRAIN.burnSeconds(), 0.0);
    assertEquals(100.0, GRAIN.burnt(100.0), 1e-9);
  }

  @Test
  void whatIsBurntIsTheSumOfTheThrustSoFar() {
    double step = 1.0e-3;
    double sum = 0.0;
    for (int i = 0; i < 63_000; i++) {
      sum += step * GRAIN.level((i + 0.5) * step);
    }

    assertEquals(sum, GRAIN.burnt(63.0), 1e-6);
  }

  @Test
  void theThrustNeverLeavesTheRangeOfTheTwoKnotsAroundIt() {
    for (double t = 10.0; t <= 40.0; t += 0.25) {
      double level = GRAIN.level(t);
      assertTrue(level <= GRAIN.level(10.0) + 1e-12 && level >= GRAIN.level(40.0) - 1e-12);
    }
  }

  @Test
  void nothingBurnsAfterTheEnd() {
    assertEquals(0.0, GRAIN.level(100.5), 0.0);
    assertEquals(100.0, GRAIN.burnt(250.0), 1e-9);
  }

  @Test
  void aCurveThatIsNotABurnIsRefused() {
    assertRefused(new double[][] {{0, 5}});
    assertRefused(new double[][] {{1, 5}, {10, 0}});
    assertRefused(new double[][] {{0, 5}, {10, 4}, {10, 0}});
    assertRefused(new double[][] {{0, 5}, {10, 4}, {5, 0}});
    assertRefused(new double[][] {{0, 5}, {10, -1}});
    assertRefused(new double[][] {{0, 0}, {10, 0}});
  }

  private static void assertRefused(double[][] knots) {
    assertThrows(IllegalArgumentException.class, () -> new ThrustCurve(knots));
  }
}
