package com.smousseur.orbitlab.simulation.mission.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.CoreThrottle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** A core that leaves the pad at full thrust and comes down to a level of its own. */
class CoreThrottleTest {

  @ParameterizedTest
  @CsvSource({"0, 1.0", "10, 1.0", "12, 0.75", "14, 0.5", "300, 0.5"})
  void theCoreLeavesAtFullThrustThenComesDownAndStaysThere(double seconds, double expected) {
    assertEquals(expected, new CoreThrottle(0.5, 10.0).fraction(seconds), 1e-12);
  }

  /** A corner in the thrust makes the integrator retry its steps: the ramp opens and ends flat. */
  @ParameterizedTest
  @CsvSource({"10.2, 1.0", "13.8, 0.5"})
  void theRampLeavesAndReachesItsLevelsWithoutACorner(double seconds, double level) {
    assertEquals(level, new CoreThrottle(0.5, 10.0).fraction(seconds), 1e-3);
  }

  @Test
  void aCoreAtFullThrustIsNeverHeldBack() {
    assertTrue(CoreThrottle.FULL_THRUST.isFullThrust());
    assertEquals(1.0, CoreThrottle.FULL_THRUST.fraction(100.0), 0.0);
    assertFalse(new CoreThrottle(0.5, 10.0).isFullThrust());
  }

  @ParameterizedTest
  @CsvSource({"0.0, 10", "-0.1, 10", "1.01, 10", "NaN, 10", "0.5, -1", "0.5, NaN"})
  void aThrottleThatCannotBeFlownIsRefused(double level, double start) {
    assertThrows(IllegalArgumentException.class, () -> new CoreThrottle(level, start));
  }
}
