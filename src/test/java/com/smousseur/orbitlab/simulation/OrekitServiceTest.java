package com.smousseur.orbitlab.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService.BurnSpec;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.orekit.utils.Constants;

/**
 * Unit tests for the late-ignition max-step sizing ({@link OrekitService#burnLimitedMaxStep} and
 * {@link OrekitService#burnAwareMaxStep}). Pure arithmetic — no {@code orekit-data.zip} required.
 */
class OrekitServiceTest {

  private static double burnToZeroSeconds(double thrust, double isp, double mass) {
    double massFlow = thrust / (isp * Constants.G0_STANDARD_GRAVITY);
    return mass / massFlow;
  }

  @Test
  void burnLimitedMaxStep_noBurns_returnsCoastCap() {
    assertEquals(OrekitService.COAST_MAX_STEP, OrekitService.burnLimitedMaxStep(), 0.0);
  }

  @Test
  void burnLimitedMaxStep_falconHeavyUpperStage_keepsCalibratedCap() {
    // FH upper stage: 981 kN, isp 348 s, ~16.24 t → ~56 s to depletion, comfortably above the cap,
    // so the proven SAFE_MAX_STEP is preserved: the calibrated FH stepping does not change.
    BurnSpec s2 = new BurnSpec(981_000, 348, 16_238.0);
    assertEquals(OrekitService.SAFE_MAX_STEP, OrekitService.burnLimitedMaxStep(s2), 0.0);
  }

  @Test
  void burnLimitedMaxStep_lightUpperStage_tightensBelowCap() {
    // A lighter I7 load on the same engine depletes faster (~21 s), so the max step must drop
    // below the cap and stay under the mass-depletion time (the invariant the crash violates).
    double lightMass = 6_000.0;
    BurnSpec light = new BurnSpec(981_000, 348, lightMass);
    double maxStep = OrekitService.burnLimitedMaxStep(light);
    double burnToZero = burnToZeroSeconds(981_000, 348, lightMass);

    assertTrue(
        maxStep < OrekitService.SAFE_MAX_STEP, "a fast-depleting burn must tighten the step");
    assertTrue(
        maxStep < burnToZero, "max step must stay below the mass-depletion time (invariant)");
    assertEquals(burnToZero / 1.5, maxStep, 1e-6, "tightened step keeps a 1/1.5 mass margin");
  }

  @Test
  void burnLimitedMaxStep_multipleBurns_takesTightest() {
    BurnSpec heavy = new BurnSpec(981_000, 348, 16_238.0); // stays at the cap
    BurnSpec light = new BurnSpec(981_000, 348, 6_000.0); // tightens below the cap

    assertEquals(
        OrekitService.burnLimitedMaxStep(light),
        OrekitService.burnLimitedMaxStep(heavy, light),
        1e-9,
        "the tightest (most violent) burn must set the max step");
  }

  @Test
  void burnLimitedMaxStep_slowEngine_keepsTheCap() {
    BurnSpec apogeeMotor = new BurnSpec(400, 320, 2_000.0);

    assertEquals(OrekitService.SAFE_MAX_STEP, OrekitService.burnLimitedMaxStep(apogeeMotor), 0.0);
  }

  @Test
  void burnAwareMaxStep_slowEngine_stepsLikeACoastAndNoLonger() {
    BurnSpec apogeeMotor = new BurnSpec(400, 320, 2_000.0);
    BurnSpec sameMotorFiveTimesHeavier = new BurnSpec(400, 320, 10_000.0);

    assertEquals(OrekitService.COAST_MAX_STEP, OrekitService.burnAwareMaxStep(apogeeMotor), 0.0);
    assertEquals(
        OrekitService.COAST_MAX_STEP,
        OrekitService.burnAwareMaxStep(sameMotorFiveTimesHeavier),
        0.0);
  }

  @Test
  void burnAwareMaxStep_betweenBothSteps_consumesAFortiethOfTheMass() {
    BurnSpec lighter = new BurnSpec(400, 320, 1_000.0);

    double maxStep = OrekitService.burnAwareMaxStep(lighter);

    assertEquals(burnToZeroSeconds(400, 320, 1_000.0) / 40.0, maxStep, 1e-9);
    assertTrue(maxStep > OrekitService.SAFE_MAX_STEP && maxStep < OrekitService.COAST_MAX_STEP);
  }

  /** Ariane 64's, empty under 22 t of payload, is the closest: twice the share would release it. */
  @Test
  void burnAwareMaxStep_upperStages_stepAsBefore() {
    BurnSpec ariane = new BurnSpec(180_000, 457, 28_000.0);
    BurnSpec falcon = new BurnSpec(981_000, 348, 16_238.0);
    BurnSpec almostEmptyFalcon = new BurnSpec(981_000, 348, 6_000.0);

    for (BurnSpec upperStage : List.of(ariane, falcon, almostEmptyFalcon)) {
      assertEquals(
          OrekitService.burnLimitedMaxStep(upperStage),
          OrekitService.burnAwareMaxStep(upperStage),
          0.0,
          upperStage.toString());
    }
  }
}
