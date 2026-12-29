package com.smousseur.orbitlab.simulation.mission.optimizer;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.operation.EarthOrbitMission;
import com.smousseur.orbitlab.simulation.mission.operation.GEOMission;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionComputeResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionOptimizer;
import com.smousseur.orbitlab.simulation.mission.runtime.StagePerformance;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.StagePropellant;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;

/**
 * N2 non-regression baseline of the ascent, for the explicit-staging migration.
 *
 * <p>Splitting the gravity turn into {@code Gravity turn (S1) → S1 separation → Gravity turn (S2)}
 * restarts the adaptive integrator at each new phase boundary, so the refactor cannot be
 * bit-identical. Non-regression is therefore defined by measured tolerances on the quantities the
 * split could plausibly move: the MECO state, the final orbit, and the solution its search retains.
 *
 * <p>The recorded values in {@link #LEO_400_BASELINE} / {@link #GEO_BASELINE} are the reference
 * each migration step is compared against. The measured snapshot is also written to {@code
 * build/baseline/<profile>-n2.txt} on every run, so two steps can be diffed directly.
 *
 * <p><b>What a whole-mission run can and cannot pin.</b> Each fixture re-runs the search of the
 * ascent, which stops near its optimum rather than on it: any tiny change of the landscape moves
 * where that is. Quantities that follow from the retained variables (the MECO date above all)
 * therefore cannot be pinned tighter than the variables themselves; see {@link #assertMeco}. The
 * split's fidelity <em>at fixed variables</em> belongs to a different, faster fixture: {@code
 * GravityTurnReplayConsistencyTest#threePhaseAscent_reproducesThePreSplitBaseline}.
 *
 * <p><b>Each fixture is a complete mission optimization</b>, measured at 7 s (LEO) and 11 s (GEO)
 * of optimizer wall clock on 2026-08-16 — the figures the class javadoc used to quote, ~1 min and
 * ~2 min, predate the explicit-staging split. It runs with the rest of the suite; if it ever grows
 * back to the minute, gate it the way the other integration loops are gated rather than deleting
 * its coverage.
 *
 * <p>The two fixtures are the ones the N1 hard criteria already fly: {@code
 * LEOMissionOptimizationTest#testFalconHeavy} (Falcon Heavy, LEO 400 km) and {@code
 * GEOMissionOptimizationTest#testGEOMission} (Falcon Heavy, parking 400 km → GEO).
 */
@EnabledIfSystemProperty(named = "orbitlab.slowTests", matches = "true")
class AscentBaselineN2Test extends AbstractTrajectoryOptimizerTest {
  private static final Logger logger = LogManager.getLogger(AscentBaselineN2Test.class);

  /**
   * Fixed launch epoch, identical to the N1 optimization tests. Built on demand: the UTC scale is
   * only available once {@link OrekitService#initialize()} has run.
   */
  private static AbsoluteDate epoch() {
    return new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC());
  }

  /** Every ascent phase name starts with this, before and after the split. */
  private static final String ASCENT_PHASE_PREFIX = "Gravity turn";

  /** Optimization key of the gravity-turn problem; unchanged by the split. */
  private static final String GRAVITY_TURN_KEY = "Gravity turn";

  // ── N2 tolerances ────────────────────────────────────────────
  private static final double MECO_DATE_TOLERANCE_S = 1.0e-3;
  private static final double MECO_MASS_TOLERANCE_KG = 1.0;
  private static final double MECO_POSITION_TOLERANCE_M = 10.0;
  private static final double MECO_VELOCITY_TOLERANCE_MPS = 0.05;
  private static final double ORBIT_RELATIVE_TOLERANCE = 1.0e-3; // 0.1 %
  private static final double INCLINATION_TOLERANCE_DEG = 0.01;
  private static final double TRANSITION_TIME_TOLERANCE_S = 0.5;

  /**
   * When {@code -Dorbitlab.recordBaseline=true}, {@link #compare} prints the flown snapshot as a
   * pasteable {@link Baseline} literal instead of asserting, so a legitimate re-baseline
   * regenerates the pinned constant exactly rather than by hand. Off by default: the gate asserts.
   */
  private static final boolean RECORD_BASELINE = Boolean.getBoolean("orbitlab.recordBaseline");

  // ── Recorded baseline, post-split (2026-08-03, seed 42, étape 3) ─────────
  // Full snapshots (ΔV, per-stage accounting, ephemeris point counts) are kept with the baseline
  // record, not inline.
  // Set a profile back to null to re-capture it after a deliberate behavior change (étape 5).
  //
  // Re-baselined at étape 3 because CMA-ES stopped at a different point of the same basin — both
  // profiles converge ~500× below the acceptable cost, so the optimizer takes the FIRST good-enough
  // candidate, and any millimetre-level change of the landscape moves which one that is. The
  // retained transitionTime shifted by 0.16 s (LEO) and 0.03 s (GEO), inside its own 0.5 s
  // tolerance, and the whole MECO delta follows from it arithmetically:
  //
  //   LEO  Δdate 0.159559 s = Δtransition 0.159559 s;  Δmass 45.865 kg = 0.159559 s × 287.46 kg/s
  //   GEO  Δdate 0.030238 s = Δtransition 0.030238 s;  Δmass  8.692 kg = 0.030238 s × 287.46 kg/s
  //
  // (287.46 kg/s is the upper stage's mass flow: 981 kN / (348 s × g0).) The final orbit — what the
  // mission is actually judged on — did NOT move: perigee within 0.5 m, apogee within 1 m,
  // inclination within 7e-6° on both profiles. The pre-split figures are kept in §3 and §4 of the
  // spec file, and the split's fidelity at FIXED variables (0.001 m) in
  // GravityTurnReplayConsistencyTest.

  // ── RE-RECORDED at MIS-7 P1.a-bis (2026-08-16, seed 42) ──────────────────
  // Correcting the pitch kick's local horizontal basis mirrors the launch heading about the
  // site meridian, and moves the ascent well past these tolerances — 890.733 m of position and
  // 5.781 m/s of velocity at MECO on GravityTurnReplayConsistencyTest, against 10 m and 0.05 m/s.
  // Both profiles were therefore re-captured. The tolerances below are UNTOUCHED: re-recording a
  // measured reference after an assumed behaviour change is legitimate and is documented here;
  // widening a tolerance to make a test pass is the failure spec §9 forbids.
  //
  // What moved, against the 2026-08-03 (étape 3) values:
  //
  //          transitionTime      MECO mass        final perigee        inclination
  //   LEO    308.0116 → 307.1932    +181.6 kg   381 147.8 → 400 314.5     5.30476 → 5.30303
  //   GEO    329.5599 → 329.1242     +93.1 kg  35 784 682.9 → 35 786 247.8  0.000034 → 0.000034
  //
  // GEO barely moved, as it must: the mirror is symmetric about the site meridian, so it changes
  // the node and not the plane, and GEO's inclination is not even to four more decimals. Its final
  // radii shifted 1 565 m, 4.4e-5 in relative terms — inside ORBIT_RELATIVE_TOLERANCE with two
  // orders of magnitude to spare.
  //
  // LEO's PERIGEE MOVED 19.2 km, and that is the number to be careful about. It is a 5 % move on a
  // 0.1 % tolerance, and it is an improvement: 400 314 m against a 400 000 m request, where the old
  // reference sat 18.9 km low. Do NOT read it as MIS-7 having improved the targeting. Both profiles
  // converge ~500x below the acceptable cost (0.000086 here), so CMA-ES returns the FIRST
  // good-enough candidate rather than an optimum, and the basis correction moved the landscape
  // enough that a different candidate is now first. What the 19.2 km actually measures is the
  // SPREAD of the acceptable set: two candidates the cost function considers equally good are 19 km
  // apart in perigee. That is a property of the cost function, it predates MIS-7, and it is worth a
  // look of its own — the retained transitionTime also moved 0.818 s, past its own 0.5 s tolerance,
  // for the same reason.
  // ── RE-RECORDED at PHY-8 / L3 (2026-09-09, seed 42) ─────────────────────
  // The Falcon Heavy's centre core is throttled to 0.81 during the shared phase, so its ascent is
  // five phases instead of three and both profiles fly a different trajectory. Deliberate, so
  // re-recording is the right move and the tolerances below are UNTOUCHED.
  //
  // What moved, against the 2026-08-16 (MIS-7) values:
  //
  //          transitionTime          MECO mass          final perigee       inclination
  //   LEO    307.1932 → 315.0702    +1 908.6 kg   400 314.5 → 400 311.6   5.30303 → 5.30270
  //   GEO    329.1242 → 343.5384    +4 431.0 kg  35 786 247.8 → 35 786 249.2   unchanged
  //
  // The MECO mass is the headline: the throttle buys 1.9 t (LEO) and 4.4 t (GEO) at hand-over, and
  // the final orbits do not move — 2.9 m of perigee on LEO, 1.4 m on GEO, both four orders of
  // magnitude inside ORBIT_RELATIVE_TOLERANCE. Splitting the jettison in two is worth real
  // performance: the vehicle stops carrying 44 t of empty booster through the last 30 s of
  // first-stage flight, and pays for it with a lower lift-off thrust it can afford.
  //
  // optimizeSeconds went 7.1 → 60.3 and 11.4 → 84.6. It is logged and never asserted (see N3
  // below), and it is one wall-clock reading taken inside a gateTest run rather than a benchmark:
  // do not read a five-phase slowdown factor off it without measuring one.
  // ── RE-RECORDED at PHY-8 / L4 (2026-09-09, seed 42) ─────────────────────
  // The gravity turn's cost function gained a term charging how far below its own apogee a
  // candidate hands over. It exists for the split
  // Ariane 64, which handed over 138 km below its apogee where these two profiles hand over 0.15
  // km below theirs — the term is four orders of magnitude below the acceptable cost here. It is
  // not zero, though, and this optimizer returns the first good-enough candidate rather than an
  // optimum, so which candidate that is moved:
  //
  //          transitionTime            MECO mass          final perigee
  //   LEO    315.0702 → 314.8657      +58.8 kg      400 311.6 → 400 311.8 m
  //   GEO    343.5384 → 343.3690      +48.7 kg      unchanged to the decimetre
  //
  // Both shifts are inside TRANSITION_TIME_TOLERANCE_S, and both mass deltas are the shift times
  // the upper stage's 287.46 kg/s to the gram: 0.2046 x 287.46 = 58.8, 0.1694 x 287.46 = 48.7.
  // That is the case this fixture's own javadoc says calls for a re-baseline rather than an
  // investigation. The tolerances below are UNTOUCHED.
  // ── RE-RECORDED when the Falcon Heavy began to throttle (2026-12-26, seed 42) ──
  // It flies at 70 % of its thrust from 30 s to 82 s after lift-off, while the air is at its
  // thickest, and holds 6 g until its core burns out. Both profiles fly this launcher, so both
  // ascents changed on purpose. The tolerances below are UNTOUCHED.
  //
  //          transitionTime            MECO mass          final perigee
  //   LEO    314.4485 → 336.8145      -794.1 kg      399 775.4 → 399 655.9 m
  //   GEO    341.7702 → 364.9014    -1 790.5 kg   35 786 252.1 → 35 786 316.2 m
  //
  // The mass is what the reduction costs: the vehicle climbs for longer against its own weight. The
  // orbits hold: 120 m of perigee on LEO and 64 m on GEO, inside ORBIT_RELATIVE_TOLERANCE.
  // ── RE-RECORDED when the ascent got its own search (2026-12-27) ─────────
  // The ascent is no longer searched by CMA-ES on the shape of its hand-off, but by a short descent
  // on the propellant the upper stage keeps once in orbit. It hands over lower and lets the
  // transfer
  // climb, so both ascents changed on purpose. The tolerances below are UNTOUCHED.
  //
  //          transitionTime            MECO mass          final perigee
  //   LEO    336.8145 → 127.0030   +60 311.2 kg      399 655.9 → 399 789.8 m
  //   GEO    364.9014 → 296.8565   +19 559.8 kg   35 786 316.2 → 35 786 249.8 m
  //
  // The mass is that of a hand-off that comes earlier, not a saving. The orbits hold: 134 m of
  // perigee on LEO and 66 m on GEO, inside ORBIT_RELATIVE_TOLERANCE.
  // ── RE-RECORDED when the reduction went from 70 to 78 % (2026-12-27) ────
  // Held back less while the air is at its thickest, the Falcon Heavy is past its peak of dynamic
  // pressure when its thrust comes back. Both ascents changed on purpose. The tolerances below are
  // UNTOUCHED.
  //
  //          transitionTime            MECO mass          final perigee
  //   LEO    127.0030 → 101.4918    +5 954.0 kg      399 789.8 → 400 121.4 m
  //   GEO    296.8565 → 283.1009    +2 850.3 kg   35 786 249.8 → 35 786 249.2 m
  //
  // The mass is again that of an earlier hand-off. The orbits hold: 332 m of perigee on LEO and
  // 0.6 m on GEO, inside ORBIT_RELATIVE_TOLERANCE.
  // ── RE-RECORDED on the published engine of the Falcon Heavy (2026-12-28) ─
  // 311 s and 8 227 kN a core in vacuum, the air pushing back on the nozzles, in place of a mean
  // engine of 298 s and 7 600 kN; and 76 % of that thrust in the dense air. Both ascents changed on
  // purpose. The tolerances below are UNTOUCHED.
  //
  //          transitionTime            MECO mass          final perigee
  //   LEO    101.4918 → 173.8373   -21 231.5 kg      400 121.4 → 399 807.3 m
  //   GEO    283.1009 → 240.0865   +11 101.6 kg   35 786 249.2 → 35 786 248.1 m
  //
  // The mass is that of a hand-off at another moment. The search is judged on what the upper stage
  // keeps, and it keeps more on both: 490 kg on LEO, 2 269 kg on GEO. The perigees hold, 314 m on
  // LEO and 1 m on GEO; the apogee of LEO moves by 643 m.
  // ── RE-RECORDED when the thrust began to hold its angle (2026-12-28) ────
  // The thrust turns until the boosters are empty, then keeps the angle it has reached, which the
  // search chooses too. Both ascents changed on purpose. The tolerances below are UNTOUCHED.
  //
  //          transitionTime            MECO mass          final perigee
  //   LEO    173.8373 → 277.9417   -29 925.3 kg      399 807.3 → 399 684.2 m
  //   GEO    240.0865 → 344.2030   -29 928.8 kg   35 786 248.1 → 35 786 311.5 m
  //
  // The mass is that of a hand-off that comes 104 s later. The upper stage keeps more on both:
  // 6 305 kg on LEO, 1 437 kg on GEO. The perigees hold, 123 m on LEO and 63 m on GEO.
  // ── RE-RECORDED when the Falcon Heavy began to carry its fairing (2026-12-29) ──
  // 1.7 t, dropped with the core. Both ascents changed on purpose. The tolerances below are
  // UNTOUCHED.
  //
  //          transitionTime            MECO mass          final perigee
  //   LEO    277.9417 → 314.8909   -10 675.9 kg      399 684.2 → 399 619.2 m
  //   GEO    344.2030 → 331.6847    +3 563.7 kg   35 786 311.5 → 35 786 255.1 m
  //
  // The perigees hold, 65 m on LEO and 56 m on GEO. On GEO the upper stage is released with 439 kg
  // more. On LEO it ends 4 462 kg lighter, and the fairing only explains 281 of them: the former
  // variables still fly, within every limit, and keep 4.2 t more than the ascent the search settles
  // on. It is a miss of the search on this vehicle, whose core and boosters leave half empty as no
  // mission's do; the twenty-one missions flown with full tanks on the same day show none.
  // ── RE-RECORDED when the core and the boosters each got their own thrust (2026-12-29) ──
  // The core of the Falcon Heavy goes down to 51 % from 15 s on, its boosters to 70 % while the air
  // is at its thickest. Both ascents changed on purpose. The tolerances below are UNTOUCHED.
  //
  //          transitionTime            MECO mass          final perigee
  //   LEO    314.8909 → 340.8475    -3 475.2 kg      399 619.2 → 399 656.0 m
  //   GEO    331.6847 → 375.3010    -2 737.2 kg   35 786 255.1 → 35 786 311.9 m
  //
  // The mass is that of a hand-off that comes later. The perigees hold, 37 m on LEO and 57 m on
  // GEO.
  // The LEO ends 6 150 kg heavier, and 1.5 t above what its variables of 277.9417 s keep on this
  // vehicle: that miss of the search is gone. On GEO the upper stage is released with 401 kg less,
  // and there the search misses: ascents with a smaller exponent and a smaller hold stay within
  // every limit and keep up to 1.6 t more.
  private static final Baseline LEO_400_BASELINE =
      new Baseline(
          340.847490,
          new MecoState(
              347.847490,
              38795.211,
              new Vector3D(-2996355.916941, -5732969.083462, 577204.066086),
              new Vector3D(6981.208371, -3654.964888, -197.467413)),
          new MecoState(
              347.847490,
              38795.211,
              new Vector3D(-2996355.916941, -5732969.083462, 577204.066086),
              new Vector3D(6981.208371, -3654.964888, -197.467413)),
          new OrbitShape(399656.0, 419219.9, 5.307671),
          5.6);

  private static final Baseline GEO_BASELINE =
      new Baseline(
          375.301019,
          new MecoState(
              382.301019,
              72500.953,
              new Vector3D(-2981858.977543, -5733448.626313, 575955.802928),
              new Vector3D(6736.527708, -3966.670117, -162.601336)),
          new MecoState(
              382.301019,
              72500.953,
              new Vector3D(-2981858.977543, -5733448.626313, 575955.802928),
              new Vector3D(6736.527708, -3966.670117, -162.601336)),
          new OrbitShape(35786311.9, 35791266.7, 0.000034),
          3.9);

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
  }

  @Test
  void leo400Baseline() {
    EarthOrbitMission mission =
        new EarthOrbitMission(
            "Falcon Heavy",
            new LaunchConfiguration(
                Launchers.FALCON_HEAVY,
                new double[] {400_000, 200_000, 100_000},
                Spacecraft.LEGACY),
            400_000);
    Snapshot snapshot = capture("leo-400", mission);
    compare(LEO_400_BASELINE, snapshot);
  }

  @Test
  void geoBaseline() {
    GEOMission mission = new GEOMission("GTO mission", 400_000, 35_786_000);
    Snapshot snapshot = capture("geo", mission);
    compare(GEO_BASELINE, snapshot);
  }

  /** Flies one mission at the fixed seed and reads every N2 quantity off the result. */
  private Snapshot capture(String profile, Mission mission) {
    SpacecraftState initialState = mission.getInitialState(epoch());
    mission.setCurrentState(initialState);

    long startNanos = System.nanoTime();
    MissionComputeResult result = new MissionOptimizer(mission).optimize();
    double optimizeSeconds = (System.nanoTime() - startNanos) / 1.0e9;

    MissionEphemeris ephemeris = result.ephemeris();
    OptimizationResult gt =
        result
            .optimizerResult()
            .findFor(GRAVITY_TURN_KEY)
            .orElseThrow(() -> new AssertionError("no result for stage " + GRAVITY_TURN_KEY));

    AbsoluteDate launchDate = ephemeris.firstPoint().time();
    MecoState mecoOptimize = mecoOf(gt.bestState(), launchDate);
    MecoState mecoEphemeris = mecoFromEphemeris(ephemeris, launchDate);

    MissionEphemerisPoint last = ephemeris.lastPoint();
    KeplerianOrbit finalOrbit =
        new KeplerianOrbit(
            new PVCoordinates(last.position(), last.velocity()),
            OrekitService.get().gcrf(),
            last.time(),
            Constants.WGS84_EARTH_MU);
    double semiMajorAxis = finalOrbit.getA();
    double eccentricity = finalOrbit.getE();
    double earthRadius = Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
    OrbitShape shape =
        new OrbitShape(
            semiMajorAxis * (1.0 - eccentricity) - earthRadius,
            semiMajorAxis * (1.0 + eccentricity) - earthRadius,
            FastMath.toDegrees(finalOrbit.getI()));

    double[] variables = gt.bestVariables();
    Snapshot snapshot =
        new Snapshot(
            profile,
            variables[0],
            variables[1],
            variables[2],
            gt.bestCost(),
            gt.evaluations(),
            mecoOptimize,
            mecoEphemeris,
            shape,
            last.mass(),
            result.performanceReport().totalDeltaV(),
            ephemeris.size(),
            ephemeris.isComplete(),
            optimizeSeconds);

    String report = format(snapshot, result);
    logger.info("N2 baseline snapshot [{}]:\n{}", profile, report);
    write(profile, report);
    return snapshot;
  }

  /** The MECO as the ephemeris sees it: the last sample of the last ascent phase. */
  private static MecoState mecoFromEphemeris(MissionEphemeris ephemeris, AbsoluteDate launchDate) {
    MissionEphemerisPoint meco = null;
    for (MissionEphemerisPoint point : ephemeris.allPoints()) {
      if (point.stageName().startsWith(ASCENT_PHASE_PREFIX)) {
        meco = point;
      }
    }
    Assertions.assertNotNull(meco, "no ephemeris point belongs to an ascent phase");
    return new MecoState(
        meco.time().durationFrom(launchDate), meco.mass(), meco.position(), meco.velocity());
  }

  private static MecoState mecoOf(SpacecraftState state, AbsoluteDate launchDate) {
    return new MecoState(
        state.getDate().durationFrom(launchDate),
        state.getMass(),
        state.getPosition(),
        state.getPVCoordinates().getVelocity());
  }

  /**
   * Compares a fresh snapshot to the recorded baseline at the §7.1 tolerances. When no baseline has
   * been recorded yet the run is a capture only: the report above is the material to record.
   */
  private static void compare(Baseline reference, Snapshot got) {
    if (RECORD_BASELINE) {
      logger.info("recordBaseline [{}] =\n{}", got.profile(), asBaselineLiteral(got));
      return;
    }
    if (reference == null) {
      logger.warn(
          "No N2 baseline recorded for profile '{}' — capture-only run, nothing compared",
          got.profile());
      return;
    }
    assertMeco(
        "optimize-pass MECO",
        reference.mecoOptimize(),
        reference.transitionTime(),
        got.mecoOptimize(),
        got.transitionTime());
    assertMeco(
        "ephemeris-pass MECO",
        reference.mecoEphemeris(),
        reference.transitionTime(),
        got.mecoEphemeris(),
        got.transitionTime());

    assertRelative(
        "final perigee altitude",
        reference.finalOrbit().perigeeAltitude(),
        got.finalOrbit().perigeeAltitude());
    assertRelative(
        "final apogee altitude",
        reference.finalOrbit().apogeeAltitude(),
        got.finalOrbit().apogeeAltitude());
    Assertions.assertEquals(
        reference.finalOrbit().inclinationDeg(),
        got.finalOrbit().inclinationDeg(),
        INCLINATION_TOLERANCE_DEG,
        "final inclination moved beyond the N2 tolerance");

    Assertions.assertEquals(
        reference.transitionTime(),
        got.transitionTime(),
        TRANSITION_TIME_TOLERANCE_S,
        "the retained transitionTime moved beyond the N2 tolerance");

    // N3 is watched, not enforced: wall-clock timings vary too much across machines to assert on.
    logger.info(
        "N3 [{}]: optimization took {} s (baseline {} s, ratio {})",
        got.profile(),
        fmt(got.optimizeSeconds(), 1),
        fmt(reference.optimizeSeconds(), 1),
        fmt(got.optimizeSeconds() / reference.optimizeSeconds(), 2));
  }

  /**
   * Compares one MECO state to its reference.
   *
   * <p><b>The MECO date is not pinned directly, and must not be.</b> It is {@code launch date +
   * vertical ascent duration + transitionTime}, and {@code transitionTime} is a search variable
   * this very method's caller allows to move by {@link #TRANSITION_TIME_TOLERANCE_S}. Demanding 1
   * ms on the date is therefore demanding 1 ms on the variable — the two criteria of §7.1 cannot
   * both hold. Measured at étape 3: the MECO date moved by 0.159559 s on LEO and 0.030238 s on GEO,
   * and the retained {@code transitionTime} moved by <em>exactly</em> those amounts.
   *
   * <p>What is pinned instead is the part the split could actually break: that the ascent still
   * ends at the MECO it was <em>asked</em> for, i.e. that {@code MECO date − transitionTime} is
   * still the vertical ascent duration. That invariant is immune to wherever the search stops.
   *
   * <p>Mass, position and velocity are compared absolutely, so they only mean something while the
   * retained variables barely moved — a longer turn burns longer and travels further, at no fault
   * of the migration. The failure messages therefore state how much of the gap the variable shift
   * accounts for: a gap fully explained by it calls for a re-baseline, not an investigation. The
   * split's own fidelity is held elsewhere, at <em>fixed</em> variables, by {@code
   * GravityTurnReplayConsistencyTest#threePhaseAscent_reproducesThePreSplitBaseline} — 0.001 m.
   */
  private static void assertMeco(
      String label,
      MecoState reference,
      double referenceTransitionTime,
      MecoState got,
      double gotTransitionTime) {
    double shift = gotTransitionTime - referenceTransitionTime;
    String shiftNote = String.format(Locale.ROOT, " [transitionTime moved %+.6f s]", shift);

    Assertions.assertEquals(
        reference.timeSinceLaunch() - referenceTransitionTime,
        got.timeSinceLaunch() - gotTransitionTime,
        MECO_DATE_TOLERANCE_S,
        label + ": the ascent no longer ends at the MECO it was asked for (date − transitionTime)");

    Assertions.assertEquals(
        reference.mass(),
        got.mass(),
        MECO_MASS_TOLERANCE_KG,
        label + ": mass moved beyond 1 kg" + shiftNote);

    double deltaPosition = Vector3D.distance(reference.position(), got.position());
    double alongTrack = FastMath.abs(shift) * got.velocity().getNorm();
    Assertions.assertTrue(
        deltaPosition < MECO_POSITION_TOLERANCE_M,
        () ->
            String.format(
                Locale.ROOT,
                "%s: Δpos %.3f m exceeds 10 m%s, worth %.1f m of along-track travel",
                label,
                deltaPosition,
                shiftNote,
                alongTrack));

    double deltaVelocity = Vector3D.distance(reference.velocity(), got.velocity());
    Assertions.assertTrue(
        deltaVelocity < MECO_VELOCITY_TOLERANCE_MPS,
        () ->
            String.format(
                Locale.ROOT,
                "%s: Δvelocity %.5f m/s exceeds 0.05 m/s%s",
                label,
                deltaVelocity,
                shiftNote));
  }

  private static void assertRelative(String label, double reference, double got) {
    double relative = FastMath.abs(got - reference) / FastMath.abs(reference);
    Assertions.assertTrue(
        relative < ORBIT_RELATIVE_TOLERANCE,
        () ->
            String.format(
                Locale.ROOT,
                "%s: %.1f m vs baseline %.1f m — relative gap %.4f%% exceeds 0.1%%",
                label,
                got,
                reference,
                100.0 * relative));
  }

  /** Human-readable and paste-ready report of one snapshot. */
  private static String format(Snapshot s, MissionComputeResult result) {
    StringBuilder sb = new StringBuilder();
    sb.append("profile                  : ").append(s.profile()).append('\n');
    sb.append("epoch                    : ").append(epoch()).append('\n');
    sb.append("optimize wall clock (s)  : ").append(fmt(s.optimizeSeconds(), 1)).append('\n');
    sb.append("ephemeris points         : ")
        .append(s.ephemerisPoints())
        .append(" (complete=")
        .append(s.complete())
        .append(")\n");
    sb.append("search transitionTime (s): ").append(fmt(s.transitionTime(), 6)).append('\n');
    sb.append("search exponent          : ").append(fmt(s.exponent(), 6)).append('\n');
    sb.append("search hold              : ").append(fmt(s.hold(), 6)).append('\n');
    sb.append("search cost / evaluations: ")
        .append(fmt(s.gravityTurnCost(), 6))
        .append(" / ")
        .append(s.gravityTurnEvaluations())
        .append('\n');
    appendMeco(sb, "MECO (optimize pass)", s.mecoOptimize());
    appendMeco(sb, "MECO (ephemeris pass)", s.mecoEphemeris());
    MecoState optimize = s.mecoOptimize();
    MecoState ephemeris = s.mecoEphemeris();
    sb.append("MECO optimize↔ephemeris  : Δpos=")
        .append(fmt(Vector3D.distance(optimize.position(), ephemeris.position()), 3))
        .append(" m, Δvel=")
        .append(fmt(Vector3D.distance(optimize.velocity(), ephemeris.velocity()), 5))
        .append(" m/s, Δmass=")
        .append(fmt(s.mecoOptimize().mass() - s.mecoEphemeris().mass(), 3))
        .append(" kg\n");
    sb.append("final perigee (m)        : ")
        .append(fmt(s.finalOrbit().perigeeAltitude(), 1))
        .append('\n');
    sb.append("final apogee (m)         : ")
        .append(fmt(s.finalOrbit().apogeeAltitude(), 1))
        .append('\n');
    sb.append("final inclination (deg)  : ")
        .append(fmt(s.finalOrbit().inclinationDeg(), 6))
        .append('\n');
    sb.append("final mass (kg)          : ").append(fmt(s.finalMass(), 3)).append('\n');
    sb.append("report total ΔV (m/s)    : ").append(fmt(s.totalDeltaV(), 3)).append('\n');
    for (StagePerformance sp : result.performanceReport().stages()) {
      sb.append("  stage ")
          .append(String.format(Locale.ROOT, "%-22s", "'" + sp.stageName() + "'"))
          .append(" massIn=")
          .append(fmt(sp.massIn(), 1))
          .append(" kg, massOut=")
          .append(fmt(sp.massOut(), 1))
          .append(" kg, propellant=")
          .append(fmt(sp.propellantConsumed(), 1))
          .append(" kg, ΔV=")
          .append(fmt(sp.deltaV(), 1))
          .append(" m/s\n");
    }
    for (StagePropellant sp : result.performanceReport().stagePropellants()) {
      sb.append("  propellant [")
          .append(sp.stageIndex())
          .append("] loaded=")
          .append(fmt(sp.loaded(), 1))
          .append(" kg, consumed=")
          .append(fmt(sp.consumed(), 1))
          .append(" kg, residual=")
          .append(fmt(sp.residual(), 1))
          .append(" kg\n");
    }
    return sb.toString();
  }

  private static void appendMeco(StringBuilder sb, String label, MecoState meco) {
    sb.append(String.format(Locale.ROOT, "%-25s: ", label))
        .append("t+")
        .append(fmt(meco.timeSinceLaunch(), 6))
        .append(" s, mass=")
        .append(fmt(meco.mass(), 3))
        .append(" kg\n")
        .append("      position (m)       : ")
        .append(vector(meco.position()))
        .append('\n')
        .append("      velocity (m/s)     : ")
        .append(vector(meco.velocity()))
        .append('\n');
  }

  private static String vector(Vector3D v) {
    return String.format(Locale.ROOT, "%.6f, %.6f, %.6f", v.getX(), v.getY(), v.getZ());
  }

  private static String fmt(double value, int decimals) {
    return String.format(Locale.ROOT, "%." + decimals + "f", value);
  }

  /**
   * The just-flown snapshot as a pasteable {@link Baseline} literal, at the recorded style's
   * precision.
   */
  private static String asBaselineLiteral(Snapshot s) {
    return "new Baseline(\n"
        + "    "
        + fmt(s.transitionTime(), 6)
        + ",\n    "
        + mecoLiteral(s.mecoOptimize())
        + ",\n    "
        + mecoLiteral(s.mecoEphemeris())
        + ",\n    new OrbitShape("
        + fmt(s.finalOrbit().perigeeAltitude(), 1)
        + ", "
        + fmt(s.finalOrbit().apogeeAltitude(), 1)
        + ", "
        + fmt(s.finalOrbit().inclinationDeg(), 6)
        + "),\n    "
        + fmt(s.optimizeSeconds(), 1)
        + ");";
  }

  private static String mecoLiteral(MecoState m) {
    return "new MecoState("
        + fmt(m.timeSinceLaunch(), 6)
        + ", "
        + fmt(m.mass(), 3)
        + ", new Vector3D("
        + vector(m.position())
        + "), new Vector3D("
        + vector(m.velocity())
        + "))";
  }

  private static void write(String profile, String report) {
    try {
      Path directory = Path.of("build", "baseline");
      Files.createDirectories(directory);
      Path file = directory.resolve(profile + "-n2.txt");
      Files.writeString(file, report, StandardCharsets.UTF_8);
      logger.info("N2 baseline written to {}", file.toAbsolutePath());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The spacecraft state at main-engine cutoff, relative to the launch date. */
  private record MecoState(
      double timeSinceLaunch, double mass, Vector3D position, Vector3D velocity) {}

  /** Shape of the orbit reached at mission end. */
  private record OrbitShape(double perigeeAltitude, double apogeeAltitude, double inclinationDeg) {}

  /** Everything §7.1 asks to record, measured on one run. */
  private record Snapshot(
      String profile,
      double transitionTime,
      double exponent,
      double hold,
      double gravityTurnCost,
      int gravityTurnEvaluations,
      MecoState mecoOptimize,
      MecoState mecoEphemeris,
      OrbitShape finalOrbit,
      double finalMass,
      double totalDeltaV,
      int ephemerisPoints,
      boolean complete,
      double optimizeSeconds) {}

  /** The recorded reference a later run is compared against. */
  private record Baseline(
      double transitionTime,
      MecoState mecoOptimize,
      MecoState mecoEphemeris,
      OrbitShape finalOrbit,
      double optimizeSeconds) {}
}
