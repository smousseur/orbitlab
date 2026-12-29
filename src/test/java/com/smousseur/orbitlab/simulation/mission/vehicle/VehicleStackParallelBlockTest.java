package com.smousseur.orbitlab.simulation.mission.vehicle;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.AerodynamicProperties;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.CoreThrottle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrustCurve;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.*;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The parallel block as {@link VehicleStack} resolves it. Figures are synthetic and round: boosters
 * and core share one Isp, the core flows a fifth of the block, and every expected mass is exact.
 *
 * <pre>
 *   boosters ×2   dry 2 × 10 000, capacity 2 × 200 000, thrust 2 × 1 000 000, Isp 300
 *   core          dry 20 000,     thrust 500 000,       Isp 300
 *   upper         dry 4 000,      capacity 50 000
 *   payload       dry 1 000
 * </pre>
 */
class VehicleStackParallelBlockTest {

  private static final double G0 = 9.80665;

  /** How long the 200 t of a booster last at its mean 1 000 kN. */
  private static final double BURN_SECONDS = 200_000 * 300 * G0 / 1_000_000;

  private static final Spacecraft PAYLOAD =
      new Spacecraft(1_000, 0, new PropulsionSystem(300, 3_000));

  /** Core loaded at 200 t: it outlasts the boosters by 100 t, so the block splits in two. */
  private static final VehicleStack SPLIT = stack(200_000);

  /** Core loaded at 100 t: it runs dry with the boosters, so one jettison drops both. */
  private static final VehicleStack GROUPED = stack(100_000);

  /** Boosters reduced to 0.7 from 30 to 75 s, beside a core that comes down to half at 20 s. */
  private static final VehicleStack HELD_BACK =
      stack(
          200_000,
          new AscentProfile(
              7.0,
              3.0,
              2.0,
              new CoreThrottle(0.5, 20.0),
              55_000.0,
              new ThrottleProgram(0.7, 30.0, 75.0, Double.POSITIVE_INFINITY)));

  @Test
  void liftOff_theBlockIsActive_notItsBottomEntryAlone() {
    ActiveStageInfo block = SPLIT.resolveActiveStage(695_000);

    assertEquals(0, block.stageIndex());
    assertEquals(2_500_000, block.propulsion().thrust(), 1e-6);
    assertEquals(300, block.propulsion().isp(), 1e-9);
  }

  @Test
  void split_theBlockDeclaresOnlyTheBoostersAsItsOwnDryMass() {
    ActiveStageInfo block = SPLIT.resolveActiveStage(695_000);

    assertEquals(20_000, block.dryMass(), 1e-6);
    assertEquals(175_000, block.massAfterJettison(), 1e-6);
  }

  @Test
  void split_theFloorIsTheMassAtBoosterBurnout_notAtCoreBurnout() {
    ActiveStageInfo block = SPLIT.resolveActiveStage(695_000);

    assertEquals(195_000, block.depletionFloor(), 1e-6);
    assertEquals(500_000, block.remainingFuel(695_000), 1e-6);
  }

  @Test
  void split_theBlockStaysActiveBelowTheReferenceMassOfTheStackAboveIt() {
    // The old threshold, mass of core + upper + payload at their reference loads. The block burns
    // straight through it: resolving on it would hand over to the core with the boosters still
    // firing.
    ActiveStageInfo block = SPLIT.resolveActiveStage(250_000);

    assertEquals(0, block.stageIndex());
    assertEquals(2_500_000, block.propulsion().thrust(), 1e-6);
  }

  @Test
  void split_atTheJettisonMassTheCoreTakesOver() {
    ActiveStageInfo core = SPLIT.resolveActiveStage(175_000);

    assertEquals(1, core.stageIndex());
    assertEquals(500_000, core.propulsion().thrust(), 1e-6, "the core recovers its full thrust");
    assertEquals(100_000, core.remainingFuel(175_000), 1e-6);
  }

  @Test
  void grouped_theBlockDeclaresBothDryMassesAndDropsBoth() {
    ActiveStageInfo block = GROUPED.resolveActiveStage(595_000);

    assertEquals(40_000, block.dryMass(), 1e-6);
    assertEquals(55_000, block.massAfterJettison(), 1e-6);
    assertEquals(95_000, block.depletionFloor(), 1e-6);
  }

  @Test
  void grouped_atTheJettisonMassTheUpperStageTakesOver() {
    assertEquals(2, GROUPED.resolveActiveStage(55_000).stageIndex());
  }

  @Test
  void theBlockAggregatesTheFrontalSections() {
    ActiveStageInfo block = SPLIT.resolveActiveStage(695_000);

    assertEquals(34.0, block.aerodynamics().crossSection(), 1e-9, "2 × 12 + 10");
    assertEquals(0.4, block.aerodynamics().dragCoefficient(), 1e-9);
  }

  @Test
  void remainingDryMassSpansTheWholeBlock() {
    assertEquals(45_000, SPLIT.resolveActiveStage(695_000).remainingDryMass(), 1e-6);
    assertEquals(25_000, SPLIT.resolveActiveStage(175_000).remainingDryMass(), 1e-6);
  }

  @Test
  void propellantIsSplitBetweenTheTwoTanksAtTheirFlowRatio() {
    // 250 t burnt out of the block: the core flows a fifth of it, so 50 t of core and 200 t of
    // boosters.
    List<StagePropellant> perStage = SPLIT.resolveStagePropellant(445_000);

    assertEquals(200_000, perStage.get(0).residual(), 1e-6);
    assertEquals(150_000, perStage.get(1).residual(), 1e-6);
    assertEquals(50_000, perStage.get(2).residual(), 1e-6, "the upper stage is untouched");
  }

  @Test
  void afterTheBoosterJettisonTheCoreAccountsForItselfAgain() {
    List<StagePropellant> perStage = SPLIT.resolveStagePropellant(175_000);

    assertEquals(0, perStage.get(0).residual(), 1e-6);
    assertEquals(100_000, perStage.get(1).residual(), 1e-6);
  }

  @Test
  void theActiveStageCarriesItsRole() {
    assertEquals(StageRole.BOOSTER, SPLIT.resolveActiveStage(695_000).role());
    assertEquals(StageRole.CORE, SPLIT.resolveActiveStage(175_000).role());
    assertEquals(StageRole.UPPER, SPLIT.resolveActiveStage(55_000).role());
    assertEquals(StageRole.KICK, SPLIT.resolveActiveStage(1_000).role());
  }

  /** The program belongs to the climb: the upper stage and the payload burn at full thrust. */
  @Test
  void theBoostersAndTheCoreFollowTheThrottleProgramOfTheProfile() {
    ThrottleProgram program = new ThrottleProgram(0.7, 30.0, 75.0, 6.0);
    VehicleStack throttled =
        stack(
            200_000, new AscentProfile(7.0, 3.0, 2.0, CoreThrottle.FULL_THRUST, 55_000.0, program));

    ActiveStageInfo block = throttled.resolveActiveStage(695_000);
    assertEquals(program.besideCore(CoreThrottle.FULL_THRUST, 0.2), block.throttle());
    assertEquals(program, throttled.resolveActiveStage(block.massAfterJettison()).throttle());
    assertEquals(ThrottleProgram.FULL_THRUST, throttled.resolveActiveStage(55_000).throttle());
    assertEquals(ThrottleProgram.FULL_THRUST, throttled.resolveActiveStage(1_000).throttle());
  }

  /** The engine of the block is the one of the pad; what each holds back comes off it in flight. */
  @Test
  void theBlockHoldsBackWhatItsBoostersAndItsCoreDo() {
    ActiveStageInfo block = HELD_BACK.resolveActiveStage(695_000);

    assertEquals(2_500_000, block.propulsion().thrust(), 1e-6);
    assertEquals(1.0, block.thrustFraction(5.0, 695_000), 0.0);
    assertEquals(0.8 * 0.7 + 0.2 * 0.5, block.thrustFraction(50.0, 695_000), 1e-12);
    assertEquals(0.8 + 0.2 * 0.5, block.thrustFraction(100.0, 695_000), 1e-12);
  }

  /**
   * 100 s in, the ramps counting for half: 41 s at 0.7 for the boosters, 78 at 0.5 for the core.
   */
  @Test
  void theTwoTanksDrainAtTheLevelEachEngineIsHeldAt() {
    double boosters = 2_000_000 / (300 * G0) * (100.0 - 0.3 * 41.0);
    double core = 500_000 / (300 * G0) * (100.0 - 0.5 * 78.0);

    List<StagePropellant> perStage = HELD_BACK.resolveStagePropellant(695_000 - boosters - core);

    assertEquals(400_000 - boosters, perStage.get(0).residual(), 0.1);
    assertEquals(200_000 - core, perStage.get(1).residual(), 0.1);
  }

  /** What the plan leaves in the core is what makes the block end with its boosters dry. */
  @Test
  void theBlockEndsWhenItsBoostersAreDry() {
    ActiveStageInfo block = HELD_BACK.resolveActiveStage(695_000);
    double boosterFlow = 2_000_000 / (300 * G0);

    assertEquals(
        400_000 / boosterFlow + 0.3 * 41.0,
        block.burnDuration(0.0, 695_000, block.remainingFuel(695_000)),
        1e-3);
    assertEquals(
        0.0, HELD_BACK.resolveStagePropellant(block.depletionFloor()).get(0).residual(), 0.1);
  }

  /**
   * The boosters push from twice their mean thrust down to nothing in 588 s, the time their 400 t
   * last at that mean; the core holds its own beside them.
   */
  @Test
  void solidBoostersBendTheThrustOfTheBlockAndTheCoreDoesNot() {
    VehicleStack stack = solidStack(200_000, 300);
    ActiveStageInfo block = stack.resolveActiveStage(stack.getMass());
    ActiveStageInfo core = stack.resolveActiveStage(block.massAfterJettison());

    assertEquals(2_500_000, block.propulsion().thrust(), 1e-3);
    assertEquals(0.2 + 0.8 * 2.0, block.thrustFraction(0.0, 695_000), 1e-12);
    assertEquals(0.2 + 0.8 * 1.0, block.thrustFraction(BURN_SECONDS / 2, 400_000), 1e-12);
    assertEquals(0.2 + 0.8 * 2.0, block.flowFraction(0.0, 695_000), 1e-12);
    assertEquals(1.0, core.thrustFraction(0.0, 175_000), 0.0);
  }

  /**
   * At another specific impulse the solids weigh more in the flow of the block than in its push.
   */
  @Test
  void theBlockPushesAtTheSpecificImpulseOfTheMoment() {
    VehicleStack stack = solidStack(200_000, 450);
    ActiveStageInfo block = stack.resolveActiveStage(stack.getMass());

    double solidFlow = 2_000_000 / 300.0;
    double coreFlow = 500_000 / 450.0;
    double atIgnition = (2 * 2_000_000 + 500_000) / (2 * solidFlow + coreFlow);
    assertEquals(atIgnition * G0, block.exhaustVelocity(0.0), 1e-6);
    assertEquals(450 * G0, block.exhaustVelocity(BURN_SECONDS), 1e-6);
  }

  @Test
  void theBlockLastsAsLongAsItsSolids() {
    VehicleStack stack = solidStack(200_000, 300);
    ActiveStageInfo block = stack.resolveActiveStage(stack.getMass());

    double fuel = block.remainingFuel(stack.getMass());
    assertEquals(BURN_SECONDS, block.burnDuration(0.0, stack.getMass(), fuel), 1e-6);
    assertEquals(100_000, block.massAfterJettison() - 75_000, 1e-6, "left in the core");
  }

  /** Halfway through, the solids have burnt 300 t of their 400 and the core 50 t of its 200. */
  @Test
  void theTwoTanksDrainAlongTheCurve() {
    List<StagePropellant> perStage =
        solidStack(200_000, 300).resolveStagePropellant(695_000 - 350_000);

    assertEquals(100_000, perStage.get(0).residual(), 1e-3);
    assertEquals(150_000, perStage.get(1).residual(), 1e-3);
  }

  @Test
  void theNozzlesOfTheBlockAddUp() {
    VehicleStack stack = solidStack(200_000, 300);

    assertEquals(
        2 * 4.5 + 3.0,
        stack.resolveActiveStage(stack.getMass()).propulsion().nozzleExitArea(),
        1e-12);
  }

  @Test
  void aStackAssembledByHandCarriesNoRole() {
    VehicleStack plain =
        new VehicleStack(List.of(new LaunchVehicle(1_000, 10_000, new PropulsionSystem(300, 1e6))));

    assertNull(plain.resolveActiveStage(11_000).role());
  }

  private static VehicleStack stack(double coreLoad) {
    return stack(coreLoad, new AscentProfile(7.0, 3.0, 2.0));
  }

  private static VehicleStack solidStack(double coreLoad, double coreIsp) {
    ThrustCurve line = new ThrustCurve(new double[][] {{0, 2}, {BURN_SECONDS, 0}});
    PropulsionSystem solid = PropulsionSystem.solid(300, 200_000, 4.5, line);
    PropulsionSystem engine = new PropulsionSystem(coreIsp, 500_000, 3.0);
    return stack(
        List.of(boosters(solid), core(coreLoad, engine), upper()),
        coreLoad,
        new AscentProfile(7.0, 3.0, 2.0));
  }

  private static VehicleStack stack(double coreLoad, AscentProfile profile) {
    return stack(
        List.of(
            boosters(new PropulsionSystem(300, 1_000_000)),
            core(coreLoad, new PropulsionSystem(300, 500_000)),
            upper()),
        coreLoad,
        profile);
  }

  private static VehicleStack stack(
      List<StageModel> stages, double coreLoad, AscentProfile profile) {
    double[] loads = {400_000, coreLoad, 50_000};
    List<Vehicle> vehicles =
        List.of(
            stages.get(0).toVehicle(loads[0]),
            stages.get(1).toVehicle(loads[1]),
            stages.get(2).toVehicle(loads[2]),
            PAYLOAD);
    double liftOffMass = vehicles.stream().mapToDouble(Vehicle::getMass).sum();
    return new VehicleStack(vehicles, StagingPlan.forLauncher(stages, loads, profile, liftOffMass));
  }

  private static StageModel boosters(PropulsionSystem propulsion) {
    return new StageModel(
        "Boosters",
        10_000,
        200_000,
        propulsion,
        capabilities(PropellantType.SOLID, ShutdownMode.BURN_TO_DEPLETION, StageRole.BOOSTER),
        new AerodynamicProperties(12.0, 0.4),
        2);
  }

  private static StageModel core(double capacity, PropulsionSystem propulsion) {
    return new StageModel(
        "Core",
        20_000,
        capacity,
        propulsion,
        capabilities(PropellantType.CRYOGENIC, ShutdownMode.COMMANDED, StageRole.CORE),
        new AerodynamicProperties(10.0, 0.4));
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
