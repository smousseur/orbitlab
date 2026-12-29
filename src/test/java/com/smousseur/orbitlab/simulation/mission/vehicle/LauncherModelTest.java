package com.smousseur.orbitlab.simulation.mission.vehicle;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.CoreThrottle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.Fairing;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrustCurve;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class LauncherModelTest {

  private static final StageModel STAGE_1 =
      new StageModel(
          "S1",
          10_000,
          100_000,
          new PropulsionSystem(300, 1_000_000),
          new StageCapabilities(
              IgnitionMode.GROUND,
              0,
              ShutdownMode.COMMANDED,
              PropellantType.CRYOGENIC,
              0.0,
              StageRole.CORE));

  private static final StageModel STAGE_2 =
      new StageModel(
          "S2",
          2_000,
          20_000,
          new PropulsionSystem(340, 100_000),
          new StageCapabilities(
              IgnitionMode.AIRSTART,
              1,
              ShutdownMode.COMMANDED,
              PropellantType.STORABLE,
              Double.POSITIVE_INFINITY,
              StageRole.UPPER));

  private static final StageModel BOOSTERS =
      new StageModel(
          "Boosters",
          5_000,
          100_000,
          new PropulsionSystem(300, 1_000_000),
          new StageCapabilities(
              IgnitionMode.GROUND,
              0,
              ShutdownMode.BURN_TO_DEPLETION,
              PropellantType.SOLID,
              0.0,
              StageRole.BOOSTER),
          null,
          2);

  private static final LauncherModel MODEL =
      new LauncherModel(
          "TEST_LAUNCHER", "Test launcher", List.of(STAGE_1, STAGE_2), new AscentProfile(7, 3, 2));

  private static final Spacecraft PAYLOAD = Spacecraft.LEGACY;

  @Test
  void instantiate_stackCarriesTheStagingPlan() {
    VehicleStack stack = MODEL.instantiate(new double[] {50_000, 10_000}, PAYLOAD);

    assertEquals(0, stack.stagingPlan().indexOf(StageRole.CORE));
    assertEquals(1, stack.stagingPlan().indexOf(StageRole.UPPER));
    assertFalse(stack.stagingPlan().hasParallelBlock());
  }

  @Test
  void instantiate_withBoosters_stackCarriesAParallelBlock() {
    LauncherModel strapOn =
        new LauncherModel(
            "STRAP_ON",
            "Strap-on",
            List.of(BOOSTERS, STAGE_1, STAGE_2),
            new AscentProfile(7, 3, 2));

    VehicleStack stack = strapOn.instantiate(new double[] {200_000, 100_000, 10_000}, PAYLOAD);

    assertTrue(stack.stagingPlan().hasParallelBlock());
    assertEquals(0, stack.stagingPlan().parallelBlock().bottomIndex());
    assertEquals(2, stack.stagingPlan().indexOf(StageRole.UPPER));
  }

  /**
   * A fixture stating no height gets the Falcon Heavy's, because that is the mesh the renderer
   * falls back to when a launcher has no row of its own — 100 m, what every vehicle used to be
   * drawn at, would be a number known to be nobody's.
   */
  @Test
  void aLauncherStatingNoHeightTakesTheOneItsFallbackMeshIsDrawnAt() {
    assertEquals(70.0, MODEL.heightMeters(), 1e-9);
    assertEquals(LauncherModel.DEFAULT_HEIGHT_METERS, MODEL.heightMeters(), 1e-9);
  }

  /** Solids leave the pad at the start of their curve, and every nozzle pushes against the air. */
  @Test
  void liftOffThrust_isTheOneOfTheGround() {
    StageModel boosters =
        new StageModel(
            BOOSTERS.name(),
            BOOSTERS.unitDryMass(),
            BOOSTERS.unitPropellantCapacity(),
            PropulsionSystem.solid(
                300, 100_000, 4.0, new ThrustCurve(new double[][] {{0, 2}, {100, 0}})),
            BOOSTERS.capabilities(),
            null,
            2);
    LauncherModel strapOn =
        new LauncherModel(
            "STRAP_ON",
            "Strap-on",
            List.of(boosters, STAGE_1, STAGE_2),
            new AscentProfile(7, 3, 2));

    double mean = 100_000 * 300 * 9.80665 / 100;
    assertEquals(2 * (2 * mean - 4.0 * 101_325) + 1_000_000, strapOn.liftOffThrust(), 1e-3);
  }

  @Test
  void nonPositiveHeight_rejectedAtConstruction() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new LauncherModel(
                "BAD", "Bad", List.of(STAGE_1, STAGE_2), new AscentProfile(7, 3, 2), 0.0, null));
  }

  @Test
  void aLauncherStatingNoFairingCarriesNone() {
    assertFalse(MODEL.hasFairing());
  }

  /** The fairing weighs on the vehicle until the stage it leaves with is dropped, and no longer. */
  @Test
  void theFairingWeighsOnTheStageItLeavesWith() {
    double[] loads = {200_000, 100_000, 10_000};
    VehicleStack bare = strapOn(STAGE_1, null).instantiate(loads, PAYLOAD);
    VehicleStack withTheBoosters =
        strapOn(STAGE_1, new Fairing(1_500, StageRole.BOOSTER)).instantiate(loads, PAYLOAD);
    VehicleStack withTheCore =
        strapOn(STAGE_1, new Fairing(1_500, StageRole.CORE)).instantiate(loads, PAYLOAD);

    assertEquals(bare.getMass() + 1_500, withTheBoosters.getMass(), 1e-6);
    assertEquals(massAfterTheBoosters(bare), massAfterTheBoosters(withTheBoosters), 1e-6);

    assertEquals(bare.getMass() + 1_500, withTheCore.getMass(), 1e-6);
    assertEquals(massAfterTheBoosters(bare) + 1_500, massAfterTheBoosters(withTheCore), 1e-6);
    assertEquals(massAfterTheCore(bare), massAfterTheCore(withTheCore), 1e-6);
  }

  @Test
  void theFairingLeavesTheFiguresOfTheStageReadable() {
    LauncherModel launcher = strapOn(STAGE_1, new Fairing(1_500, StageRole.CORE));

    assertTrue(launcher.hasFairing());
    assertEquals(10_000, launcher.stages().get(1).dryMass(), 1e-6);
  }

  @Test
  void aFairingLeavingWithNoStageOfTheLauncher_rejectedAtConstruction() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new LauncherModel(
                "BAD",
                "Bad",
                List.of(STAGE_1, STAGE_2),
                new AscentProfile(7, 3, 2),
                70.0,
                new Fairing(1_500, StageRole.BOOSTER)));
  }

  @Test
  void aFairingWithoutAMassOrAStage_rejected() {
    assertThrows(IllegalArgumentException.class, () -> new Fairing(0, StageRole.CORE));
    assertThrows(IllegalArgumentException.class, () -> new Fairing(Double.NaN, StageRole.CORE));
    assertThrows(NullPointerException.class, () -> new Fairing(1_500, null));
  }

  /**
   * The core burns what it holds less what it keeps, and what it keeps stays aboard until the core
   * is dropped: the vehicle is that much heavier at its burnout.
   */
  @Test
  void theCoreIsDroppedWithThePropellantItDidNotBurn() {
    double[] loads = {200_000, 100_000, 10_000};
    StageModel keeping =
        new StageModel(
            STAGE_1.name(),
            STAGE_1.unitDryMass(),
            STAGE_1.unitPropellantCapacity(),
            4_000,
            STAGE_1.unitPropulsion(),
            STAGE_1.capabilities(),
            null,
            1);
    VehicleStack all = strapOn(STAGE_1, null).instantiate(loads, PAYLOAD);
    VehicleStack kept = strapOn(keeping, null).instantiate(loads, PAYLOAD);

    assertEquals(all.getMass(), kept.getMass(), 1e-6);
    assertEquals(massAfterTheBoosters(all), massAfterTheBoosters(kept), 1e-6);
    assertEquals(massAfterTheCore(all), massAfterTheCore(kept), 1e-6);

    double coreAlone = massAfterTheBoosters(kept);
    double burnable = kept.resolveActiveStage(coreAlone).remainingFuel(coreAlone);
    assertEquals(
        all.resolveActiveStage(coreAlone).remainingFuel(coreAlone) - 4_000, burnable, 1e-6);
  }

  /** Boosters that keep propellant cut off earlier: the core has burnt less when they leave. */
  @Test
  void theCoreBurnsLessBesideBoostersThatKeepPropellant() {
    double[] loads = {200_000, 100_000, 10_000};
    StageModel keeping =
        new StageModel(
            BOOSTERS.name(),
            BOOSTERS.unitDryMass(),
            BOOSTERS.unitPropellantCapacity(),
            1_000,
            BOOSTERS.unitPropulsion(),
            BOOSTERS.capabilities(),
            null,
            2);

    double all = coreLeft(strapOn(STAGE_1, null).instantiate(loads, PAYLOAD));
    double kept = coreLeft(strapOn(keeping, STAGE_1, null).instantiate(loads, PAYLOAD));

    // At half thrust the core burns a quarter of what the two boosters do together.
    assertEquals(all + 2_000 / 4.0, kept, 1e-3);
  }

  /**
   * Held under 1 g from the first minute, the block burns less than its schedule by the time the
   * core comes down, and how much less depends on all it lifts: the payload counts in the plan.
   */
  @Test
  void theBoostersRunDryWithTheBlockWhateverThePayloadWeighs() {
    LauncherModel limited =
        new LauncherModel(
            "LIMITED",
            "Limited",
            List.of(BOOSTERS, STAGE_1, STAGE_2),
            new AscentProfile(
                7,
                3,
                2,
                new CoreThrottle(0.5, 100.0),
                AscentProfile.NO_PRESSURE_LIMIT,
                new ThrottleProgram(1.0, 0.0, 0.0, 1.0)));
    Spacecraft heavy = new Spacecraft(50_000, 0, new PropulsionSystem(300, 400));

    VehicleStack stack = limited.instantiate(new double[] {200_000, 100_000, 10_000}, heavy);

    double blockEnd = stack.resolveActiveStage(stack.getMass()).depletionFloor();
    assertEquals(0.0, stack.resolveStagePropellant(blockEnd).get(0).residual(), 1.0);
  }

  private static double coreLeft(VehicleStack stack) {
    return stack.stagingPlan().parallelBlock().coreLeftAtBoosterBurnout();
  }

  private static LauncherModel strapOn(StageModel core, Fairing fairing) {
    return strapOn(BOOSTERS, core, fairing);
  }

  private static LauncherModel strapOn(StageModel boosters, StageModel core, Fairing fairing) {
    return new LauncherModel(
        "STRAP_ON",
        "Strap-on",
        List.of(boosters, core, STAGE_2),
        new AscentProfile(7, 3, 2, new CoreThrottle(0.5, 7.0)),
        70.0,
        fairing);
  }

  private static double massAfterTheBoosters(VehicleStack stack) {
    return stack.resolveActiveStage(stack.getMass()).massAfterJettison();
  }

  private static double massAfterTheCore(VehicleStack stack) {
    return stack.resolveActiveStage(massAfterTheBoosters(stack)).massAfterJettison();
  }

  @Test
  void throttleWithoutBoosters_rejectedAtConstruction() {
    assertThrows(
        OrbitlabException.class,
        () ->
            new LauncherModel(
                "BAD",
                "Bad",
                List.of(STAGE_1, STAGE_2),
                new AscentProfile(7, 3, 2, new CoreThrottle(0.8, 7.0))));
  }

  @Test
  void twoStagesSharingARole_rejectedAtConstruction() {
    assertThrows(
        OrbitlabException.class,
        () ->
            new LauncherModel(
                "BAD", "Bad", List.of(STAGE_1, STAGE_1, STAGE_2), new AscentProfile(7, 3, 2)));
  }

  @Test
  void coreDryingBeforeTheBoosters_rejectedAtInstantiation() {
    LauncherModel strapOn =
        new LauncherModel(
            "STRAP_ON",
            "Strap-on",
            List.of(BOOSTERS, STAGE_1, STAGE_2),
            new AscentProfile(7, 3, 2));

    assertThrows(
        OrbitlabException.class,
        () -> strapOn.instantiate(new double[] {200_000, 10_000, 10_000}, PAYLOAD));
  }

  @Test
  void instantiate_wrongLoadCount_rejected() {
    assertThrows(
        IllegalArgumentException.class, () -> MODEL.instantiate(new double[] {50_000}, PAYLOAD));
  }

  @Test
  void instantiate_stackOrder_bottomToTopThenPayload() {
    VehicleStack stack = MODEL.instantiate(new double[] {50_000, 10_000}, PAYLOAD);
    List<Vehicle> vehicles = stack.vehicles();
    assertEquals(3, vehicles.size());
    assertEquals(10_000, vehicles.get(0).dryMass(), 1e-6);
    assertEquals(2_000, vehicles.get(1).dryMass(), 1e-6);
    assertSame(PAYLOAD, vehicles.get(2));
  }

  @Test
  void instantiate_massAccounting() {
    VehicleStack stack = MODEL.instantiate(new double[] {50_000, 10_000}, PAYLOAD);
    assertEquals(10_000 + 2_000 + 150, stack.dryMass(), 1e-6);
    assertEquals(60_000, stack.propellantLoad(), 1e-6);
    assertEquals(120_000, stack.propellantCapacity(), 1e-6);
    assertEquals(72_150, stack.getMass(), 1e-6);
  }

  @Test
  void instantiate_delegatesLoadValidationToStageModel() {
    assertThrows(
        IllegalArgumentException.class,
        () -> MODEL.instantiate(new double[] {150_000, 10_000}, PAYLOAD));
  }

  @Test
  void instantiateFullyLoaded_equalsInstantiateWithCapacities() {
    VehicleStack full = MODEL.instantiateFullyLoaded(PAYLOAD);
    VehicleStack explicit = MODEL.instantiate(new double[] {100_000, 20_000}, PAYLOAD);
    assertEquals(explicit.getMass(), full.getMass(), 1e-6);
    assertEquals(explicit.propellantLoad(), full.propellantLoad(), 1e-6);
  }

  @Test
  void emptyStages_rejected() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new LauncherModel("EMPTY", "Empty", List.of(), new AscentProfile(7, 3, 2)));
  }

  /**
   * Expressiveness lock: the capability descriptor must express Ariane 5 ECA (solid boosters,
   * non-restartable cryogenic upper stage) without any future refactor.
   */
  @Test
  void capabilityDescriptor_expressesAriane5Eca() {
    StageModel eap =
        new StageModel(
            "EAP P241",
            33_000,
            240_000,
            new PropulsionSystem(275, 7_080_000),
            new StageCapabilities(
                IgnitionMode.GROUND,
                0,
                ShutdownMode.BURN_TO_DEPLETION,
                PropellantType.SOLID,
                0.0,
                StageRole.BOOSTER));
    StageModel epc =
        new StageModel(
            "EPC (Vulcain 2)",
            14_700,
            170_000,
            new PropulsionSystem(431, 1_390_000),
            new StageCapabilities(
                IgnitionMode.GROUND,
                0,
                ShutdownMode.COMMANDED,
                PropellantType.CRYOGENIC,
                0.0,
                StageRole.CORE));
    StageModel escA =
        new StageModel(
            "ESC-A (HM7B)",
            4_540,
            14_900,
            new PropulsionSystem(446, 67_000),
            new StageCapabilities(
                IgnitionMode.AIRSTART,
                0,
                ShutdownMode.COMMANDED,
                PropellantType.CRYOGENIC,
                3_600.0,
                StageRole.UPPER));

    assertFalse(eap.capabilities().variableLoad());
    assertEquals(0, escA.capabilities().restartCount());
    assertFalse(escA.capabilities().canCoastFor(5.25 * 3_600));
    assertTrue(epc.capabilities().variableLoad());
  }

  /** Expressiveness lock for a payload-integrated apogee kick motor. */
  @Test
  void capabilityDescriptor_expressesApogeeKickMotor() {
    StageCapabilities kickStage =
        new StageCapabilities(
            IgnitionMode.AIRSTART,
            1,
            ShutdownMode.COMMANDED,
            PropellantType.STORABLE,
            Double.POSITIVE_INFINITY,
            StageRole.KICK);
    assertTrue(kickStage.canCoastFor(5.25 * 3_600));
    assertTrue(kickStage.variableLoad());
  }
}
