package com.smousseur.orbitlab.simulation.mission.operation;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.maneuver.GravityTurnManeuver;
import com.smousseur.orbitlab.simulation.mission.optimizer.OptimizationResult;
import com.smousseur.orbitlab.simulation.mission.runtime.StageChainRunner;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentPlan;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentSequence;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.GravityTurnFirstBurnStage;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AerodynamicProperties;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.CoreThrottle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.*;
import java.util.List;
import java.util.Locale;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;

/**
 * <b>PHY-8 / L1, L2 and L3 — the iso-trajectory gate and the twin flight</b>.
 *
 * <p>Splitting the Falcon Heavy into {@code [boosters ×2, core, S2]} and flying it at full thrust
 * must move nothing — <b>to the bit</b>, not to a tolerance. {@code L1} proved it with the split as
 * a fixture against the catalog; {@code L2} moved the split <em>into</em> the catalog, so the
 * reference swapped sides. {@code L3} throttled the catalog's core, so they swapped once more:
 * {@link #AGGREGATED} is the frozen pre-L2 entry and the subject is {@link #SPLIT}, the catalog's
 * own stages with the throttle taken back off, on the engine of the entry.
 *
 * <p><b>Why the proof is kept rather than retired with L2.</b> The block's arithmetic — thrust
 * aggregation, {@code ΣF/Σ(F/Isp)}, depletion floor, consumption pro rata — outlives this lot and
 * will be exercised differently by the Ariane 64, with four boosters and two ISPs that do not
 * cancel in the quotient. A proof of inertness on the one case where inertness is checkable at the
 * bit is worth keeping for as long as that code lives.
 *
 * <p><b>Why bit equality is reachable.</b> Every figure of the split is an exact integer and the
 * boosters are twice the core, so the aggregate thrust is 22 800 000 N exactly, {@code ΣF/Σ(F/Isp)}
 * lands on 298 s exactly, and the block's dry mass, depletion floor, burn duration and jettison
 * mass all reproduce the former S1's. The engine of the catalog does not allow it: its 311 s come
 * out of that quotient one rounding short, which moves the ascent by 3 nm.
 *
 * <p>The profile flown is the one the two zero-tolerance gates use — hand-written loads {@code {600
 * 000, 100 000}} on {@code Spacecraft.LEGACY} — which split at the exact 2/3–1/3 pro rata.
 *
 * <p><b>One figure does move, and it is inert.</b> The former entry rounded its aggregate section
 * to 31.6 m²; three exemplars of 10.5 m² give 31.5, and the exact value is 31.56. Nothing reads it
 * — no production mission declares an atmosphere — so the trajectory is unaffected.
 */
class ParallelBlockAscentTest {
  private static final Logger logger = LogManager.getLogger(ParallelBlockAscentTest.class);

  private static final double LAT = 5.23;
  private static final double LON = -52.77;
  private static final double ALT = 0.0;
  private static final double BURN2_SECONDS = 250.0;
  private static final double TURN_EXPONENT = 0.65;
  private static final double TURN_HOLD = 0.9;
  private static final double G0 = Constants.G0_STANDARD_GRAVITY;

  /** The hand-written loads of the two zero-tolerance gates, and their 2/3 – 1/3 split. */
  private static final double[] SEQUENTIAL_LOADS = {600_000, 100_000};

  private static final double[] SPLIT_LOADS = {400_000, 200_000, 100_000};

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  // ── The block, before any flight ──────────────────────────────────────────

  @Test
  void theCatalogBlockReproducesTheFormerFirstStageBitForBit() {
    var aggregated = AGGREGATED.instantiate(SEQUENTIAL_LOADS, Spacecraft.LEGACY);
    var split = SPLIT.instantiate(SPLIT_LOADS, Spacecraft.LEGACY);

    var reference = aggregated.resolveActiveStage(aggregated.getMass());
    var block = split.resolveActiveStage(split.getMass());

    assertEquals(reference.propulsion().thrust(), block.propulsion().thrust(), 0.0);
    assertEquals(reference.propulsion().isp(), block.propulsion().isp(), 0.0);
    assertEquals(reference.dryMass(), block.dryMass(), 0.0);
    assertEquals(reference.depletionFloor(), block.depletionFloor(), 0.0);
    assertEquals(reference.massAfterJettison(), block.massAfterJettison(), 0.0);
    assertEquals(aggregated.getMass(), split.getMass(), 0.0);
  }

  @Test
  void atFullThrustTheCoreEmptiesWithTheBoosters_soOneJettisonDropsBoth() {
    var split = FULL_THRUST.instantiate(SPLIT_LOADS, Spacecraft.LEGACY);

    assertTrue(split.stagingPlan().hasParallelBlock());
    assertTrue(split.stagingPlan().parallelBlock().groupedJettison());
    assertEquals(0.0, split.stagingPlan().parallelBlock().coreLeftAtBoosterBurnout(), 0.0);
  }

  @Test
  void aGroupedBlockKeepsTheThreeHistoricalAscentPhases() {
    assertEquals(
        stageNames(missionOf(AGGREGATED, SEQUENTIAL_LOADS)),
        stageNames(missionOf(FULL_THRUST, SPLIT_LOADS)));
  }

  // ── The flight ────────────────────────────────────────────────────────────

  /**
   * The headline check: fly the vertical ascent then the gravity-turn phases at fixed variables,
   * through the catalog launcher and through the split one, and require the two states to be
   * <b>identical</b>. Same shape as {@code EarthOrbitNonRegressionTest}: two compositions of the
   * same mission, one run, tolerance zero.
   */
  @Test
  void theSplitFalconHeavyFliesTheVerySameAscent() {
    SpacecraftState sequential = flyAscent(missionOf(AGGREGATED, SEQUENTIAL_LOADS));
    SpacecraftState split = flyAscent(missionOf(SPLIT, SPLIT_LOADS));

    double deltaPosition = Vector3D.distance(sequential.getPosition(), split.getPosition());
    double deltaVelocity =
        Vector3D.distance(
            sequential.getPVCoordinates().getVelocity(), split.getPVCoordinates().getVelocity());
    logger.info(
        "Catalog (split) vs aggregated Falcon Heavy at MECO: Δpos {} m, Δvel {} m/s, Δmass {} kg",
        String.format(Locale.ROOT, "%.3e", deltaPosition),
        String.format(Locale.ROOT, "%.3e", deltaVelocity),
        String.format(Locale.ROOT, "%.3e", FastMath.abs(sequential.getMass() - split.getMass())));

    assertEquals(0.0, deltaPosition, 0.0, "splitting the block must move nothing");
    assertEquals(0.0, deltaVelocity, 0.0, "splitting the block must move nothing");
    assertEquals(sequential.getMass(), split.getMass(), 0.0);
    assertEquals(sequential.getDate(), split.getDate());
  }

  // ── The five-phase path the catalog flies since L3 ────────────────────────

  @Test
  void aThrottledCoreOutlastsTheBoostersAndGetsItsOwnPhase() {
    var split = Launchers.FALCON_HEAVY.instantiate(fullLoads(), Spacecraft.LEGACY);

    assertTrue(split.stagingPlan().parallelBlock().coreLeftAtBoosterBurnout() > 100_000);
    assertFalse(split.stagingPlan().parallelBlock().groupedJettison());
  }

  @Test
  void theThrottledAscentIsFivePhases() {
    List<String> names = stageNames(missionOf(Launchers.FALCON_HEAVY, fullLoads()));

    assertTrue(names.contains(AscentSequence.BOOSTER_SEPARATION_NAME), names.toString());
    assertTrue(names.contains(AscentSequence.CORE_BURN_NAME), names.toString());
    assertEquals(
        List.of(
            AscentSequence.FIRST_BURN_NAME,
            AscentSequence.BOOSTER_SEPARATION_NAME,
            AscentSequence.CORE_BURN_NAME,
            AscentSequence.SEPARATION_NAME,
            AscentSequence.SECOND_BURN_NAME),
        names.subList(1, 6));
  }

  /**
   * With nothing but the core held back, the boosters burn at a constant flow. The engines light
   * one settling millisecond after lift-off.
   */
  @Test
  void theBurnDurationsAreTheOnesOfTheThrustEachBlockHolds() {
    Mission mission = missionOf(CORE_THROTTLED, fullLoads());
    AscentPlan plan = planOf(mission, 600.0);

    double coreFlow = 8_227_000 / (311 * G0);
    double boosterCutoff = 822_000 / (2 * coreFlow);

    assertEquals(boosterCutoff, sinceLiftOff(plan.burn1Duration()), 2e-3);
    assertEquals(
        411_000 / coreFlow - (boosterCutoff - sparedByTheCore(boosterCutoff)),
        plan.coreBurnDuration(),
        1e-2);
    logger.info(
        "Throttled Falcon Heavy: boosters cut off at t+{} s, core at t+{} s",
        String.format(Locale.ROOT, "%.1f", sinceLiftOff(plan.burn1Duration())),
        String.format(
            Locale.ROOT, "%.1f", sinceLiftOff(plan.burn1Duration()) + plan.coreBurnDuration()));
  }

  /**
   * <b>The twin flight</b>, and the instrument that makes {@code L3}'s re-baseline attributable
   * rather than merely asserted.
   *
   * <p>One stack, one set of loads, one MECO date: the only thing separating the two states below
   * is the throttle, so whatever separates them is what {@code L3} moved. Nothing is pinned — the
   * displacement is logged for the lot's report, and the two assertions are the structural facts
   * the throttle cannot change.
   *
   * <p>The core-only phase is checked against what the throttle spares rather than against a
   * figure, because that identity is what makes it a phase at all: the three cores being identical,
   * the propellant spared is exactly the propellant burnt after the boosters are gone.
   */
  @Test
  void theThrottleIsTheOnlyThingSeparatingTheTwoFlights() {
    Mission full = missionOf(FULL_THRUST, fullLoads());
    Mission throttled = missionOf(CORE_THROTTLED, fullLoads());

    double transitionTime = stagingCompleteOf(throttled) + BURN2_SECONDS;
    AscentPlan planAtFullThrust = planOf(full, transitionTime);
    AscentPlan planThrottled = planOf(throttled, transitionTime);
    double blockBurn = planThrottled.burn1Duration();
    double coreOnly = planThrottled.coreBurnDuration();

    SpacecraftState atFullThrust = flyAscent(full, transitionTime);
    SpacecraftState throttledState = flyAscent(throttled, transitionTime);

    double deltaPosition =
        Vector3D.distance(atFullThrust.getPosition(), throttledState.getPosition());
    double deltaVelocity =
        Vector3D.distance(
            atFullThrust.getPVCoordinates().getVelocity(),
            throttledState.getPVCoordinates().getVelocity());
    logger.info(
        "Twin flight, f = 1 vs f = {}, same MECO at t+{} s: block burn {} s unchanged, core-only"
            + " {} s, Δpos {} m, Δvel {} m/s, Δmass {} kg",
        Launchers.FALCON_HEAVY.ascentProfile().coreThrottle().level(),
        String.format(Locale.ROOT, "%.1f", transitionTime),
        String.format(Locale.ROOT, "%.1f", blockBurn),
        String.format(Locale.ROOT, "%.1f", coreOnly),
        String.format(Locale.ROOT, "%.1f", deltaPosition),
        String.format(Locale.ROOT, "%.3f", deltaVelocity),
        String.format(Locale.ROOT, "%.1f", atFullThrust.getMass() - throttledState.getMass()));

    assertEquals(
        planAtFullThrust.burn1Duration(),
        blockBurn,
        1.0e-3,
        "the boosters run dry at the same instant: the throttle spares the core's tanks, not"
            + " theirs");
    assertEquals(
        sparedByTheCore(sinceLiftOff(blockBurn)),
        coreOnly,
        0.05,
        "the propellant the throttle spares is what the core burns alone");
    assertTrue(
        deltaPosition > 1.0,
        () -> "the throttle must actually move the trajectory; Δpos=" + deltaPosition);
  }

  // ── Fixtures ──────────────────────────────────────────────────────────────

  /**
   * The catalog Falcon Heavy with its centre core at full thrust, which is what the catalog
   * declared until {@code L3} throttled it. Built from the catalog stages rather than from figures
   * of its own, so everything but the throttle still tracks whatever the catalog says.
   *
   * <p>It is the mirror of the {@code throttledFalconHeavy(0.81)} helper {@code L1} and {@code L2}
   * used: the two halves of this class have swapped sides again, and the split-is-inert proof now
   * needs an un-throttled subject where it used to need a throttled one.
   */
  private static final LauncherModel FULL_THRUST = withCoreThrottle(CoreThrottle.FULL_THRUST);

  /**
   * The catalog Falcon Heavy with nothing held back but its core, and that only while the boosters
   * burn beside it. The catalog also throttles all three cores through the densest air and as they
   * empty, which moves the very durations the core throttle is measured on.
   */
  private static final LauncherModel CORE_THROTTLED =
      withCoreThrottle(Launchers.FALCON_HEAVY.ascentProfile().coreThrottle());

  private static LauncherModel withCoreThrottle(CoreThrottle coreThrottle) {
    LauncherModel launcher = Launchers.FALCON_HEAVY;
    AscentProfile catalog = launcher.ascentProfile();
    return new LauncherModel(
        launcher.id() + "_CORE_AT_" + coreThrottle.level(),
        launcher.displayName() + " (core at " + coreThrottle.level() + ")",
        launcher.stages(),
        new AscentProfile(
            catalog.verticalAscentDuration(),
            catalog.pitchKickAngleDeg(),
            catalog.interstageCoastDuration(),
            coreThrottle,
            catalog.maxDynamicPressure()));
  }

  /**
   * The Falcon Heavy as the catalog declared it before {@code L2}: one entry aggregating the three
   * identical kerolox cores. Frozen here because it is the reference the split must reproduce, and
   * because nothing else in the repository states it any more.
   */
  private static final LauncherModel AGGREGATED =
      new LauncherModel(
          "FALCON_HEAVY_AGGREGATED",
          "Falcon Heavy (aggregated first stage)",
          List.of(
              new StageModel(
                  "S1 (3 cores aggregated)",
                  66_000,
                  1_233_000,
                  new PropulsionSystem(298, 22_800_000),
                  new StageCapabilities(
                      IgnitionMode.GROUND,
                      0,
                      ShutdownMode.COMMANDED,
                      PropellantType.CRYOGENIC,
                      0.0,
                      StageRole.CORE),
                  new AerodynamicProperties(31.6, 0.4)),
              Launchers.FALCON_HEAVY.stages().getLast()),
          FULL_THRUST.ascentProfile());

  /** The three cores of the catalog at full thrust, each on a third of the engine above. */
  private static final LauncherModel SPLIT =
      new LauncherModel(
          "FALCON_HEAVY_SPLIT",
          "Falcon Heavy (split first stage)",
          FULL_THRUST.stages().stream().map(ParallelBlockAscentTest::onTheFormerEngine).toList(),
          FULL_THRUST.ascentProfile());

  private static StageModel onTheFormerEngine(StageModel stage) {
    if (stage.capabilities().ignition() != IgnitionMode.GROUND) {
      return stage;
    }
    return new StageModel(
        stage.name(),
        stage.unitDryMass(),
        stage.unitPropellantCapacity(),
        new PropulsionSystem(298, 7_600_000),
        stage.capabilities(),
        stage.unitAerodynamics(),
        stage.multiplicity());
  }

  private static double[] fullLoads() {
    return new double[] {822_000, 411_000, 107_500};
  }

  private static Mission missionOf(LauncherModel launcher, double[] loads) {
    return new EarthOrbitMission(
        "L1 gate",
        new LaunchConfiguration(launcher, loads, Spacecraft.LEGACY),
        400_000.0,
        400_000.0,
        LAT,
        LON,
        ALT);
  }

  /** The gravity turn takes over from the vertical ascent: its first burn is already under way. */
  private static double sinceLiftOff(double turnSeconds) {
    return Launchers.FALCON_HEAVY.ascentProfile().verticalAscentDuration() + turnSeconds;
  }

  /**
   * What the core spares until the boosters cut off, in seconds of its full flow. Its ramp counts
   * for half.
   */
  private static double sparedByTheCore(double boosterCutoff) {
    CoreThrottle core = Launchers.FALCON_HEAVY.ascentProfile().coreThrottle();
    double held = boosterCutoff - core.start() - 0.5 * ThrottleProgram.RAMP_SECONDS;
    return (1.0 - core.level()) * held;
  }

  /** The schedule this mission's own vehicle would fly, for a MECO at {@code transitionTime}. */
  private static AscentPlan planOf(Mission mission, double transitionTime) {
    mission.setCurrentState(mission.getInitialState(epoch()));
    SpacecraftState entry =
        mission.getStages().getFirst().propagateStandalone(mission.getCurrentState(), mission);
    return maneuverOf(mission, entry)
        .plan(entry, new double[] {transitionTime, TURN_EXPONENT, TURN_HOLD});
  }

  /** The earliest MECO that completes staging on this mission's own vehicle. */
  private static double stagingCompleteOf(Mission mission) {
    mission.setCurrentState(mission.getInitialState(epoch()));
    SpacecraftState entry =
        mission.getStages().getFirst().propagateStandalone(mission.getCurrentState(), mission);
    return maneuverOf(mission, entry).getStagingCompleteTime();
  }

  private static List<String> stageNames(Mission mission) {
    return mission.getStages().stream().map(MissionStage::getName).toList();
  }

  private static GravityTurnManeuver maneuverOf(Mission mission, SpacecraftState entry) {
    AscentProfile profile = Launchers.FALCON_HEAVY.ascentProfile();
    LaunchPlane plane = LaunchPlane.dueEast(LAT);
    double latitude = FastMath.toRadians(LAT);
    return new GravityTurnManeuver(
        mission.getVehicle(),
        entry.getMass(),
        profile.verticalAscentDuration(),
        FastMath.toRadians(profile.pitchKickAngleDeg()),
        plane.launchAzimuth(latitude),
        profile.interstageCoastDuration(),
        plane.commands(latitude),
        FlightContext.earth());
  }

  private static GravityTurnFirstBurnStage firstBurnOf(Mission mission) {
    for (MissionStage stage : mission.getStages()) {
      if (stage instanceof GravityTurnFirstBurnStage firstBurn) {
        return firstBurn;
      }
    }
    throw new AssertionError("no gravity-turn first burn in " + stageNames(mission));
  }

  /** Flies the vertical ascent then every gravity-turn phase, at this vehicle's own schedule. */
  private static SpacecraftState flyAscent(Mission mission) {
    return flyAscent(mission, stagingCompleteOf(mission) + BURN2_SECONDS);
  }

  /** Flies the vertical ascent then every gravity-turn phase, MECO scheduled by the caller. */
  private static SpacecraftState flyAscent(Mission mission, double transitionTime) {
    mission.setCurrentState(mission.getInitialState(epoch()));
    List<MissionStage> stages = mission.getStages();
    SpacecraftState entry =
        stages.getFirst().propagateStandalone(mission.getCurrentState(), mission);

    GravityTurnFirstBurnStage firstBurn = firstBurnOf(mission);
    double[] variables = {transitionTime, TURN_EXPONENT, TURN_HOLD};
    firstBurn.applyOptimization(new OptimizationResult(variables, 0.0, entry, 1, entry));

    int lastAscentPhase = stages.indexOf(firstBurn) + ascentPhaseCount(stages);
    List<MissionStage> ascent = stages.subList(1, lastAscentPhase);
    mission.setCurrentState(entry);
    SpacecraftState meco = StageChainRunner.plain().run(ascent, entry, mission);
    assertTrue(meco.getMass() < entry.getMass() - 1.0, "the ascent must actually fly");
    return meco;
  }

  private static int ascentPhaseCount(List<MissionStage> stages) {
    return stages.stream()
            .map(MissionStage::getName)
            .anyMatch(AscentSequence.CORE_BURN_NAME::equals)
        ? 5
        : 3;
  }

  private static AbsoluteDate epoch() {
    return new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC());
  }
}
