package com.smousseur.orbitlab.simulation.mission.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.CoreThrottle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.orekit.utils.Constants;

/** The thrust a launcher holds back while it climbs, on an engine burning 10 kg/s at 300 s. */
class ThrottleProgramTest {

  private static final double G0 = Constants.G0_STANDARD_GRAVITY;
  private static final PropulsionSystem ENGINE = new PropulsionSystem(300.0, 10.0 * 300.0 * G0);
  private static final double NO_LIMIT = Double.POSITIVE_INFINITY;

  private static final ThrottleProgram REDUCTION = new ThrottleProgram(0.7, 30.0, 75.0, NO_LIMIT);

  /** Twelve times its weight at 250 kg, six at 500 kg. */
  private static final ThrottleProgram SIX_G = new ThrottleProgram(1.0, 0.0, 0.0, 6.0);

  private static final CoreThrottle HALF_CORE = new CoreThrottle(0.5, 20.0);

  /** Eight kilograms a second of boosters beside two of a core. */
  private static final ThrottleProgram BLOCK = REDUCTION.besideCore(HALF_CORE, 0.2);

  /** Each ramp of 4 s counts for half: the boosters spare 0.3 over 41 s, the core half over 78. */
  private static final double BOOSTERS_IN_100_S = 8.0 * (100.0 - 0.3 * 41.0);

  private static final double CORE_IN_100_S = 2.0 * (100.0 - 0.5 * 78.0);

  @Test
  void fullThrust_reducesNothing() {
    assertTrue(ThrottleProgram.FULL_THRUST.isFullThrust());
    assertEquals(1.0, ThrottleProgram.FULL_THRUST.fraction(50.0, 1.0, ENGINE.thrust()), 0.0);
  }

  @Test
  void aProgramThatReducesEitherWayIsNotFullThrust() {
    assertFalse(REDUCTION.isFullThrust());
    assertFalse(SIX_G.isFullThrust());
  }

  @ParameterizedTest
  @CsvSource({
    "0, 1.0",
    "30, 1.0",
    "32, 0.85",
    "34, 0.7",
    "50, 0.7",
    "71, 0.7",
    "73, 0.85",
    "75, 1.0",
    "200, 1.0"
  })
  void theReductionRampsDownHoldsAndRampsBackUp(double seconds, double expected) {
    assertEquals(expected, REDUCTION.fraction(seconds, 6_000.0, ENGINE.thrust()), 1e-12);
  }

  /** A corner in the thrust makes the integrator retry its steps: each ramp opens and ends flat. */
  @ParameterizedTest
  @CsvSource({"30.2, 1.0", "33.8, 0.7", "71.2, 0.7", "74.8, 1.0"})
  void theRampsLeaveAndReachTheirLevelsWithoutACorner(double seconds, double level) {
    assertEquals(level, REDUCTION.fraction(seconds, 6_000.0, ENGINE.thrust()), 5e-4);
  }

  @Test
  void theLoadFactorIsHeldAtItsLimitAsTheMassFalls() {
    assertEquals(1.0, SIX_G.fraction(0.0, 6_000.0, ENGINE.thrust()), 0.0);
    assertEquals(0.5, SIX_G.fraction(0.0, 250.0, ENGINE.thrust()), 1e-12);
  }

  @Test
  void theLowerOfTheTwoReductionsApplies() {
    ThrottleProgram both = new ThrottleProgram(0.7, 30.0, 75.0, 6.0);

    assertEquals(0.5, both.fraction(50.0, 250.0, ENGINE.thrust()), 1e-12);
    assertEquals(0.7, both.fraction(50.0, 450.0, ENGINE.thrust()), 1e-12);
  }

  /** To the bit: this is what keeps a launcher declaring no program on its flown trajectories. */
  @Test
  void atFullThrustABurnLastsItsPropellantOverTheFlow() {
    double flow = ENGINE.thrust() / (ENGINE.isp() * G0);

    assertEquals(
        1_234.5 / flow,
        ThrottleProgram.FULL_THRUST.burnDuration(7.0, 6_000.0, 1_234.5, ENGINE),
        0.0);
  }

  /** The two ramps of 4 s count for half: 0.3 of the flow is spared over 41 s. */
  @Test
  void aBurnLastsLongerByWhatTheReductionSpared() {
    assertEquals(100.0 + 0.3 * 41.0, REDUCTION.burnDuration(7.0, 6_000.0, 1_000.0, ENGINE), 1e-6);
  }

  @Test
  void aBurnIgnitedAfterTheReductionIsNotMadeLonger() {
    assertEquals(100.0, REDUCTION.burnDuration(80.0, 6_000.0, 1_000.0, ENGINE), 1e-6);
  }

  /**
   * From 600 kg the engine reaches 6 g at 500 kg, after 10 s. Held there, the mass falls as an
   * exponential, and the last 200 kg take {@code Isp / 6 · ln(500 / 300)}.
   */
  @Test
  void aBurnHeldAtItsLoadFactorSlowsDownAsTheMassFalls() {
    assertEquals(
        10.0 + 50.0 * Math.log(500.0 / 300.0),
        SIX_G.burnDuration(100.0, 600.0, 300.0, ENGINE),
        1e-4);
  }

  /** Boosters at 0.7 of their thrust and a core at half of its own, a fifth of the block. */
  @ParameterizedTest
  @CsvSource({"10, 1.0", "27, 0.9", "50, 0.66", "80, 0.9"})
  void besideTheBoostersTheCoreHoldsItsOwnLevel(double seconds, double expected) {
    assertEquals(expected, BLOCK.fraction(seconds, 6_000.0, ENGINE.thrust()), 1e-12);
    assertFalse(BLOCK.isFullThrust());
  }

  @Test
  void aBlockWhereNothingIsHeldBackIsAtFullThrustToTheBit() {
    ThrottleProgram block =
        ThrottleProgram.FULL_THRUST.besideCore(CoreThrottle.FULL_THRUST, 0.0817);

    assertTrue(block.isFullThrust());
    assertEquals(1.0, block.fraction(50.0, 1.0, ENGINE.thrust()), 0.0);
  }

  @Test
  void aBlockLastsLongerByWhatBothSpared() {
    assertEquals(
        100.0, BLOCK.burnDuration(0.0, 6_000.0, BOOSTERS_IN_100_S + CORE_IN_100_S, ENGINE), 1e-4);
  }

  @Test
  void theCoreBurnsAtItsOwnLevelWhatTheBoostersDoNot() {
    assertEquals(CORE_IN_100_S, BLOCK.burntByTheCore(6_000.0, BOOSTERS_IN_100_S, ENGINE), 1e-3);
    assertEquals(
        BOOSTERS_IN_100_S,
        BLOCK.burntByTheBoosters(6_000.0, BOOSTERS_IN_100_S + CORE_IN_100_S, ENGINE),
        1e-3);
  }

  /**
   * The core burns 46 kg over its first 24 s, beside 192 of the boosters, then one eighth of what
   * they do. The block meets its 6 g at 500 kg, long before they have burnt their 1 000.
   */
  @Test
  void theLoadFactorHoldsBothBackInTheSameProportion() {
    ThrottleProgram block = SIX_G.besideCore(HALF_CORE, 0.2);

    assertEquals(46.0 + 808.0 / 8.0, block.burntByTheCore(1_500.0, 1_000.0, ENGINE), 1e-2);
  }

  @ParameterizedTest
  @CsvSource({
    "0.0, 30, 75, 6",
    "1.1, 30, 75, 6",
    "NaN, 30, 75, 6",
    "0.7, -1, 75, 6",
    "0.7, 30, 37, 6",
    "0.7, 30, 75, 0",
    "0.7, 30, 75, NaN"
  })
  void aProgramThatCannotBeFlownIsRefused(double level, double start, double end, double limit) {
    assertThrows(
        IllegalArgumentException.class, () -> new ThrottleProgram(level, start, end, limit));
  }
}
