package com.smousseur.orbitlab.simulation.mission.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.maneuver.GravityTurnManeuver;
import com.smousseur.orbitlab.simulation.mission.optimizer.OptimizationResult;
import com.smousseur.orbitlab.simulation.mission.runtime.StageChainRunner;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticPlaneTrimAtNodeStage;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.GravityTurnFirstBurnStage;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.GravityTurnSecondBurnStage;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.PayloadModel;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;
import java.util.function.UnaryOperator;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;

/**
 * <b>PHY-4 / L1 — the central-body refactor gate</b>.
 *
 * <p><b>What it guards.</b> L1 turns the central body from a constant read at the bottom of a
 * factory into a datum carried by the stage, across twenty propagator construction sites. It is a
 * pure refactor: not one number may move. This fixture pins the state at each boundary of the
 * stages it flies, so that a drift is localised to a stage rather than merely detected.
 *
 * <p><b>What it pins, exactly.</b> Every stage of four profiles <em>except</em> the vertical
 * ascent, which is flown to produce the gravity-turn entry state and is therefore upstream of the
 * recording. The polar profile pins four of its eight stages, for the reason {@link
 * #polar_hasNotMoved()} gives. Nothing else is excluded.
 *
 * <p><b>Why pinned literals and not an A/B comparison.</b> {@code EarthOrbitNonRegressionTest}
 * compares two code paths inside one run. That form does not transpose here: after the refactor the
 * Earth-hardcoded path no longer exists, so there is no B for the A. This gate must compare across
 * a commit, which means pinning values.
 *
 * <h2>The two passes, and why both are needed</h2>
 *
 * <p>A stage builds propagators in <b>two different places</b>, and flying one does not exercise
 * the other. Pinning a single pass would leave half the lot unguarded, so each profile is flown
 * twice and pinned twice, in constants that never mix.
 *
 * <ul>
 *   <li><b>REPLAY</b> — {@link StageChainRunner#sampling} with a null sampler and a zero trailing
 *       coast. The runner builds one propagator per stage and calls {@code configure()} on it; a
 *       stage's own {@code propagateStandalone} is never reached. This is the ephemeris/replay
 *       pass. {@link StageChainRunner#plain()} would fly the same trajectory but takes no listener,
 *       so it cannot record boundaries at all.
 *   <li><b>STANDALONE</b> — the walk {@code MissionOptimizer} performs: inject the gravity turn's
 *       variables, then advance stage by stage through {@code MissionStage#propagateStandalone},
 *       which is where six of the twelve analytic construction sites live. {@code
 *       AnalyticParkingInsertionStage} is the clearest case — it has exactly one site, and it is in
 *       {@code propagateStandalone}, so the replay pass alone would let L1 rewrite it unguarded.
 *       This is the optimization pass, minus the search.
 * </ul>
 *
 * <p><b>The two passes do not agree, and must not be conflated</b> — which is precisely why spec
 * §5.4 demands that each profile declare its pass. Baseline §5.2 records the divergence on MEO;
 * this gate measures it on GEO as well, and shows the mechanism. {@code CoastingStage} and {@code
 * StageSeparationStage} do not override {@code propagateStandalone}, so it falls back to {@code
 * enter()} and advances no time: in the STANDALONE pass a coast is not flown, and the analytic
 * stage downstream re-plans its own node targeting from the pre-coast state. On GEO the GTO
 * injection lands 2 770 s earlier and half an orbit away. That is a property of the passes, it
 * predates PHY-4, and this gate exists to keep it from moving — not to fix it.
 *
 * <p><b>Fixed variables, never an optimizer output.</b> No search runs here. Only the gravity turn
 * takes variables; the analytic stages plan themselves, deterministically within one pass. {@code
 * AnalyticHohmannTransferStage} and {@code AnalyticParkingInsertionStage} are named as optimizable
 * in their own javadoc but implement no optimizable interface — in the chains flown here the
 * gravity-turn first burn is the only {@code OptimizableMissionStage}, which is why the STANDALONE
 * walk reduces to the non-optimizable branch of {@code MissionOptimizer}.
 *
 * <p><b>One boundary past what the spec describes.</b> Spec §5.6 says the gate stops at the last
 * propulsive stage. The REPLAY pass in fact records the trailing {@code Coasting} too: it
 * configures no end date, so the runner bounds it by its 7 200 s safety net and logs a WARN saying
 * so. That WARN is expected output of this fixture, not a defect. The boundary is deterministic and
 * pinning it is strictly stronger, so it is kept — but it is a coast horizon, not physics, and a
 * future lot that changes the safety net will move it legitimately.
 *
 * <p><b>The fixtures are copied, not shared.</b> {@code MeoMissionTest} and {@code
 * PolarCoverageTest} keep theirs {@code private}, and more importantly a gate must not rest on
 * another test's fixture: a change over there would move the reference over here with nobody seeing
 * it.
 *
 * <p><b>It runs in the {@code gateTest} Gradle task, not in {@code test}.</b> The 62 boundaries are
 * compared at strict {@code double} equality, and they used to move with what the JVM had computed
 * before: Orekit laid the orientation of the Earth on the first date it was asked for. It no longer
 * depends on that ({@code EarthOrientationTest}). {@code gateTest} still forks one JVM per class,
 * against a next cause of the kind, and {@code test} excludes this class. It carried
 * {@code @Disabled("To be run only standalone")} from 2026-08-31 to PHY-8 / L0, which had the same
 * effect and no way to run it.
 */
class CentralBodyBaselineTest {

  private static final Logger logger = LogManager.getLogger(CentralBodyBaselineTest.class);

  /**
   * When {@code -Dorbitlab.recordBaseline=true}, {@link #assertPinned} prints the flown boundaries
   * as pasteable {@code new Boundary(...)} literals instead of asserting, so a legitimate
   * re-baseline regenerates the pinned constants exactly rather than by hand. Off by default: the
   * gate asserts.
   */
  private static final boolean RECORD_BASELINE = Boolean.getBoolean("orbitlab.recordBaseline");

  private static final double LAT = 5.23;
  private static final double LON = -52.77;
  private static final double ALT = 0.0;

  /** Second-burn length the polar fixture freezes, in seconds. */
  private static final double POLAR_BURN2_SECONDS = 250.0;

  /** Pitch exponent the polar fixture freezes. */
  private static final double POLAR_TURN_EXPONENT = 0.32;

  /** Galileo / GPS altitude, as the MEO fixture targets it. */
  private static final double MEO_ALTITUDE = 20_200_000.0;

  /** The constellation inclination the MEO fixture targets, in degrees. */
  private static final double MEO_INCLINATION_DEG = 55.0;

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  /**
   * One stage boundary: what the gate pins.
   *
   * <p>{@code failed} is pinned alongside the state because a boundary can otherwise stay green for
   * the wrong reason. The REPLAY runner swallows a propagation exception and reports the stage's
   * <em>entry</em> state as its final one. For thirty-one of the boundaries here that is caught
   * anyway — the entry state is not the pinned end state — but MEO's plane trim is a clean no-op
   * whose pinned value already <em>is</em> its entry state, so a stage that started throwing would
   * pin identically. The flag closes that. In the STANDALONE pass nothing catches, so it is always
   * {@code false}: there, an exception fails the test outright, which is the wanted behaviour.
   *
   * <p>{@code t} is seconds since the launch date. It costs nothing to pin and catches a stage that
   * reaches the right state at the wrong time — a re-planned coast, above all.
   */
  record Boundary(
      String stage,
      double t,
      double x,
      double y,
      double z,
      double vx,
      double vy,
      double vz,
      double mass,
      boolean failed) {}

  // ════════════════════════════════════════════════════════════════════════
  // The pinned boundaries — measured on be7a320 + this gate, 2026-08-16, and re-measured on the
  // three Falcon Heavy profiles at PHY-8 / L3, which throttles that launcher's core to 0.81 and so
  // splits its ascent into five phases. The MEO profile flies an Ariane 64 and its twenty-two
  // boundaries are byte-identical across that change — which is what makes the re-baseline
  // attributable to the throttle and to nothing else. Forty-two boundaries moved and became
  // fifty-four; twenty-two did not move at all.
  //
  // Forty of the eighty come from a later measurement, made when the analytic stages began to coast
  // at the step of a coast up to their burns: three on LEO 400, eight on GEO and MEO, one on the
  // polar profile, on each pass. They moved by 21 m at most, and the ascents not by a bit.
  //
  // Sixteen of those forty moved once more, by 6 mm at most, when the 400 N motor of the satellite
  // began to burn at that step too: from the circularization on, on each GEO and MEO pass.
  //
  // The fifty-four boundaries of the Falcon Heavy were measured again when that launcher began to
  // reduce its thrust while the air is at its thickest and to hold 6 g until its core burns out.
  // The twenty-six of the Ariane 64, which does neither, did not move by a bit.
  //
  // All eighty were measured again when the orientation of the Earth stopped depending on the first
  // date the process had asked for. They moved by 0.9 m, 1 mm/s and 4 g at most.
  //
  // The fifty-four of the Falcon Heavy were measured again when it began to fly the dense air at
  // 78 % of its thrust where it did at 70: its boosters run dry 4 to 5 s earlier. The variables are
  // kept. The final orbits of the LEO and GEO profiles hold to 0.1 km, and the twenty-six of the
  // Ariane 64 did not move by a bit.
  //
  // The fifty-four of the Falcon Heavy were measured again when it got its published engine, 311 s
  // and 8 227 kN a core in vacuum, and went down to 76 % in the dense air: its boosters run dry 1
  // to 3 s earlier. The variables are kept. The final orbits of the LEO and GEO profiles hold to
  // 0.1 km again, while the polar profile, whose ascent is frozen and never circularized, climbs
  // 1 765 km higher. The twenty-six of the Ariane 64 did not move by a bit.
  //
  // The thirty-eight of the two inclined profiles, MEO and polar, were measured again when the
  // heading began to make up for the Earth's rotation: the climb ends at 54.80° for 55 where it
  // ended at 52.08, and at 90.27° for 90 where it ended at 86.93. The variables are kept, and the
  // final orbit of the MEO holds to 1 km. The forty-two of the two due-east profiles did not move
  // by a bit.
  // ════════════════════════════════════════════════════════════════════════
  //
  // Cross-checked when first recorded against 02-baseline-L0.md §3, which is the control §5.3 of
  // the spec asks for:
  // on the REPLAY pass the LEO-400 MECO sits 0.098 m and the GEO MECO 1.06 m from the figures
  // recorded there, which is the truncation of the six-decimal transitionTime being re-flown and
  // nothing else. The polar masses land on §4 exactly — 39 787.241 kg after the ascent,
  // 29 438.109 kg after the trim.
  //
  // Read the STANDALONE constants against the REPLAY ones only with the class javadoc in hand:
  // past the first coast they are deliberately different trajectories, not a discrepancy.

  private static final List<Boundary> LEO_400_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              90.45730093500987,
              -4137127.558280061,
              -4860013.522530418,
              590812.9597696085,
              2731.88898524613,
              -3003.884547120068,
              29.487939557149392,
              208150.00000000003,
              false),
          new Boundary(
              "Booster separation",
              90.45830093500987,
              -4137124.82638794,
              -4860016.526411281,
              590812.9892570988,
              2731.8952567829706,
              -3003.8771797007958,
              29.48704096155372,
              164150.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              104.81261554464034,
              -4093667.525460191,
              -4906656.34209784,
              591204.462437334,
              3341.4082850845075,
              -3509.5909178343322,
              24.910614454520445,
              126150.00000000004,
              false),
          new Boundary(
              "S1 separation",
              106.81261554464034,
              -4086972.3508743932,
              -4913660.696469842,
              591252.4920110356,
              3353.761874843966,
              -3494.761196496259,
              23.11908877789325,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              314.193166,
              -3073170.950769953,
              -5640000.370391306,
              575878.3025222779,
              6789.786775374462,
              -3591.975712345156,
              -189.17555090045857,
              44537.81829527131,
              false),
          new Boundary(
              "Transfert",
              3003.840968183111,
              3118692.3443409377,
              5987796.029484358,
              -601563.1643301763,
              -6791.262517811639,
              3556.475079087591,
              192.42192800788882,
              39674.92907259978,
              false),
          new Boundary(
              "Trim",
              8553.817674488702,
              3034249.456102133,
              6031705.490315062,
              -597611.6822971482,
              -6844.4053698210355,
              3463.602994759374,
              208.1727304230369,
              39611.05018271378,
              false),
          new Boundary(
              "Coasting",
              15753.817674488702,
              -6669015.94883887,
              1154749.4870539936,
              356916.57888712594,
              -1274.7763275049288,
              -7545.47581754501,
              582.080565521132,
              39611.05018271378,
              false));

  private static final List<Boundary> LEO_400_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              90.45730093500987,
              -4137127.558280061,
              -4860013.522530418,
              590812.9597696085,
              2731.88898524613,
              -3003.884547120068,
              29.487939557149392,
              208150.00000000003,
              false),
          new Boundary(
              "Booster separation",
              90.45730093500987,
              -4137127.558280061,
              -4860013.522530418,
              590812.9597696085,
              2731.88898524613,
              -3003.884547120068,
              29.487939557149392,
              164150.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              104.81261554464034,
              -4093667.5254601375,
              -4906656.342097911,
              591204.4624373349,
              3341.40828508436,
              -3509.5909178344577,
              24.91061445453824,
              126150.0,
              false),
          new Boundary(
              "S1 separation",
              104.81261554464034,
              -4093667.5254601375,
              -4906656.342097911,
              591204.4624373349,
              3341.40828508436,
              -3509.5909178344577,
              24.91061445453824,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              314.193166,
              -3073170.950770808,
              -5640000.370391552,
              575878.3025223484,
              6789.786775373862,
              -3591.9757123463637,
              -189.17555090034,
              44537.818295271325,
              false),
          new Boundary(
              "Transfert",
              3003.8409681832386,
              3118692.3443420352,
              5987796.029483796,
              -601563.1643302077,
              -6791.262517810983,
              3556.4750790888215,
              192.4219280077666,
              39674.929072611296,
              false),
          new Boundary(
              "Trim",
              8553.817674489197,
              3034249.456100751,
              6031705.490315849,
              -597611.6822971122,
              -6844.405369822954,
              3463.602994758396,
              208.17273042322932,
              39611.05018270948,
              false),
          new Boundary(
              "Coasting",
              8553.817674489197,
              3034249.456100751,
              6031705.490315849,
              -597611.6822971122,
              -6844.405369822954,
              3463.602994758396,
              208.17273042322932,
              39611.05018270948,
              false));

  private static final List<Boundary> GEO_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              167.78191131585413,
              -4011659.7538413084,
              -4959092.432589871,
              589484.3256465651,
              3682.2036092034514,
              -3514.5408014680534,
              2.551143989585182,
              259590.0026926317,
              false),
          new Boundary(
              "Booster separation",
              167.7829113158541,
              -4011656.071634653,
              -4959095.947126906,
              589484.3281972599,
              3682.209701931722,
              -3514.533269802723,
              2.550245744982114,
              215590.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              196.74122138987238,
              -3890465.198634035,
              -5071587.426008875,
              589352.5624506972,
              4766.185764918594,
              -4320.115378929325,
              -12.230869608047923,
              137500.00000000536,
              false),
          new Boundary(
              "S1 separation",
              198.74122138987238,
              -3880921.0946009117,
              -5080212.3412106475,
              589326.3161462422,
              4777.912517139512,
              -4304.796727332521,
              -14.015276178541374,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              371.90139,
              -2856231.882282498,
              -5800713.177716003,
              572614.4792614679,
              7219.128019156104,
              -4007.6262905511526,
              -189.95648641230017,
              65724.62050688712,
              false),
          new Boundary(
              "Parking",
              6339.734795008393,
              -5233357.379635721,
              -4239271.8870081715,
              619434.5047582862,
              4841.989066901042,
              -5968.47280798714,
              88.95204583660843,
              57762.37122919093,
              false),
          new Boundary(
              "Coasting parking",
              7831.769772685355,
              4877706.958616331,
              -4698991.523868976,
              -1.418811734765768E-10,
              5307.320713090832,
              5499.040731399394,
              -709.5247792837885,
              57762.37122919093,
              false),
          new Boundary(
              "GTO injection",
              10675.362633590616,
              -5308488.942372151,
              4217156.62349897,
              62698.92897939104,
              -6564.218876646697,
              -7575.879063629774,
              929.2358115775654,
              28575.966632320986,
              false),
          new Boundary(
              "S2 separation",
              10677.362633590616,
              -5321603.77249326,
              4201994.077260992,
              64557.23788136981,
              -6550.6065355081155,
              -7586.659998452821,
              929.0723058196481,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              35084.853615216474,
              3.822995056245482E7,
              -1.647011948066495E7,
              -52595.39954982396,
              1015.5248317997156,
              2761.923672731987,
              1.7546395358343827,
              2614.212800462377,
              false),
          new Boundary(
              "Trim",
              102656.84677796114,
              2.847608350104005E7,
              -3.1101890942816786E7,
              -57549.6925768968,
              2267.49714273831,
              2076.1634775137377,
              0.1691156282770771,
              2473.303181066519,
              false),
          new Boundary(
              "Plane trim",
              123661.78304200001,
              3.219187267151969E7,
              2.723082246349889E7,
              0.012197153821261963,
              -1985.7469905317753,
              2347.520607988361,
              2.0826642810334306E-7,
              2469.9889575557427,
              false),
          new Boundary(
              "Coasting",
              130861.78304200001,
              1.4206291768574849E7,
              3.969919301983406E7,
              -0.6676877764110601,
              -2894.9475102409324,
              1035.9874341778223,
              -1.6299218847209244E-4,
              2469.9889575557427,
              false));

  private static final List<Boundary> GEO_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              167.78191131585413,
              -4011659.7538413084,
              -4959092.432589871,
              589484.3256465651,
              3682.2036092034514,
              -3514.5408014680534,
              2.551143989585182,
              259590.0026926317,
              false),
          new Boundary(
              "Booster separation",
              167.78191131585413,
              -4011659.7538413084,
              -4959092.432589871,
              589484.3256465651,
              3682.2036092034514,
              -3514.5408014680534,
              2.551143989585182,
              215590.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              196.74122138987238,
              -3890465.1986341304,
              -5071587.426008772,
              589352.5624506966,
              4766.185764918844,
              -4320.115378929118,
              -12.230869608077704,
              137500.0000000053,
              false),
          new Boundary(
              "S1 separation",
              196.74122138987238,
              -3890465.1986341304,
              -5071587.426008772,
              589352.5624506966,
              4766.185764918844,
              -4320.115378929118,
              -12.230869608077704,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              371.90139,
              -2856231.882282507,
              -5800713.177715862,
              572614.479261459,
              7219.128019156161,
              -4007.626290550966,
              -189.95648641231466,
              65724.62050688715,
              false),
          new Boundary(
              "Parking",
              6339.734795008011,
              -5233357.379637126,
              -4239271.886978532,
              619434.5047579854,
              4841.98906700855,
              -5968.4728079854285,
              88.95204582743465,
              57762.37122916661,
              false),
          new Boundary(
              "Coasting parking",
              6339.734795008011,
              -5233357.379637126,
              -4239271.886978532,
              619434.5047579854,
              4841.98906700855,
              -5968.4728079854285,
              88.95204582743465,
              57762.37122916661,
              false),
          new Boundary(
              "GTO injection",
              7906.179305713196,
              5331362.4493574975,
              -4198484.021246899,
              -62685.00375593749,
              6527.781579610949,
              7600.240453005914,
              -928.6187580012029,
              28568.41605316159,
              false),
          new Boundary(
              "S2 separation",
              7906.179305713196,
              5331362.4493574975,
              -4198484.021246899,
              -62685.00375593749,
              6527.781579610949,
              7600.240453005914,
              -928.6187580012029,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              32317.59575649533,
              -3.830158817522024E7,
              1.6304735008167326E7,
              52626.39781367003,
              -1003.7412753713255,
              -2766.3010337633204,
              -1.7549574497740972,
              2614.6766806756987,
              false),
          new Boundary(
              "Trim",
              99899.36022217864,
              -2.8613944340081617E7,
              3.097513582894781E7,
              57584.90229892341,
              -2258.2535494594918,
              -2086.2123205130088,
              -0.16912571638526464,
              2473.844093194398,
              false),
          new Boundary(
              "Plane trim",
              120904.66756394546,
              -3.2069907848693576E7,
              -2.737435737327233E7,
              -0.012231504738352328,
              1996.213887255252,
              -2338.6265160134094,
              -1.9686731419536186E-7,
              2470.5270420982847,
              false),
          new Boundary(
              "Coasting",
              120904.66756394546,
              -3.2069907848693576E7,
              -2.737435737327233E7,
              -0.012231504738352328,
              1996.213887255252,
              -2338.6265160134094,
              -1.9686731419536186E-7,
              2470.5270420982847,
              false));

  private static final List<Boundary> MEO_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              140.02193684809941,
              -4187651.3549166895,
              -4887655.234259195,
              733269.4783282514,
              837.5024911902266,
              -2005.2797968892269,
              2457.2233863332954,
              208598.67735321663,
              false),
          new Boundary(
              "Booster separation",
              140.0229368480994,
              -4187650.5174111235,
              -4887657.2395354025,
              733271.9355510976,
              837.5086405785507,
              -2005.272619543137,
              2457.2223060835345,
              160591.8619139349,
              false),
          new Boundary(
              "Gravity turn (core)",
              468.6268732448901,
              -3381118.129137304,
              -5399146.86845686,
              1978541.4148092358,
              4665.505727086015,
              -1006.3186020082643,
              5689.564937283048,
              54003.53938933712,
              false),
          new Boundary(
              "S1 separation",
              473.6268732448901,
              -3357733.934106405,
              -5404087.740566039,
              2006955.7468399515,
              4688.144883147891,
              -970.0266634183142,
              5676.1366891054895,
              31003.539389337115,
              false),
          new Boundary(
              "Gravity turn (S2)",
              504.913955,
              -3207118.144233634,
              -5431137.872246888,
              2185446.4423915637,
              4940.391038531735,
              -757.7724186793887,
              5732.976792614564,
              29746.96904685945,
              false),
          new Boundary(
              "Parking",
              3264.7909437789313,
              3444937.2258186303,
              5472363.7813454345,
              -2010254.1951350225,
              -4949.330580788005,
              834.4442096248906,
              -5807.681750612549,
              28572.945335747554,
              false),
          new Boundary(
              "Coasting parking",
              5656.892445908456,
              -4764230.415005518,
              -4762546.553708479,
              1.8335413187742233E-9,
              3066.372906742149,
              -3223.1951269325664,
              6305.626587641969,
              28572.945335747554,
              false),
          new Boundary(
              "GTO injection",
              8681.599729341258,
              3991812.690004231,
              5409773.654523422,
              -1447486.7956904627,
              -4958.334860243321,
              2764.6884322817796,
              -7735.982436228213,
              18011.53849150112,
              false),
          new Boundary(
              "S2 separation",
              8686.599729341258,
              3966959.967969916,
              5423514.125015884,
              -1486144.2659770877,
              -4982.720194943841,
              2731.4971292039136,
              -7726.969186649642,
              3241.135805750434,
              false),
          new Boundary(
              "Circularization",
              48487.6397271888,
              -1.4392676402100164E7,
              -2.1161939816943694E7,
              7000614.247294551,
              2369.4829848752347,
              -594.1998042326877,
              2984.6313485367205,
              2070.613343849428,
              false),
          new Boundary(
              "Trim",
              87110.60722590251,
              -2.075409156743152E7,
              -1.5929444187867835E7,
              -4689496.118235596,
              933.5476481122217,
              -2128.304828753035,
              3097.93425176207,
              2055.6605556292757,
              false),
          new Boundary(
              "Plane trim",
              87110.60722590251,
              -2.075409156743152E7,
              -1.5929444187867835E7,
              -4689496.118235596,
              933.5476481122217,
              -2128.304828753035,
              3097.93425176207,
              2055.6605556292757,
              false),
          new Boundary(
              "Coasting",
              94310.60722590251,
              -4788981.533097143,
              -2.060311919768646E7,
              1.6095902075351998E7,
              3086.7866593305425,
              951.2390898070412,
              2136.285376458781,
              2055.6605556292757,
              false));

  private static final List<Boundary> MEO_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              140.02193684809941,
              -4187651.3549166895,
              -4887655.234259195,
              733269.4783282514,
              837.5024911902266,
              -2005.2797968892269,
              2457.2233863332954,
              208598.67735321663,
              false),
          new Boundary(
              "Booster separation",
              140.02193684809941,
              -4187651.3549166895,
              -4887655.234259195,
              733269.4783282514,
              837.5024911902266,
              -2005.2797968892269,
              2457.2233863332954,
              160591.8619139349,
              false),
          new Boundary(
              "Gravity turn (core)",
              468.6268732448901,
              -3381118.1291373037,
              -5399146.868456865,
              1978541.414809236,
              4665.505727086018,
              -1006.3186020082621,
              5689.5649372830485,
              54003.53938933713,
              false),
          new Boundary(
              "S1 separation",
              468.6268732448901,
              -3381118.1291373037,
              -5399146.868456865,
              1978541.414809236,
              4665.505727086018,
              -1006.3186020082621,
              5689.5649372830485,
              31003.539389337115,
              false),
          new Boundary(
              "Gravity turn (S2)",
              504.913955,
              -3207118.1442336324,
              -5431137.87224689,
              2185446.442391563,
              4940.391038531738,
              -757.7724186793854,
              5732.976792614563,
              29746.96904685945,
              false),
          new Boundary(
              "Parking",
              3264.790943778932,
              3444937.2258186666,
              5472363.781345449,
              -2010254.1951349906,
              -4949.330580787969,
              834.4442096249219,
              -5807.681750612551,
              28572.945335747558,
              false),
          new Boundary(
              "Coasting parking",
              3264.790943778932,
              3444937.2258186666,
              5472363.781345449,
              -2010254.1951349906,
              -4949.330580787969,
              834.4442096249219,
              -5807.681750612551,
              28572.945335747558,
              false),
          new Boundary(
              "GTO injection",
              5853.911432141281,
              -3951104.075343439,
              -5373249.577167833,
              1427387.0963217588,
              4978.630938453522,
              -2779.6715382413486,
              7777.167538534274,
              18213.100157112563,
              false),
          new Boundary(
              "S2 separation",
              5853.911432141281,
              -3951104.075343439,
              -5373249.577167833,
              1427387.0963217588,
              4978.630938453522,
              -2779.6715382413486,
              7777.167538534274,
              3241.135805750434,
              false),
          new Boundary(
              "Circularization",
              45580.73116116225,
              1.4355515217703234E7,
              2.119358220922206E7,
              -6978368.725642951,
              -2368.48031383699,
              590.0785909759203,
              -2984.0589881472074,
              2066.249890135451,
              false),
          new Boundary(
              "Trim",
              84244.36885565631,
              2.0624791784682207E7,
              1.6178671626477912E7,
              4401701.51281136,
              -979.688411058271,
              2094.1913631712705,
              -3106.832130787568,
              2050.1339412394746,
              false),
          new Boundary(
              "Plane trim",
              84244.36885565631,
              2.0624791784682207E7,
              1.6178671626477912E7,
              4401701.51281136,
              -979.688411058271,
              2094.1913631712705,
              -3106.832130787568,
              2050.1339412394746,
              false),
          new Boundary(
              "Coasting",
              84244.36885565631,
              2.0624791784682207E7,
              1.6178671626477912E7,
              4401701.51281136,
              -979.688411058271,
              2094.1913631712705,
              -3106.832130787568,
              2050.1339412394746,
              false));

  private static final List<Boundary> POLAR_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              168.0484944674448,
              -4234473.176230521,
              -4811243.0622176705,
              806846.9047347122,
              -342.7007738131846,
              -724.1292388363203,
              4235.722536580872,
              255740.0000000001,
              false),
          new Boundary(
              "Booster separation",
              168.0494944674448,
              -4234473.51892816,
              -4811243.786343347,
              806851.1404566495,
              -342.69450351366635,
              -724.1221144275603,
              4235.721337944836,
              211740.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              197.05258115177696,
              -4245124.627369613,
              -4831520.198753884,
              947564.7279485002,
              -397.21482822342034,
              -671.4300191566414,
              5573.116729396283,
              133650.00000000006,
              false),
          new Boundary(
              "S1 separation",
              199.05258115177696,
              -4245906.727806193,
              -4832849.026018258,
              958708.189964124,
              -384.8882084053439,
              -657.3999927746861,
              5570.340549485301,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              449.04858115177694,
              -4155331.629690637,
              -4753912.985759693,
              2649277.900833013,
              1315.1798458943997,
              1569.9728700583003,
              8406.850881038112,
              39787.81622850225,
              false),
          new Boundary(
              "Plane trim",
              5372.3392991126175,
              8186472.368354726,
              9402793.137311533,
              -52380.465497405436,
              -18.660004092079014,
              -21.432377369243156,
              -4729.114501347201,
              33418.61506762607,
              false));

  private static final List<Boundary> POLAR_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              168.0484944674448,
              -4234473.176230521,
              -4811243.0622176705,
              806846.9047347122,
              -342.7007738131846,
              -724.1292388363203,
              4235.722536580872,
              255740.0000000001,
              false),
          new Boundary(
              "Booster separation",
              168.0484944674448,
              -4234473.176230521,
              -4811243.0622176705,
              806846.9047347122,
              -342.7007738131846,
              -724.1292388363203,
              4235.722536580872,
              211740.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              197.05258115177696,
              -4245124.627369498,
              -4831520.19875382,
              947564.7279477149,
              -397.2148282219645,
              -671.4300191549586,
              5573.116729396684,
              133650.00000000003,
              false),
          new Boundary(
              "S1 separation",
              197.05258115177696,
              -4245124.627369498,
              -4831520.19875382,
              947564.7279477149,
              -397.2148282219645,
              -671.4300191549586,
              5573.116729396684,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              449.04858115177694,
              -4155331.6296903123,
              -4753912.985759416,
              2649277.9008320444,
              1315.179845897027,
              1569.9728700615465,
              8406.850881040904,
              39787.81622850228,
              false),
          new Boundary(
              "Plane trim",
              5372.339299117324,
              8186472.368371301,
              9402793.137330849,
              -52380.4654968378,
              -18.660004091841493,
              -21.43237736897327,
              -4729.114501338806,
              33418.61506768414,
              false));

  // ════════════════════════════════════════════════════════════════════════
  // The four profiles, each flown twice
  // ════════════════════════════════════════════════════════════════════════

  @Test
  void leo400_hasNotMoved() {
    assertPinned("LEO-400 REPLAY", fly(leo400Mission(), 307.193166, 0.127161), LEO_400_REPLAY);
    assertPinned(
        "LEO-400 STANDALONE",
        flyStandalone(leo400Mission(), 307.193166, 0.127161),
        LEO_400_STANDALONE);
  }

  /**
   * <b>The one profile whose variables PHY-8 / L3 had to move</b>, and it was not a choice. At the
   * pre-L3 literals (329.124209 / 0.177424) the throttled ascent hands over a state the analytic
   * chain cannot plan a transfer from: the STANDALONE pass throws "No apogee found within one
   * transfer half-period" at the GTO injection, and a pass that throws cannot be pinned at all.
   *
   * <p>The replacement is measured, not chosen: it is the optimum {@code AscentBaselineN2Test}
   * re-recorded for this very vehicle and target on the same lot. Nothing is read off these numbers
   * — see the class javadoc on what a fingerprint is and is not.
   *
   * <p>They moved a second time, to the same source, when the Falcon Heavy began to throttle down
   * on its way up: 343.538381 / 0.193846 now ends on an arc the parking insertion refuses to plan
   * from.
   */
  @Test
  void geo_hasNotMoved() {
    assertPinned("GEO REPLAY", fly(geoMission(), 364.901390, 0.226871), GEO_REPLAY);
    assertPinned(
        "GEO STANDALONE", flyStandalone(geoMission(), 364.901390, 0.226871), GEO_STANDALONE);
  }

  /**
   * <b>The one profile PHY-8 / L4 had to give new variables</b>, and it was not a choice. This
   * fixture flies the Ariane, and the Ariane 64 that replaces the 62 stages at 479 s where the
   * aggregate staged at 128 — so the frozen 378.663107 now falls <em>below</em> the staging floor
   * and the ascent refuses it outright. The replacement is measured, not chosen: it is the optimum
   * {@code MeoMissionTest} retains for this very profile, which converges 500x below the acceptable
   * cost at 63 % of its box.
   *
   * <p><b>RE-RECORDED again at PHY-8, closing the L3 fallout.</b> The top stage was then sized for
   * the mission, and its sizing had just gained 1 300 m/s of insertion ΔV: 204 lines moved here,
   * none anywhere else in this file, and no boundary gained or lost. A mission leaves with a full
   * top stage today, so {@link #meoSpec()} holds those loads by itself.
   *
   * <p><b>RE-RECORDED a third time, from the circularization on.</b> The satellite used to give it
   * in one burn over 77° of its orbit, and ended the Trim with a dry tank, its perigee short of the
   * target. It now burns at two apogees and keeps 42 kg; the nine boundaries before are untouched.
   *
   * <p><b>RE-RECORDED a fourth time, on the published figures of the Ariane 64.</b> Its boosters
   * follow their thrust curve and are dropped at 140 s where they were at 130, its core burns out
   * at 468.6 s where it did at 480. The two variables are kept: they still lead to the target,
   * within 8 km of 20 200 on both passes, with 50 to 56 kg left to the satellite.
   */
  @Test
  void meo_hasNotMoved() {
    assertPinned("MEO REPLAY", fly(meoMission(), 498.913955, 0.293836), MEO_REPLAY);
    assertPinned(
        "MEO STANDALONE", flyStandalone(meoMission(), 498.913955, 0.293836), MEO_STANDALONE);
  }

  /**
   * The polar profile freezes a <em>second-burn duration</em>, not an absolute transition time: its
   * fixture writes {@code transitionTime = stagingCompleteTime + 250}. The staging time is read off
   * a reference maneuver rebuilt from the same inputs the first burn phase reads, at the mass the
   * vertical ascent actually leaves behind.
   *
   * <p><b>It flies the ascent and the plane trim, and nothing between them</b> — which is what
   * {@code PolarCoverageTest} flew until 2026-08-31, and what {@code 02-baseline-L0.md} §4 records.
   * Its ascent ends on a suborbital arc whose perigee is −131 km, and {@code
   * AnalyticHohmannTransferStage} refuses to plan from it — "No apogee found within one transfer
   * half-period", thrown from {@code configure()}, which the runner does not catch.
   *
   * <p><b>It stays that way now that {@code bugs.md} BUG-6 is closed, and that is a decision.</b>
   * {@code PolarCoverageTest} moved back into envelope on 2026-08-31 and its figures moved with it;
   * this gate did not follow. What it guards is that twenty propagator construction sites still
   * produce the same arithmetic, and a frozen deterministic trajectory does that whether or not it
   * is a flight anyone would fly. Re-pinning would cost a fresh measurement, buy no guard strength,
   * and break the continuity with the L1 reference. The values below are an arithmetic fingerprint:
   * reading a mission cost off them is precisely the mistake BUG-6 records.
   *
   * <p>Its two passes agree to within 4e-8 m, because the chain it flies contains no coast — the
   * one construct the two passes treat differently.
   */
  @Test
  void polar_hasNotMoved() {
    LaunchPlane polar = LaunchPlane.ofDegrees(90.0);
    Mission replay = polarMission(polar);
    assertPinned(
        "POLAR REPLAY",
        fly(
            replay,
            entry ->
                maneuverOf(replay, entry, polar).getStagingCompleteTime() + POLAR_BURN2_SECONDS,
            POLAR_TURN_EXPONENT,
            CentralBodyBaselineTest::ascentThenPlaneTrim),
        POLAR_REPLAY);

    Mission standalone = polarMission(polar);
    assertPinned(
        "POLAR STANDALONE",
        flyStandalone(
            standalone,
            entry ->
                maneuverOf(standalone, entry, polar).getStagingCompleteTime() + POLAR_BURN2_SECONDS,
            POLAR_TURN_EXPONENT,
            CentralBodyBaselineTest::ascentThenPlaneTrim),
        POLAR_STANDALONE);
  }

  /**
   * Asserts every boundary against its pinned value at <b>zero tolerance</b>.
   *
   * <p>Strict equality is achievable and therefore required: the refactor keeps the same constant,
   * the same cached frame instances and the same shared 8×8 gravity model, so the floating-point
   * operations happen in the same order. Spec §5.5 — a site that cannot reach it gets a javadoc
   * naming the cause, never a delta.
   *
   * <p>Whole {@link Boundary} records are compared rather than field by field: the generated {@code
   * equals} is exact {@code double} equality, which is precisely what is wanted, and the message
   * names the pass and the offending stage.
   *
   * @param profile the profile and pass being checked, as it appears in a failure message
   * @param actual the boundaries just flown
   * @param expected the pinned boundaries
   */
  private static void assertPinned(String profile, List<Boundary> actual, List<Boundary> expected) {
    if (RECORD_BASELINE) {
      logger.info("recordBaseline [{}] =\n{}", profile, asLiterals(actual));
      return;
    }
    assertEquals(
        expected.size(), actual.size(), () -> profile + ": the chain gained or lost a stage");
    for (int i = 0; i < expected.size(); i++) {
      int index = i;
      assertEquals(
          expected.get(i),
          actual.get(i),
          () -> profile + ": stage " + index + " '" + expected.get(index).stage() + "' moved");
    }
  }

  /**
   * One {@link Boundary} per line, full round-trip precision, wrapped in a {@code List.of(...)}.
   */
  private static String asLiterals(List<Boundary> boundaries) {
    StringBuilder sb = new StringBuilder("List.of(");
    for (int i = 0; i < boundaries.size(); i++) {
      Boundary b = boundaries.get(i);
      sb.append("\n    new Boundary(\"")
          .append(b.stage())
          .append("\", ")
          .append(b.t())
          .append(", ")
          .append(b.x())
          .append(", ")
          .append(b.y())
          .append(", ")
          .append(b.z())
          .append(", ")
          .append(b.vx())
          .append(", ")
          .append(b.vy())
          .append(", ")
          .append(b.vz())
          .append(", ")
          .append(b.mass())
          .append(", ")
          .append(b.failed())
          .append(i < boundaries.size() - 1 ? ")," : "));");
    }
    return sb.toString();
  }

  // ════════════════════════════════════════════════════════════════════════
  // The missions — rebuilt per pass, never reused
  // ════════════════════════════════════════════════════════════════════════
  //
  // A mission carries mutable state (the current state, the stage's injected plan), so the two
  // passes each get their own. Handing one mission to both would make the second pass depend on
  // where the first left off.

  private static Mission leo400Mission() {
    return new EarthOrbitMission("Falcon Heavy", falconHeavyBaselineLoads(), 400_000.0);
  }

  private static Mission geoMission() {
    return new GEOMission("GTO mission", 400_000.0, 35_786_000.0);
  }

  private static Mission meoMission() {
    return MissionComposer.compose(meoSpec());
  }

  private static Mission polarMission(LaunchPlane plane) {
    return MissionComposer.compose(polarSpec(plane));
  }

  // ════════════════════════════════════════════════════════════════════════
  // The two passes
  // ════════════════════════════════════════════════════════════════════════

  /**
   * REPLAY pass: flies the chain through {@link StageChainRunner} at fixed ascent variables.
   *
   * @param mission the mission to fly, freshly built
   * @param transitionTime the gravity turn's transition time (s), a fixed literal
   * @param exponent the pitch exponent, a fixed literal
   * @return the boundary state of every stage flown, in flight order
   */
  private static List<Boundary> fly(Mission mission, double transitionTime, double exponent) {
    return fly(
        mission,
        entry -> transitionTime,
        exponent,
        CentralBodyBaselineTest::everythingAfterTheVerticalAscent);
  }

  /**
   * REPLAY pass, with the chain and the transition time chosen by the caller.
   *
   * <p>The transition time is a function of the gravity-turn entry state rather than a literal,
   * because the polar fixture expresses it as a second-burn duration added to a staging time the
   * entry mass determines. The three other profiles pass a constant function. The chain is a
   * function of the mission's stages for the same kind of reason — see {@link
   * #polar_hasNotMoved()}.
   *
   * @param mission the mission to fly, freshly built
   * @param transitionTime the gravity turn's transition time (s), derived from the turn entry state
   * @param exponent the pitch exponent, a fixed literal
   * @param chain picks the stages to fly out of the mission's own list
   * @return the boundary state of every stage flown, in flight order
   */
  private static List<Boundary> fly(
      Mission mission,
      ToDoubleFunction<SpacecraftState> transitionTime,
      double exponent,
      UnaryOperator<List<MissionStage>> chain) {
    SpacecraftState initial = mission.getInitialState(epoch());
    SpacecraftState entry = armFirstBurn(mission, initial, transitionTime, exponent);
    AbsoluteDate launch = initial.getDate();

    List<Boundary> recorded = new ArrayList<>();
    StageChainRunner runner =
        StageChainRunner.sampling(
            null,
            0.0,
            run ->
                recorded.add(
                    boundaryOf(
                        run.stage().getName(), run.finalState(), launch, run.propagationFailed())));

    mission.setCurrentState(entry);
    runner.run(chain.apply(mission.getStages()), entry, mission);
    return recorded;
  }

  /**
   * STANDALONE pass: advances the chain the way {@code MissionOptimizer} does, one {@code
   * propagateStandalone} at a time.
   *
   * @param mission the mission to fly, freshly built
   * @param transitionTime the gravity turn's transition time (s), a fixed literal
   * @param exponent the pitch exponent, a fixed literal
   * @return the boundary state of every stage flown, in flight order
   */
  private static List<Boundary> flyStandalone(
      Mission mission, double transitionTime, double exponent) {
    return flyStandalone(
        mission,
        entry -> transitionTime,
        exponent,
        CentralBodyBaselineTest::everythingAfterTheVerticalAscent);
  }

  /**
   * STANDALONE pass, with the chain and the transition time chosen by the caller.
   *
   * <p>This mirrors {@code MissionOptimizer.optimize()}: inject the result into the one optimizable
   * stage of these chains — the gravity-turn first burn, which declares {@code advancesByReplay()}
   * — then advance stage by stage from {@code mission.getCurrentState()}, setting it back after
   * each. No search runs; the variables are the fixed literals, so what remains is exactly the
   * loop's non-optimizable branch.
   *
   * <p>Nothing here catches: a stage that throws fails the test where it stands, which is what a
   * gate wants. The REPLAY pass deliberately behaves otherwise, and pins {@code failed} to say so.
   *
   * @param mission the mission to fly, freshly built
   * @param transitionTime the gravity turn's transition time (s), derived from the turn entry state
   * @param exponent the pitch exponent, a fixed literal
   * @param chain picks the stages to fly out of the mission's own list
   * @return the boundary state of every stage flown, in flight order
   */
  private static List<Boundary> flyStandalone(
      Mission mission,
      ToDoubleFunction<SpacecraftState> transitionTime,
      double exponent,
      UnaryOperator<List<MissionStage>> chain) {
    SpacecraftState initial = mission.getInitialState(epoch());
    SpacecraftState entry = armFirstBurn(mission, initial, transitionTime, exponent);
    AbsoluteDate launch = initial.getDate();
    mission.setCurrentState(entry);

    List<Boundary> recorded = new ArrayList<>();
    for (MissionStage stage : chain.apply(mission.getStages())) {
      SpacecraftState propagated = stage.propagateStandalone(mission.getCurrentState(), mission);
      mission.setCurrentState(propagated);
      recorded.add(boundaryOf(stage.getName(), propagated, launch, false));
    }
    return recorded;
  }

  /**
   * Flies the vertical ascent and hands the gravity turn its fixed variables.
   *
   * <p>Only the gravity turn takes variables. {@code AnalyticHohmannTransferStage} and {@code
   * AnalyticParkingInsertionStage} store a plan they compute themselves — injecting anything into
   * them would be injecting an optimizer output, which spec §5.2 forbids this gate.
   *
   * @return the state at gravity-turn entry, shared by both passes
   */
  private static SpacecraftState armFirstBurn(
      Mission mission,
      SpacecraftState initial,
      ToDoubleFunction<SpacecraftState> transitionTime,
      double exponent) {
    mission.setCurrentState(initial);
    SpacecraftState entry = mission.getStages().getFirst().propagateStandalone(initial, mission);
    GravityTurnFirstBurnStage firstBurn = firstBurnOf(mission);
    double[] variables = {transitionTime.applyAsDouble(entry), exponent};
    firstBurn.applyOptimization(new OptimizationResult(variables, 0.0, entry, 1, entry));
    return entry;
  }

  private static Boundary boundaryOf(
      String stage, SpacecraftState state, AbsoluteDate launch, boolean failed) {
    return new Boundary(
        stage,
        state.getDate().durationFrom(launch),
        state.getPosition().getX(),
        state.getPosition().getY(),
        state.getPosition().getZ(),
        state.getPVCoordinates().getVelocity().getX(),
        state.getPVCoordinates().getVelocity().getY(),
        state.getPVCoordinates().getVelocity().getZ(),
        state.getMass(),
        failed);
  }

  /** The whole mission past the vertical ascent, which is what a nominal profile flies. */
  private static List<MissionStage> everythingAfterTheVerticalAscent(List<MissionStage> stages) {
    return stages.subList(1, stages.size());
  }

  /** The three gravity-turn phases and the plane trim, skipping the orbital phases between them. */
  private static List<MissionStage> ascentThenPlaneTrim(List<MissionStage> stages) {
    // Every ascent phase after the vertical one, up to and including the second burn. Selected by
    // type rather than by a subList(1, 4): PHY-8 / L3 gives the Falcon Heavy a five-phase ascent,
    // and the index form silently dropped the S1 separation and the whole second burn, flying the
    // plane trim from the end of the core burn.
    List<MissionStage> chain = new ArrayList<>();
    for (MissionStage stage : stages.subList(1, stages.size())) {
      chain.add(stage);
      if (stage instanceof GravityTurnSecondBurnStage) {
        break;
      }
    }
    for (MissionStage stage : stages) {
      if (stage instanceof AnalyticPlaneTrimAtNodeStage) {
        chain.add(stage);
        return List.copyOf(chain);
      }
    }
    throw new AssertionError("no plane trim in this mission");
  }

  private static GravityTurnFirstBurnStage firstBurnOf(Mission mission) {
    for (MissionStage stage : mission.getStages()) {
      if (stage instanceof GravityTurnFirstBurnStage firstBurn) {
        return firstBurn;
      }
    }
    throw new AssertionError("no gravity-turn first burn in this mission");
  }

  /** Rebuilds the maneuver the first burn phase would build, from the same inputs it reads. */
  private static GravityTurnManeuver maneuverOf(
      Mission mission, SpacecraftState entry, LaunchPlane plane) {
    AscentProfile profile = Launchers.FALCON_HEAVY.ascentProfile();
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

  private static AbsoluteDate epoch() {
    return new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC());
  }

  // ════════════════════════════════════════════════════════════════════════
  // Fixtures — copied, never borrowed
  // ════════════════════════════════════════════════════════════════════════

  /**
   * The Falcon Heavy of the <b>LEO-400 baseline</b>: 600 t and 100 t of propellant, <em>not</em>
   * the tank capacities.
   *
   * <p>These are the loads {@code AscentBaselineN2Test.leo400Baseline} flies and the ones {@code
   * 02-baseline-L0.md} §3 records against. A fully loaded stack is a different vehicle: flown at
   * the baseline's fixed variables it re-enters during the second gravity-turn phase, which is how
   * the mismatch was caught. The polar profile below <em>does</em> want the fully loaded stack,
   * because that is what its own fixture flies — the two are deliberately different.
   */
  private static LaunchConfiguration falconHeavyBaselineLoads() {
    return new LaunchConfiguration(
        Launchers.FALCON_HEAVY, new double[] {400_000, 200_000, 100_000}, Spacecraft.LEGACY);
  }

  /** The fully loaded Falcon Heavy the polar fixture flies. */
  private static LaunchConfiguration falconHeavyFullyLoaded() {
    return LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY);
  }

  /**
   * A Galileo satellite on an Ariane 64, to 20 200 km at 55°. The loads are those the recording was
   * made with, an upper stage sized for the mission: a mission leaves with a full one, and would
   * not fly the pinned variables.
   */
  private static MissionSpec.EarthOrbit meoSpec() {
    PayloadModel model = Payloads.GEO_SAT;
    LaunchPlane plane = LaunchPlane.ofDegrees(MEO_INCLINATION_DEG, NodeBranch.ASCENDING);
    double[] launcherLoads = {564_000.0, 152_000.0, 20_762.40358358668};
    Spacecraft payload = model.toSpacecraft(model.defaultDryMass(), 1_241.1358057504342);

    return new MissionSpec.EarthOrbit(
        "MEO Galileo",
        new LaunchConfiguration(Launchers.ARIANE_64, launcherLoads, payload, model.id()),
        MEO_ALTITUDE,
        MEO_ALTITUDE,
        plane.targetInclination(),
        plane.nodeBranch(),
        "Kourou",
        LAT,
        LON,
        0.0,
        null);
  }

  /**
   * A copy of {@code PolarCoverageTest}'s mission: a fully loaded Falcon Heavy to 400 km at 90°.
   */
  private static MissionSpec.EarthOrbit polarSpec(LaunchPlane plane) {
    return new MissionSpec.EarthOrbit(
        "T5 polar coverage",
        falconHeavyFullyLoaded(),
        400_000.0,
        400_000.0,
        plane.targetInclination(),
        plane.nodeBranch(),
        "Kourou",
        LAT,
        LON,
        ALT,
        null);
  }
}
