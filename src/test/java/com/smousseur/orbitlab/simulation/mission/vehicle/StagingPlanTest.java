package com.smousseur.orbitlab.simulation.mission.vehicle;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.CoreThrottle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrustCurve;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.orekit.utils.Constants;

/**
 * The staging plan is where the parallel block is decided. The figures below are deliberately
 * synthetic and round: the boosters and the core share one Isp, so the flow ratio is the thrust
 * ratio and every expected value is exact.
 */
class StagingPlanTest {

  private static final AscentProfile FULL_THRUST = new AscentProfile(7.0, 3.0, 2.0);

  private static final AscentProfile HALF_CORE =
      new AscentProfile(7.0, 3.0, 2.0, new CoreThrottle(0.5, 7.0));

  @Test
  void noBoosterStage_noBlock() {
    StagingPlan plan = plan(List.of(core(200_000), upper()), new double[] {200_000, 50_000});

    assertFalse(plan.hasParallelBlock());
  }

  @Test
  void boosterStage_blockSitsAtTheBottomWithTheCoreAboveIt() {
    StagingPlan plan = splitStack(200_000, FULL_THRUST);

    assertTrue(plan.hasParallelBlock());
    assertEquals(0, plan.parallelBlock().bottomIndex());
  }

  @Test
  void proRataLoads_coreEmptiesWithTheBoosters_jettisonIsGrouped() {
    // The core flows a quarter of the block, so 400 t of boosters drain exactly 100 t of core.
    StagingPlan plan = splitStack(100_000, FULL_THRUST);

    assertTrue(plan.parallelBlock().groupedJettison());
    assertEquals(0.0, plan.parallelBlock().coreLeftAtBoosterBurnout(), 0.0);
  }

  @Test
  void coreOutlastsTheBoosters_jettisonIsSplitInTwo() {
    StagingPlan plan = splitStack(200_000, FULL_THRUST);

    assertFalse(plan.parallelBlock().groupedJettison());
    assertEquals(100_000, plan.parallelBlock().coreLeftAtBoosterBurnout(), 1e-6);
  }

  @Test
  void throttledCore_burnsLessDuringTheSharedPhaseAndKeepsMore() {
    StagingPlan plan = splitStack(200_000, HALF_CORE);

    // Its ramp of 4 s counting for half, the core gives up half its flow all along but for 9 s.
    double coreFlow = 500_000 / (300 * Constants.G0_STANDARD_GRAVITY);
    assertEquals(150_000 - 4.5 * coreFlow, plan.parallelBlock().coreLeftAtBoosterBurnout(), 0.05);
  }

  @Test
  void coreEmptiesBeforeTheBoosters_rejected() {
    // A thrust loss in the middle of the shared phase: no ConstantThrustManeuver expresses it.
    assertThrows(OrbitlabException.class, () -> splitStack(50_000, FULL_THRUST));
  }

  @Test
  void throttleWithoutBoosters_rejected() {
    assertThrows(
        OrbitlabException.class,
        () -> plan(List.of(core(200_000), upper()), new double[] {200_000, 50_000}, HALF_CORE));
  }

  @Test
  void boosterNotUnderACore_rejected() {
    assertThrows(
        OrbitlabException.class,
        () -> plan(List.of(boosters(), upper()), new double[] {400_000, 50_000}));
  }

  /** Nothing throttles a solid, and nothing says how the program and the curve would combine. */
  @Test
  void aThrottleProgramOverSolidBoosters_rejected() {
    AscentProfile throttled =
        new AscentProfile(
            7.0,
            3.0,
            2.0,
            CoreThrottle.FULL_THRUST,
            55_000.0,
            new ThrottleProgram(0.7, 30.0, 75.0, 6.0));

    assertThrows(
        OrbitlabException.class,
        () ->
            plan(
                List.of(solidBoosters(), core(200_000), upper()),
                new double[] {400_000, 200_000, 50_000},
                throttled));
  }

  @Test
  void aCoreHeldBackBesideSolidBoosters_rejected() {
    assertThrows(
        OrbitlabException.class,
        () ->
            plan(
                List.of(solidBoosters(), core(200_000), upper()),
                new double[] {400_000, 200_000, 50_000},
                HALF_CORE));
  }

  /**
   * One engine stands for the block. Its specific impulse would move with the part the core takes
   * in the thrust, were it not the one of the boosters.
   */
  @Test
  void aCoreHeldBackAtAnotherSpecificImpulse_rejected() {
    StageModel otherCore = withPropulsion(core(200_000), new PropulsionSystem(310, 500_000));
    List<StageModel> stages = List.of(boosters(), otherCore, upper());
    double[] loads = {400_000, 200_000, 50_000};
    AscentProfile reducedBoosters =
        new AscentProfile(
            7.0,
            3.0,
            2.0,
            CoreThrottle.FULL_THRUST,
            55_000.0,
            new ThrottleProgram(0.7, 30.0, 75.0, Double.POSITIVE_INFINITY));

    assertThrows(OrbitlabException.class, () -> plan(stages, loads, HALF_CORE));
    assertThrows(OrbitlabException.class, () -> plan(stages, loads, reducedBoosters));
    assertTrue(plan(stages, loads, FULL_THRUST).hasParallelBlock());
  }

  /** The dates of the ascent only follow the curve of the boosters. */
  @Test
  void aThrustCurveAnywhereButOnTheBoosters_rejected() {
    StageModel solidUpper = withPropulsion(upper(), solid(50_000));

    assertThrows(
        OrbitlabException.class,
        () -> plan(List.of(core(200_000), solidUpper), new double[] {200_000, 50_000}));
  }

  @Test
  void twoEntriesSharingARole_rejected() {
    assertThrows(
        OrbitlabException.class,
        () ->
            plan(
                List.of(core(200_000), core(100_000), upper()),
                new double[] {200_000, 100_000, 50_000}));
  }

  @Test
  void rolesAreResolvedByIndex_payloadIncluded() {
    StagingPlan plan = splitStack(200_000, FULL_THRUST);

    assertEquals(StageRole.BOOSTER, plan.roleAt(0));
    assertEquals(StageRole.CORE, plan.roleAt(1));
    assertEquals(StageRole.UPPER, plan.roleAt(2));
    assertEquals(StageRole.KICK, plan.roleAt(3), "the payload closes the stack");
  }

  @Test
  void indexOfRole_findsTheUpperStageWhateverTheStackShape() {
    assertEquals(2, splitStack(200_000, FULL_THRUST).indexOf(StageRole.UPPER));
    assertEquals(
        1,
        plan(List.of(core(200_000), upper()), new double[] {200_000, 50_000})
            .indexOf(StageRole.UPPER));
  }

  @Test
  void indexOfAbsentRole_rejected() {
    StagingPlan plan = plan(List.of(core(200_000), upper()), new double[] {200_000, 50_000});

    assertThrows(OrbitlabException.class, () -> plan.indexOf(StageRole.BOOSTER));
  }

  @Test
  void unknownPlan_declaresNoRoleAndNoBlock() {
    StagingPlan plan = StagingPlan.unknown(3);

    assertFalse(plan.hasParallelBlock());
    assertFalse(plan.declaresRoles());
    assertNull(plan.roleAt(0));
  }

  private static StagingPlan splitStack(double coreLoad, AscentProfile profile) {
    return plan(
        List.of(boosters(), core(coreLoad), upper()),
        new double[] {400_000, coreLoad, 50_000},
        profile);
  }

  private static StagingPlan plan(List<StageModel> stages, double[] loads) {
    return plan(stages, loads, FULL_THRUST);
  }

  private static StagingPlan plan(List<StageModel> stages, double[] loads, AscentProfile profile) {
    double liftOffMass = 0.0;
    for (int i = 0; i < stages.size(); i++) {
      liftOffMass += stages.get(i).toVehicle(loads[i]).getMass();
    }
    return StagingPlan.forLauncher(stages, loads, profile, liftOffMass);
  }

  private static StageModel boosters() {
    return new StageModel(
        "Boosters",
        10_000,
        200_000,
        new PropulsionSystem(300, 1_000_000),
        capabilities(PropellantType.SOLID, ShutdownMode.BURN_TO_DEPLETION, StageRole.BOOSTER),
        null,
        2);
  }

  private static StageModel solidBoosters() {
    return withPropulsion(boosters(), solid(200_000));
  }

  private static PropulsionSystem solid(double propellant) {
    return PropulsionSystem.solid(
        300, propellant, 0.0, new ThrustCurve(new double[][] {{0, 2}, {600, 0}}));
  }

  private static StageModel withPropulsion(StageModel stage, PropulsionSystem propulsion) {
    return new StageModel(
        stage.name(),
        stage.unitDryMass(),
        stage.unitPropellantCapacity(),
        propulsion,
        stage.capabilities(),
        stage.unitAerodynamics(),
        stage.multiplicity());
  }

  private static StageModel core(double capacity) {
    return new StageModel(
        "Core",
        20_000,
        capacity,
        new PropulsionSystem(300, 500_000),
        capabilities(PropellantType.CRYOGENIC, ShutdownMode.COMMANDED, StageRole.CORE));
  }

  private static StageModel upper() {
    return new StageModel(
        "Upper",
        4_000,
        50_000,
        new PropulsionSystem(450, 100_000),
        new StageCapabilities(
            IgnitionMode.AIRSTART,
            2,
            ShutdownMode.COMMANDED,
            PropellantType.CRYOGENIC,
            7_200.0,
            StageRole.UPPER));
  }

  private static StageCapabilities capabilities(
      PropellantType propellant, ShutdownMode shutdown, StageRole role) {
    return new StageCapabilities(IgnitionMode.GROUND, 0, shutdown, propellant, 0.0, role);
  }
}
