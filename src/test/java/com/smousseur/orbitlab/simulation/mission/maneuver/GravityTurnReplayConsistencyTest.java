package com.smousseur.orbitlab.simulation.mission.maneuver;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.Physics;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.detector.DepletionGuard;
import com.smousseur.orbitlab.simulation.mission.operation.GEOMission;
import com.smousseur.orbitlab.simulation.mission.optimizer.OptimizationResult;
import com.smousseur.orbitlab.simulation.mission.runtime.StageChainRunner;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentPlan;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentSequence;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.GravityTurnFirstBurnStage;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.UpperStageInsertion;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.CoreThrottle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.ode.events.Action;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.events.DateDetector;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.PVCoordinates;

/**
 * Guards the optimize-vs-ephemeris consistency of the ascent, and holds the étape 0 numeric
 * reference of the explicit-staging migration.
 *
 * <p><b>History, now closed.</b> The GEO optimize-vs-ephemeris divergence — ~5° of inclinaison once
 * the GTO → apogee-node → AKM chain had amplified it — was traced to the <b>vertical ascent flying
 * under two different gravity models</b>: {@code ConstantThrustStage.propagateStandalone} (which
 * {@code VerticalAscentStage} extends) built a point-mass {@code createSimplePropagator}, while the
 * ephemeris generator flew every stage under the 8×8 {@code createOptimizationPropagator}. Same 7 s
 * burn, same mass consumed, but a post-ascent state differing by ~0.4 m / 0.1 m/s — which the
 * gravity turn's {@code getEntryState()} never reconciled. {@code propagateStandalone} now builds
 * the 8×8 too, so the two passes coincide; the fixtures below hold that closure rather than the
 * former mismatch.
 *
 * <ul>
 *   <li>{@code verticalAscent_fliesTheSameGravityModelInBothPasses} — the fix: the two passes
 *       produce the same post-ascent state, to the bit. Red again if a point-mass propagator
 *       reappears in the optimize path;
 *   <li>{@code postAscentEntryDifference_isAmplifiedByTheGravityTurn} — why that matters: an entry
 *       difference of the historical magnitude, injected deliberately, still moves the gravity-turn
 *       exit by a real margin. The gravity turn amplifies its entry, so the entry must be shared;
 *   <li>{@code samePostAscentState_configDifferenceIsHarmless} — the dead end that was ruled out:
 *       the same entry under the two <em>propagator configs</em> (armQuiet+tracker vs
 *       arm+MECO+multiplexer), even <b>with staging</b>, agrees to the bit;
 *   <li>{@code firstBurnConfigure_startsTheReplayFromTheKickedState} — the (correct but
 *       divergence-irrelevant) 2b pitch-kick fix, now carried by the first ascent phase;
 *   <li>{@code gravityTurnExit_matchesTheRecordedPreSplitBaseline} — étape 0 of the
 *       explicit-staging migration: the pre-split reference the three-phase ascent must reproduce;
 *   <li>{@code threePhaseAscent_reproducesThePreSplitBaseline} — étape 2: it does reproduce it,
 *       within the N2 tolerances;
 *   <li>{@code threePhaseAscent_optimizeAndReplayFlyTheSameChain} — étape 2: and both passes fly
 *       that split through one traversal, so they cannot drift apart again.
 * </ul>
 *
 * <p>The regime matters (sub-orbital climbing entry, |v| ≈ 466 m/s, with staging), so the fixtures
 * fly the actual Falcon Heavy vertical ascent rather than a synthetic state.
 */
class GravityTurnReplayConsistencyTest {
  private static final Logger logger = LogManager.getLogger(GravityTurnReplayConsistencyTest.class);

  // Falcon Heavy GEO profile, mirroring PropellantLoadOptimizerIntegrationTest.
  private static final double PARKING_ALT = 400_000.0;
  private static final double GEO_ALT = 35_786_000.0;
  private static final double LAT = 5.23;
  private static final double LON = -52.77;
  private static final double PITCH_KICK_DEG = 3.0; // FALCON_HEAVY AscentProfile
  private static final double INTERSTAGE_COAST = 2.0;

  private static final double TURN_EXPONENT = 0.32;

  /**
   * Where the thrust stood when the first stage of the recorded flight burnt out, on a turn that
   * then went on to the horizontal at the exit: the first burn is the recorded one to the bit.
   */
  private static final double TURN_HOLD = Math.pow(145.364657 / 149.364657, TURN_EXPONENT);

  // ── Étape 0 baseline of the explicit-staging migration ─────
  // Recorded on the pre-split code (commit 1d53e83), fixed variables, no optimizer involved.
  //
  // RE-RECORDED at MIS-7 P1.a-bis,
  // after correcting the pitch kick's local horizontal basis, which had east and west swapped and
  // so
  // mirrored every commanded azimuth about the site meridian. The correction is a deliberate
  // behaviour change, not a bug fix with no consequence, and the displacement it inflicts on this
  // fixture was measured before being accepted:
  //
  //   Δposition 890.733 m   (tolerance 10 m)
  //   Δvelocity   5.781 m/s (tolerance 0.05 m/s)
  //
  // 89× the position tolerance and 116× the velocity one. The schedule did NOT move — burn 1
  // duration, staging completion, MECO date and MECO mass are unchanged to the last recorded digit,
  // as they must be: the basis touches the heading, not the propellant. Nor did the plane: the
  // mirror is symmetric about the site meridian, so it moves the node and not the inclination,
  // which
  // is exactly why nothing in the suite had ever caught it.
  //
  // The tolerances below are UNTOUCHED. Re-recording a measured reference after an assumed change
  // is
  // legitimate and is documented here; widening a tolerance to make a test pass is the failure spec
  // §9 forbids, and the two must not be confused.
  // RE-RECORDED at PHY-8, closing the L3 fallout: the sizing of the top stage had just gained 1 300
  // m/s of insertion ΔV, so this fixture's Falcon Heavy leaves the pad with a fuller S2.
  // The displacement was measured before being accepted:
  //
  //   MECO mass  17 360.267 -> 21 476.105 kg   (+4 115.838)
  //   Δposition   3 105.323 m                  (tolerance 10 m)
  //   Δvelocity     148.500 m/s                (tolerance 0.05 m/s)
  //
  // The SCHEDULE did not move — burn 1 duration, staging completion and the exit date are unchanged
  // to the last recorded digit, as they must be: the reserve changes what is aboard, not when
  // anything happens. What moved is what four tonnes of extra mass do to a fixed-variable ascent,
  // which is the whole point of a fixture that flies frozen variables. The tolerances below are
  // UNTOUCHED.
  // RE-RECORDED at PHY-2/L3 (2026-09-11): the Falcon Heavy first stage flies 298 s instead of 296,
  // so this fixed-variable ascent burns a longer first stage (149.98 → 151.04 s) and hands over a
  // different state. The tolerances below are UNTOUCHED; only the reference moves.
  // RE-RECORDED on the published engine of the Falcon Heavy (2026-12-28): 311 s and 8 227 kN a core
  // in vacuum, where an average of 298 s and 7 600 kN stood in for it. The first stage gives the
  // same propellant faster (151.04 → 145.36 s) and hands over 10.7 km and 344 m/s further, at the
  // same mass. The tolerances below are UNTOUCHED.
  // RE-RECORDED when the thrust began to hold its angle past the end of the first stage
  // (2026-12-28), where it turned on to the horizontal. The upper stage only burns for two seconds
  // here: the exit moves by 0.5 m and 0.6 m/s, and neither the schedule nor the mass did. The
  // tolerances below are UNTOUCHED.
  private static final double REF_BURN1_DURATION_S = 145.364657;
  private static final double REF_STAGING_COMPLETE_S = 147.364657;
  private static final double REF_EXIT_DT_S = 149.364657;
  private static final double REF_EXIT_MASS_KG = 21113.827;
  private static final Vector3D REF_EXIT_POSITION =
      new Vector3D(-3953883.672404, -5023615.799677, 590180.334438);
  private static final Vector3D REF_EXIT_VELOCITY =
      new Vector3D(6326.555384, -5401.398912, -37.976092);

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  /**
   * The catalog Falcon Heavy with its core at full thrust — the vehicle every {@code REF_*} above
   * was recorded on, and the only one this class can fly.
   *
   * <p><b>Why it is frozen here rather than read from the catalog.</b> {@code PHY-8 / L3} throttles
   * the centre core, which gives the ascent a core-only phase; the single-propagator gravity turn
   * plants its jettison inside one burn and knows two burns, not three, so it <em>refuses</em> such
   * a stack outright. Three of the fixtures below go through that path, and it is the path they
   * exist to compare against.
   *
   * <p>This is not a workaround for the refusal. The étape 0 reference of the explicit-staging
   * migration was measured on a Falcon Heavy that was neither split nor throttled, so freezing the
   * vehicle at full thrust is what that reference <em>is</em>. The stages are read from the catalog
   * rather than restated, so everything but the throttle still tracks it.
   */
  private static final LauncherModel FULL_THRUST = fullThrust(Launchers.FALCON_HEAVY);

  private static LauncherModel fullThrust(LauncherModel launcher) {
    AscentProfile profile = launcher.ascentProfile();
    return new LauncherModel(
        launcher.id() + "_FULL_THRUST",
        launcher.displayName() + " (core at full thrust)",
        launcher.stages(),
        new AscentProfile(
            profile.verticalAscentDuration(),
            profile.pitchKickAngleDeg(),
            profile.interstageCoastDuration(),
            CoreThrottle.FULL_THRUST,
            profile.maxDynamicPressure()));
  }

  /**
   * A Falcon Heavy GEO mission, with the loads the reference below was recorded with: an upper
   * stage sized for the mission. A mission leaves with a full one, and would not reproduce the
   * recording.
   */
  private static GEOMission geoMission() {
    double[] launcherLoads = {822_000.0, 411_000.0, 14_372.684501646187};
    return new GEOMission(
        "GT replay test",
        new LaunchConfiguration(
            FULL_THRUST,
            launcherLoads,
            Payloads.GEO_SAT.toSpacecraft(Payloads.GEO_SAT.defaultDryMass(), 1_315.1887833798764)),
        PARKING_ALT,
        GEO_ALT,
        LAT,
        LON,
        0.0,
        0.0);
  }

  /**
   * The state at gravity-turn entry: the real post-vertical-ascent state, obtained by flying the
   * mission's own first stage. This is the sub-orbital climbing regime (|v| ≈ 470 m/s) where the
   * config difference bites — not the orbital circular fixtures that hid it.
   */
  private record GtSetup(GravityTurnManeuver maneuver, SpacecraftState entry) {}

  private static GtSetup gravityTurnAtEntry() {
    GEOMission mission = geoMission();
    AbsoluteDate epoch = new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC());
    mission.setCurrentState(mission.getInitialState(epoch));

    MissionStage verticalAscent = mission.getStages().getFirst();
    SpacecraftState postVa = verticalAscent.propagateStandalone(mission.getCurrentState(), mission);

    // The maneuver the GEO gravity-turn stage builds internally (launch latitude / target
    // inclination are 0 on that stage, as in GEOMission.buildStages).
    double azimuth = Physics.getLaunchAzimuth();
    GravityTurnManeuver maneuver =
        new GravityTurnManeuver(
            mission.getVehicle(),
            postVa.getMass(),
            Math.toRadians(PITCH_KICK_DEG),
            azimuth,
            INTERSTAGE_COAST,
            FlightContext.earth());
    return new GtSetup(maneuver, postVa);
  }

  /**
   * Replays the GT exactly as {@code MissionEphemerisGenerator} drives it, from the given start.
   */
  private static SpacecraftState replayLikeGenerator(
      GravityTurnManeuver maneuver, SpacecraftState start, double[] variables) {
    AscentPlan plan = maneuver.plan(start, variables);
    NumericalPropagator prop =
        OrekitService.get()
            .createOptimizationPropagator(FlightContext.earth(), plan.maxStepSeconds());
    prop.setInitialState(start);
    maneuver.configure(prop, plan); // single source of truth, shared with the optimize path
    DepletionGuard.arm(prop, maneuver.getDepletionFloor(), "GT"); // loud, as GravityTurnStage does
    AbsoluteDate meco = plan.mecoDate();
    prop.addEventDetector(new DateDetector(meco).withHandler((s, d, inc) -> Action.STOP));
    prop.getMultiplexer().add(1.0, state -> {}); // fixed-step sampler, as the generator adds
    return prop.propagate(meco);
  }

  /**
   * Post-vertical-ascent state as each pass computes it. Both fly 8×8 today; the field names say
   * which pass, not which gravity model, precisely because the model is no longer what differs.
   */
  private record PostVa(
      SpacecraftState optimizePass, SpacecraftState ephemerisPass, double burn1Mass) {}

  private static PostVa postVerticalAscentBothPasses() {
    GEOMission mission = geoMission();
    AbsoluteDate epoch = new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC());
    SpacecraftState initial = mission.getInitialState(epoch);
    MissionStage va = mission.getStages().getFirst();

    // Optimize pass: propagateStandalone, which builds its own propagator (8×8 since the fix).
    mission.setCurrentState(initial);
    SpacecraftState optimizePass = va.propagateStandalone(initial, mission);

    // Ephemeris pass: the generator flies every stage under createOptimizationPropagator (8×8).
    mission.setCurrentState(initial);
    NumericalPropagator p8 =
        OrekitService.get()
            .createOptimizationPropagator(
                FlightContext.earth(), va.maxStepSeconds(initial, mission));
    p8.setInitialState(initial);
    va.configure(p8, mission);
    AbsoluteDate end =
        va.getConfiguredEndDate() != null
            ? va.getConfiguredEndDate()
            : initial.getDate().shiftedBy(7.0);
    SpacecraftState ephemerisPass = p8.propagate(end);
    return new PostVa(optimizePass, ephemerisPass, optimizePass.getMass());
  }

  /** The given state, displaced by {@code dPos} along the radius and {@code dVel} along v. */
  private static SpacecraftState displaced(SpacecraftState state, double dPos, double dVel) {
    Vector3D position = state.getPosition();
    Vector3D velocity = state.getPVCoordinates().getVelocity();
    PVCoordinates pv =
        new PVCoordinates(
            position.add(new Vector3D(dPos, position.normalize())),
            velocity.add(new Vector3D(dVel, velocity.normalize())));
    CartesianOrbit orbit =
        new CartesianOrbit(pv, state.getFrame(), state.getDate(), state.getOrbit().getMu());
    return new SpacecraftState(orbit).withMass(state.getMass());
  }

  /**
   * The closure of bilan 11 §3.9: the vertical ascent is flown under the <b>same</b> gravity model
   * by both passes, so the gravity turn starts from the same state either way.
   *
   * <p>This fixture used to assert the opposite — that the optimize pass (point-mass {@code
   * createSimplePropagator}) and the ephemeris pass (8×8) produced post-ascent states ~0.4 m / 0.1
   * m/s apart, the seed of the ~5° GEO inclinaison divergence. {@code
   * ConstantThrustStage.propagateStandalone} now builds the 8×8 propagator, the difference is
   * exactly zero, and this fixture holds it there: it turns red the day a point-mass propagator
   * reappears on the optimize path — which is how the divergence would come back.
   */
  @Test
  void verticalAscent_fliesTheSameGravityModelInBothPasses() {
    PostVa va = postVerticalAscentBothPasses();
    double dPos =
        Vector3D.distance(va.optimizePass().getPosition(), va.ephemerisPass().getPosition());
    double dVel =
        Vector3D.distance(
            va.optimizePass().getPVCoordinates().getVelocity(),
            va.ephemerisPass().getPVCoordinates().getVelocity());
    logger.info(
        "Vertical Ascent optimize vs ephemeris post-state: Δpos={} m, Δvel={} m/s, |v|≈{} m/s",
        String.format(java.util.Locale.ROOT, "%.2e", dPos),
        String.format(java.util.Locale.ROOT, "%.2e", dVel),
        String.format(
            java.util.Locale.ROOT,
            "%.1f",
            va.optimizePass().getPVCoordinates().getVelocity().getNorm()));
    assertEquals(
        va.optimizePass().getMass(), va.ephemerisPass().getMass(), 1.0, "same mass consumed");
    assertEquals(0.0, dPos, 1.0e-6, "the two passes must fly the same vertical ascent (position)");
    assertEquals(0.0, dVel, 1.0e-9, "the two passes must fly the same vertical ascent (velocity)");
  }

  /**
   * Why the shared entry matters: the gravity turn <b>amplifies</b> whatever difference it is
   * handed. Feeding it two entries a mere 0.4 m / 0.1 m/s apart — the magnitude the VA
   * gravity-model mismatch used to produce — moves its exit by tens of meters, which the GTO →
   * apogee-node → AKM chain then blew up to ~5° of inclinaison.
   *
   * <p>The difference is injected deliberately here, since the ascent no longer produces one on its
   * own. That keeps the sensitivity documented — and it is what makes the N2 tolerances of the
   * explicit-staging migration meaningful: 10 m at MECO is not slack, it is the budget for an entry
   * difference three orders of magnitude smaller.
   */
  @Test
  void postAscentEntryDifference_isAmplifiedByTheGravityTurn() {
    PostVa va = postVerticalAscentBothPasses();
    SpacecraftState entry = va.optimizePass();
    // The historical VA mismatch magnitude, reproduced synthetically.
    SpacecraftState nudgedEntry = displaced(entry, 0.4, 0.1);

    double azimuth = Physics.getLaunchAzimuth();
    GravityTurnManeuver maneuver =
        new GravityTurnManeuver(
            geoMission().getVehicle(),
            va.burn1Mass(),
            Math.toRadians(PITCH_KICK_DEG),
            azimuth,
            INTERSTAGE_COAST,
            FlightContext.earth());
    double[] variables = {maneuver.getStagingCompleteTime() + 2.0, TURN_EXPONENT, TURN_HOLD};

    // Same maneuver, same config, same variables: the ONLY difference is the entry state.
    SpacecraftState fromEntry = maneuver.propagateForOptimization(entry, variables);
    SpacecraftState fromNudgedEntry = maneuver.propagateForOptimization(nudgedEntry, variables);
    assertTrue(fromEntry.getMass() < va.burn1Mass() - 1.0, "GT must fly (mass consumed)");

    double dPos = Vector3D.distance(fromEntry.getPosition(), fromNudgedEntry.getPosition());
    double dVel =
        Vector3D.distance(
            fromEntry.getPVCoordinates().getVelocity(),
            fromNudgedEntry.getPVCoordinates().getVelocity());
    logger.info(
        "GT exit from a 0.4 m / 0.1 m/s entry difference: Δpos={} m, Δvel={} m/s",
        String.format(java.util.Locale.ROOT, "%.1f", dPos),
        String.format(java.util.Locale.ROOT, "%.4f", dVel));
    assertTrue(
        dPos > 1.0,
        () -> "the gravity turn must amplify an entry difference of that size; Δpos=" + dPos);
  }

  @Test
  void samePostAscentState_configDifferenceIsHarmless() {
    GtSetup gt = gravityTurnAtEntry();
    double[] variables = {gt.maneuver().getStagingCompleteTime() + 2.0, TURN_EXPONENT, TURN_HOLD};

    // Same entry, staging happens — vary only the propagator config (optimize vs generator). It
    // agrees to the bit, ruling out the config (and detectors, and multiplexer) as the cause.
    SpacecraftState optimize = gt.maneuver().propagateForOptimization(gt.entry(), variables);
    SpacecraftState generator =
        replayLikeGenerator(gt.maneuver(), gt.maneuver().applyKick(gt.entry()), variables);

    double dPos = Vector3D.distance(optimize.getPosition(), generator.getPosition());
    double dVel =
        Vector3D.distance(
            optimize.getPVCoordinates().getVelocity(), generator.getPVCoordinates().getVelocity());
    logger.info(
        "GT config residual, same entry WITH staging: Δpos={} m, Δvel={} m/s",
        String.format(java.util.Locale.ROOT, "%.2e", dPos),
        String.format(java.util.Locale.ROOT, "%.2e", dVel));
    assertEquals(0.0, dPos, 1.0e-3, "same entry: the two configs agree (config is not the cause)");
    assertEquals(0.0, dVel, 1.0e-6, "same entry: the two configs agree on velocity");
  }

  /**
   * Étape 0 of the explicit-staging migration: the numeric reference of the gravity turn at
   * <b>fixed variables</b>, so the split into {@code Gravity turn (S1) → S1 separation → Gravity
   * turn (S2)} can be checked without running a search.
   *
   * <p>Three quantities are pinned, and they are exactly the ones the split must reproduce:
   *
   * <ul>
   *   <li>{@code burn1Duration} and {@code stagingCompleteTime} — the date arithmetic the split
   *       phases inherit;
   *   <li>the state at gravity-turn exit (MECO) — date, mass, position, velocity, at the N2
   *       tolerances of §7.1 (1 ms / 1 kg / 10 m / 0.05 m/s).
   * </ul>
   *
   * <p>Recorded on the pre-split code, seed-free (no optimizer involved), Falcon Heavy GEO profile.
   * After the split this test must fly the three-phase chain from the same entry and land here.
   */
  @Test
  void gravityTurnExit_matchesTheRecordedPreSplitBaseline() {
    GtSetup gt = gravityTurnAtEntry();
    double transitionTime = gt.maneuver().getStagingCompleteTime() + 2.0;
    double[] variables = {transitionTime, TURN_EXPONENT, TURN_HOLD};

    SpacecraftState exit = gt.maneuver().propagateForOptimization(gt.entry(), variables);
    double dt = exit.getDate().durationFrom(gt.entry().getDate());
    Vector3D position = exit.getPosition();
    Vector3D velocity = exit.getPVCoordinates().getVelocity();

    logger.info(
        "Ascent baseline (fixed variables): burn1={} s, stagingComplete={} s, transition={} s",
        String.format(java.util.Locale.ROOT, "%.6f", gt.maneuver().getBurn1Duration()),
        String.format(java.util.Locale.ROOT, "%.6f", gt.maneuver().getStagingCompleteTime()),
        String.format(java.util.Locale.ROOT, "%.6f", transitionTime));
    logger.info(
        "Ascent baseline GT exit: t+{} s, mass={} kg, pos=({}), vel=({})",
        String.format(java.util.Locale.ROOT, "%.6f", dt),
        String.format(java.util.Locale.ROOT, "%.3f", exit.getMass()),
        String.format(
            java.util.Locale.ROOT,
            "%.6f, %.6f, %.6f",
            position.getX(),
            position.getY(),
            position.getZ()),
        String.format(
            java.util.Locale.ROOT,
            "%.6f, %.6f, %.6f",
            velocity.getX(),
            velocity.getY(),
            velocity.getZ()));

    assertEquals(REF_BURN1_DURATION_S, gt.maneuver().getBurn1Duration(), 1.0e-3, "burn 1 duration");
    assertEquals(
        REF_STAGING_COMPLETE_S, gt.maneuver().getStagingCompleteTime(), 1.0e-3, "staging complete");
    assertEquals(REF_EXIT_DT_S, dt, 1.0e-3, "GT exit date");
    assertEquals(REF_EXIT_MASS_KG, exit.getMass(), 1.0, "GT exit mass");
    assertEquals(
        0.0, Vector3D.distance(REF_EXIT_POSITION, position), 10.0, "GT exit position (10 m)");
    assertEquals(
        0.0, Vector3D.distance(REF_EXIT_VELOCITY, velocity), 0.05, "GT exit velocity (0.05 m/s)");
  }

  /**
   * Flies the explicit three-phase ascent exactly as {@code StageChainRunner} drives it on the
   * replay pass, with the given variables injected into the first burn.
   */
  private static SpacecraftState replayThreePhaseAscent(
      GEOMission mission, SpacecraftState entry, double[] variables) {
    List<MissionStage> ascent =
        AscentSequence.gravityTurn(
            mission.getVehicle(),
            FULL_THRUST.ascentProfile(),
            UpperStageInsertion.parking(PARKING_ALT),
            LAT);
    ((GravityTurnFirstBurnStage) ascent.getFirst())
        .applyOptimization(new OptimizationResult(variables, 0.0, entry, 1, entry));
    mission.setCurrentState(entry);
    return StageChainRunner.plain().run(ascent, entry, mission);
  }

  /**
   * Étape 2 of the explicit-staging migration: the ascent split into {@code Gravity turn (S1) → S1
   * separation → Gravity turn (S2)} lands on the <b>same</b> MECO as the single-propagator ascent
   * it replaces, at the N2 tolerances of spec 01 §7.1 (1 ms / 1 kg / 10 m / 0.05 m/s).
   *
   * <p>This is the fixture the split has to earn. Cutting one propagation into three restarts the
   * adaptive integrator at each phase boundary, so the arithmetic cannot be bit-identical — but the
   * <em>schedule</em> can be, and that is what {@code AscentPlan} guarantees: burn 1 to flame-out,
   * jettison at {@code kick + 1e-3 + burn1 + 1e-3}, interstage coast, second ignition, MECO. Same
   * fixed variables as {@link #gravityTurnExit_matchesTheRecordedPreSplitBaseline}, same entry, no
   * optimizer involved — the difference measured here is the split and nothing else.
   */
  @Test
  void threePhaseAscent_reproducesThePreSplitBaseline() {
    GtSetup gt = gravityTurnAtEntry();
    double transitionTime = gt.maneuver().getStagingCompleteTime() + 2.0;
    double[] variables = {transitionTime, TURN_EXPONENT, TURN_HOLD};

    SpacecraftState exit = replayThreePhaseAscent(geoMission(), gt.entry(), variables);
    double dt = exit.getDate().durationFrom(gt.entry().getDate());
    Vector3D position = exit.getPosition();
    Vector3D velocity = exit.getPVCoordinates().getVelocity();

    logger.info(
        "Three-phase ascent exit: t+{} s, mass={} kg, Δpos vs baseline={} m, Δvel={} m/s",
        String.format(java.util.Locale.ROOT, "%.6f", dt),
        String.format(java.util.Locale.ROOT, "%.3f", exit.getMass()),
        String.format(
            java.util.Locale.ROOT, "%.3f", Vector3D.distance(REF_EXIT_POSITION, position)),
        String.format(
            java.util.Locale.ROOT, "%.5f", Vector3D.distance(REF_EXIT_VELOCITY, velocity)));

    assertEquals(REF_EXIT_DT_S, dt, 1.0e-3, "MECO date");
    assertEquals(REF_EXIT_MASS_KG, exit.getMass(), 1.0, "MECO mass");
    assertEquals(0.0, Vector3D.distance(REF_EXIT_POSITION, position), 10.0, "MECO position (10 m)");
    assertEquals(
        0.0, Vector3D.distance(REF_EXIT_VELOCITY, velocity), 0.05, "MECO velocity (0.05 m/s)");
  }

  /**
   * The optimize-vs-replay contract of the split: the chain the search flies and the chain the
   * ephemeris pass replays are the <b>same</b> traversal of the same three phases, so they must
   * land on the same MECO — not merely within the N2 budget.
   *
   * <p>This is what closes the door the divergence of bilan 11 §3.9 came through. Two
   * implementations of "walk the ascent" would be free to restart the integrator differently; one,
   * used by both, cannot.
   */
  @Test
  void threePhaseAscent_optimizeAndReplayFlyTheSameChain() {
    GtSetup gt = gravityTurnAtEntry();
    double[] variables = {gt.maneuver().getStagingCompleteTime() + 2.0, TURN_EXPONENT, TURN_HOLD};

    GEOMission optimizeMission = geoMission();
    optimizeMission.setCurrentState(gt.entry());
    GravityTurnFirstBurnStage firstBurn =
        (GravityTurnFirstBurnStage)
            AscentSequence.gravityTurn(
                    optimizeMission.getVehicle(),
                    FULL_THRUST.ascentProfile(),
                    UpperStageInsertion.parking(PARKING_ALT),
                    LAT)
                .getFirst();
    SpacecraftState optimize = firstBurn.buildProblem(optimizeMission).propagate(variables);

    SpacecraftState replay = replayThreePhaseAscent(geoMission(), gt.entry(), variables);

    double dPos = Vector3D.distance(optimize.getPosition(), replay.getPosition());
    double dVel =
        Vector3D.distance(
            optimize.getPVCoordinates().getVelocity(), replay.getPVCoordinates().getVelocity());
    logger.info(
        "Three-phase ascent optimize vs replay: Δpos={} m, Δvel={} m/s, Δmass={} kg",
        String.format(java.util.Locale.ROOT, "%.2e", dPos),
        String.format(java.util.Locale.ROOT, "%.2e", dVel),
        String.format(
            java.util.Locale.ROOT, "%.2e", Math.abs(optimize.getMass() - replay.getMass())));

    assertEquals(0.0, dPos, 1.0e-3, "one traversal: the two passes must agree on position");
    assertEquals(0.0, dVel, 1.0e-6, "one traversal: the two passes must agree on velocity");
    assertEquals(replay.getMass(), optimize.getMass(), 1.0e-6, "and on mass");
  }

  /**
   * The 2b fix, now carried by the first ascent phase: {@code GravityTurnFirstBurnStage.configure}
   * — the ephemeris replay path — applies the pitch kick and resets the propagator's initial state
   * to the kicked one (the generator sets it to the pre-kick saved entry before calling configure).
   * Correct in itself, though it does not resolve the divergence (the kick washes out; the config
   * difference above is the real cause).
   */
  @Test
  void firstBurnConfigure_startsTheReplayFromTheKickedState() {
    GtSetup gt = gravityTurnAtEntry();
    GravityTurnFirstBurnStage stage =
        (GravityTurnFirstBurnStage)
            AscentSequence.gravityTurn(
                    geoMission().getVehicle(),
                    FULL_THRUST.ascentProfile(),
                    UpperStageInsertion.parking(PARKING_ALT),
                    LAT)
                .getFirst();
    double[] variables = {gt.maneuver().getStagingCompleteTime() + 2.0, TURN_EXPONENT, TURN_HOLD};
    SpacecraftState preKick = gt.entry();
    stage.applyOptimization(new OptimizationResult(variables, 0.0, preKick, 1, preKick));

    Mission mission = geoMission();
    mission.setCurrentState(preKick); // the generator sets this to the pre-kick opt.getEntryState()

    NumericalPropagator propagator =
        OrekitService.get()
            .createOptimizationPropagator(
                FlightContext.earth(), stage.maxStepSeconds(preKick, mission));
    propagator.setInitialState(preKick); // exactly what the generator does before configure
    stage.configure(propagator, mission);

    Vector3D flownVel = propagator.getInitialState().getPVCoordinates().getVelocity();
    Vector3D kickedVel = gt.maneuver().applyKick(preKick).getPVCoordinates().getVelocity();
    Vector3D preKickVel = preKick.getPVCoordinates().getVelocity();
    assertEquals(
        0.0,
        Vector3D.distance(flownVel, kickedVel),
        1.0e-9,
        "configure must reset the propagator to the kicked entry velocity");
    assertTrue(
        Vector3D.distance(flownVel, preKickVel) > 1.0e-3,
        "configure must NOT leave the replay on the pre-kick velocity the generator supplied");
  }
}
