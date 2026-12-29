package com.smousseur.orbitlab.simulation.mission.vehicle;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.CoreThrottle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import org.junit.jupiter.api.Test;

class AscentProfileTest {

  private static final CoreThrottle FULL_CORE = CoreThrottle.FULL_THRUST;

  @Test
  void aProfileReducesNoThrustUnlessItSaysSo() {
    assertTrue(new AscentProfile(7.0, 3.0, 2.0, FULL_CORE, 55_000.0).throttle().isFullThrust());
  }

  /** The vertical ascent is flown at full thrust: a reduction starting inside it would be cut. */
  @Test
  void aReductionStartingBeforeTheTurnIsRefused() {
    assertDoesNotThrow(() -> reducingFrom(7.0));
    assertThrows(IllegalArgumentException.class, () -> reducingFrom(6.9));
  }

  private static AscentProfile reducingFrom(double seconds) {
    return new AscentProfile(
        7.0,
        3.0,
        2.0,
        FULL_CORE,
        55_000.0,
        new ThrottleProgram(0.7, seconds, 75.0, Double.POSITIVE_INFINITY));
  }

  @Test
  void validProfile_accepted() {
    AscentProfile profile = new AscentProfile(7.0, 3.0, 2.0);
    assertEquals(7.0, profile.verticalAscentDuration(), 1e-9);
    assertEquals(3.0, profile.pitchKickAngleDeg(), 1e-9);
    assertEquals(2.0, profile.interstageCoastDuration(), 1e-9);
  }

  @Test
  void zeroInterstageCoast_accepted() {
    assertEquals(0.0, new AscentProfile(7.0, 3.0, 0.0).interstageCoastDuration(), 1e-9);
  }

  @Test
  void nonPositiveVerticalAscent_rejected() {
    assertThrows(IllegalArgumentException.class, () -> new AscentProfile(0.0, 3.0, 2.0));
    assertThrows(IllegalArgumentException.class, () -> new AscentProfile(-1.0, 3.0, 2.0));
  }

  @Test
  void pitchKickOutOfRange_rejected() {
    assertThrows(IllegalArgumentException.class, () -> new AscentProfile(7.0, 0.0, 2.0));
    assertThrows(IllegalArgumentException.class, () -> new AscentProfile(7.0, 90.0, 2.0));
  }

  @Test
  void negativeInterstageCoast_rejected() {
    assertThrows(IllegalArgumentException.class, () -> new AscentProfile(7.0, 3.0, -0.1));
  }

  @Test
  void aProfileHoldsItsCoreBackOnlyWhenItSaysSo() {
    AscentProfile full = new AscentProfile(7.0, 3.0, 2.0);
    AscentProfile throttled = new AscentProfile(7.0, 3.0, 2.0, new CoreThrottle(0.51, 10.0));

    assertEquals(CoreThrottle.FULL_THRUST, full.coreThrottle());
    assertFalse(full.throttlesCore());
    assertEquals(new CoreThrottle(0.51, 10.0), throttled.coreThrottle());
    assertTrue(throttled.throttlesCore());
  }

  @Test
  void aCoreHeldBackBeforeTheTurnIsRefused() {
    assertDoesNotThrow(() -> new AscentProfile(7.0, 3.0, 2.0, new CoreThrottle(0.5, 7.0)));
    assertThrows(
        IllegalArgumentException.class,
        () -> new AscentProfile(7.0, 3.0, 2.0, new CoreThrottle(0.5, 6.9)));
  }

  @Test
  void maxDynamicPressure_isUnlimitedUnlessDeclared() {
    assertEquals(
        Double.POSITIVE_INFINITY, new AscentProfile(7.0, 3.0, 2.0, FULL_CORE).maxDynamicPressure());
    assertEquals(
        55_000.0, new AscentProfile(7.0, 3.0, 2.0, FULL_CORE, 55_000.0).maxDynamicPressure(), 1e-9);
  }

  @Test
  void maxSideLoad_isUnlimitedUnlessDeclared() {
    assertEquals(Double.POSITIVE_INFINITY, new AscentProfile(7.0, 3.0, 2.0).maxSideLoad());
    assertEquals(
        Double.POSITIVE_INFINITY,
        new AscentProfile(7.0, 3.0, 2.0, FULL_CORE, 55_000.0, ThrottleProgram.FULL_THRUST)
            .maxSideLoad());
    assertEquals(2_000.0, limitedInSideLoad(2_000.0).maxSideLoad(), 1e-9);
  }

  @Test
  void maxSideLoad_notPositive_rejected() {
    for (double limit : new double[] {0.0, -1.0, Double.NaN}) {
      assertThrows(
          IllegalArgumentException.class, () -> limitedInSideLoad(limit), "limit " + limit);
    }
  }

  private static AscentProfile limitedInSideLoad(double limit) {
    return new AscentProfile(
        7.0, 3.0, 2.0, FULL_CORE, 55_000.0, limit, ThrottleProgram.FULL_THRUST);
  }

  @Test
  void maxDynamicPressure_notPositive_rejected() {
    for (double limit : new double[] {0.0, -1.0, Double.NaN}) {
      assertThrows(
          IllegalArgumentException.class,
          () -> new AscentProfile(7.0, 3.0, 2.0, FULL_CORE, limit),
          "limit " + limit);
    }
  }
}
