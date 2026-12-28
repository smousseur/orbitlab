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
  private static final double POLAR_TURN_EXPONENT = 0.55;

  /** Hold the polar fixture freezes. */
  private static final double POLAR_TURN_HOLD = 0.93;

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
  //
  // All eighty were measured again when the thrust began to hold a constant angle once the boosters
  // are empty, where it used to turn to the horizontal until the end of the climb. The variables
  // are new, since a turn now takes three. The final orbits of the LEO, GEO and MEO profiles stay
  // within 1 km. On the REPLAY pass, the upper stage is released with 5.2 t more on the GEO profile
  // and 0.8 t more on the MEO. The LEO ends 3.9 t lighter because its former variables ended the
  // climb at 71 km, in air the search has refused since it judges an ascent on its insertion.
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
              -4181359.7691224017,
              -4863717.741179364,
              593863.7180866287,
              2147.7943763954095,
              -3010.629898424703,
              66.84471928492013,
              208150.00000000006,
              false),
          new Boundary(
              "Booster separation",
              90.45830093500987,
              -4181357.621324903,
              -4863720.75180563,
              593863.784930903,
              2147.8006217262873,
              -3010.6226338633887,
              66.84382936661045,
              164150.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              104.81261554464034,
              -4145650.943006852,
              -4909840.843700954,
              594709.3727951129,
              2845.6904994242886,
              -3429.7768595637854,
              50.77493514471042,
              126150.00000000004,
              false),
          new Boundary(
              "S1 separation",
              106.81261554464034,
              -4139947.255520432,
              -4916685.808880577,
              594809.1505733242,
              2857.9926772859085,
              -3415.1866963200246,
              49.00300845047554,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              284.941688,
              -3394787.8462264454,
              -5517424.653606494,
              587980.3188303859,
              5714.79672742174,
              -3414.8737070307125,
              -133.07519969635214,
              52946.28681513742,
              false),
          new Boundary(
              "Transfert",
              3212.4000259927243,
              1775226.9563615639,
              6518261.899438877,
              -551167.8152984722,
              -7385.014718203041,
              2039.2728952051784,
              331.2252923353493,
              35772.4486184583,
              false),
          new Boundary(
              "Trim",
              8762.061981156035,
              1686895.2865212504,
              6542409.008053473,
              -544561.2938919741,
              -7416.217761614317,
              1940.8412873459051,
              345.4313574555332,
              35715.69843330642,
              false),
          new Boundary(
              "Coasting",
              15962.061981156035,
              -6756383.471976812,
              -281153.9742094395,
              456087.34600018244,
              351.5524050624331,
              -7651.2615209559135,
              482.9523679771243,
              35715.69843330642,
              false));

  private static final List<Boundary> LEO_400_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              90.45730093500987,
              -4181359.7691224017,
              -4863717.741179364,
              593863.7180866287,
              2147.7943763954095,
              -3010.629898424703,
              66.84471928492013,
              208150.00000000006,
              false),
          new Boundary(
              "Booster separation",
              90.45730093500987,
              -4181359.7691224017,
              -4863717.741179364,
              593863.7180866287,
              2147.7943763954095,
              -3010.629898424703,
              66.84471928492013,
              164150.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              104.81261554464034,
              -4145650.9430067996,
              -4909840.843701001,
              594709.3727951129,
              2845.690499424259,
              -3429.776859563819,
              50.774935144714696,
              126150.00000000001,
              false),
          new Boundary(
              "S1 separation",
              104.81261554464034,
              -4145650.9430067996,
              -4909840.843701001,
              594709.3727951129,
              2845.690499424259,
              -3429.776859563819,
              50.774935144714696,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              284.941688,
              -3394787.846226529,
              -5517424.653606509,
              587980.3188303921,
              5714.796727422402,
              -3414.8737070309194,
              -133.0751996963871,
              52946.28681513743,
              false),
          new Boundary(
              "Transfert",
              3212.4000259924483,
              1775226.956363911,
              6518261.899438212,
              -551167.8152985749,
              -7385.014718200146,
              2039.2728952072453,
              331.22529233516207,
              35772.44861848956,
              false),
          new Boundary(
              "Trim",
              8762.061981152538,
              1686895.2865112158,
              6542409.008056115,
              -544561.2938915002,
              -7416.217761617232,
              1940.8412873345123,
              345.4313574566229,
              35715.698433314144,
              false),
          new Boundary(
              "Coasting",
              8762.061981152538,
              1686895.2865112158,
              6542409.008056115,
              -544561.2938915002,
              -7416.217761617232,
              1940.8412873345123,
              345.4313574566229,
              35715.698433314144,
              false));

  private static final List<Boundary> GEO_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              167.78191131585413,
              -4041586.939743209,
              -4958557.48978452,
              591340.2907811677,
              3533.029604959423,
              -3453.858554928965,
              7.762315959055808,
              259590.00000000003,
              false),
          new Boundary(
              "Booster separation",
              167.7829113158541,
              -4041583.406710562,
              -4958560.943639342,
              591340.298543037,
              3533.0356900897095,
              -3453.851089157524,
              7.761422689735118,
              215590.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              196.74122138987238,
              -3923852.343411515,
              -5068530.9414967485,
              591252.5181985879,
              4673.004725196639,
              -4209.069438878726,
              -14.028701167875738,
              137500.00000000632,
              false),
          new Boundary(
              "S1 separation",
              198.74122138987238,
              -3914494.599692155,
              -5076933.902550163,
              591222.6855163389,
              4684.73348681573,
              -4193.888511501062,
              -15.803838305226924,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              351.203004,
              -3051349.923686341,
              -5700462.067449932,
              578227.3596132599,
              6730.273451958506,
              -4014.8311842434573,
              -158.58506506690495,
              71674.46437778612,
              false),
          new Boundary(
              "Parking",
              4446.874183610731,
              -5770266.0345638,
              3516576.651839729,
              134835.95688436338,
              -3973.966171519711,
              -6547.608608888117,
              694.1756323987674,
              68212.00485322379,
              false),
          new Boundary(
              "Coasting parking",
              7019.4346606875515,
              4873020.427039305,
              -4711087.236753319,
              -1.3142198440618813E-10,
              5309.318186061714,
              5488.089041116015,
              -708.9679864501948,
              68212.00485322379,
              false),
          new Boundary(
              "GTO injection",
              9874.088487637757,
              -5377518.649055008,
              4124464.046015865,
              74453.28937377316,
              -6495.585593116589,
              -7637.510463284836,
              928.8441676897843,
              33742.062549466464,
              false),
          new Boundary(
              "S2 separation",
              9876.088487637757,
              -5390496.021005988,
              4109178.463027689,
              76310.78462196629,
              -6481.781877953348,
              -7648.065178990013,
              928.6502997710109,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              34268.47499398262,
              3.8200657922174275E7,
              -1.6535493034301465E7,
              -52303.892847241776,
              1020.0609902303717,
              2760.1875175674836,
              1.7464479615134112,
              2613.559553916286,
              false),
          new Boundary(
              "Trim",
              101828.84313489693,
              2.8416147509943016E7,
              -3.115666263184363E7,
              -57238.99211846653,
              2271.4902136108744,
              2071.79377395304,
              0.16829095333014715,
              2472.5761978949427,
              false),
          new Boundary(
              "Plane trim",
              122833.40339142532,
              3.2244981837333895E7,
              2.7167904362011936E7,
              0.012006583981353458,
              -1981.159268101094,
              2351.3939971518357,
              2.052931478147002E-7,
              2469.2807252129155,
              false),
          new Boundary(
              "Coasting",
              130033.40339142532,
              1.4283780683944872E7,
              3.967137240175993E7,
              -0.6581583822288588,
              -2892.91931450297,
              1041.638314413969,
              -1.6038069540454475E-4,
              2469.2807252129155,
              false));

  private static final List<Boundary> GEO_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              167.78191131585413,
              -4041586.939743209,
              -4958557.48978452,
              591340.2907811677,
              3533.029604959423,
              -3453.858554928965,
              7.762315959055808,
              259590.00000000003,
              false),
          new Boundary(
              "Booster separation",
              167.78191131585413,
              -4041586.939743209,
              -4958557.48978452,
              591340.2907811677,
              3533.029604959423,
              -3453.858554928965,
              7.762315959055808,
              215590.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              196.74122138987238,
              -3923852.3434115974,
              -5068530.941496667,
              591252.5181985876,
              4673.004725196727,
              -4209.069438878656,
              -14.028701167887457,
              137500.0000000062,
              false),
          new Boundary(
              "S1 separation",
              196.74122138987238,
              -3923852.3434115974,
              -5068530.941496667,
              591252.5181985876,
              4673.004725196727,
              -4209.069438878656,
              -14.028701167887457,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              351.203004,
              -3051349.92368645,
              -5700462.067449832,
              578227.3596132599,
              6730.27345195876,
              -4014.831184243445,
              -158.58506506692214,
              71674.46437778613,
              false),
          new Boundary(
              "Parking",
              4446.874183611715,
              -5770266.034567743,
              3516576.651833301,
              134835.95688504618,
              -3973.9661715123534,
              -6547.608608892576,
              694.1756323985927,
              68212.0048532272,
              false),
          new Boundary(
              "Coasting parking",
              4446.874183611715,
              -5770266.034567743,
              3516576.651833301,
              134835.95688504618,
              -3973.9661715123534,
              -6547.608608892576,
              694.1756323985927,
              68212.0048532272,
              false),
          new Boundary(
              "GTO injection",
              7107.9692353583205,
              5409212.046550309,
              -4114229.945397537,
              -74443.29400850882,
              6452.234107006821,
              7653.303068075226,
              -927.2467838109079,
              33692.71696174647,
              false),
          new Boundary(
              "S2 separation",
              7107.9692353583205,
              5409212.046550309,
              -4114229.945397537,
              -74443.29400850882,
              6452.234107006821,
              7653.303068075226,
              -927.2467838109079,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              31508.20465977227,
              -3.827412271194049E7,
              1.637044091116722E7,
              52979.80148229264,
              -1008.6431822832669,
              -2764.619967452108,
              -1.7654262467496418,
              2614.9256377900374,
              false),
          new Boundary(
              "Trim",
              99098.76569946366,
              -2.856089106783841E7,
              3.1024043754434835E7,
              57963.410988022566,
              -2261.8207285549925,
              -2082.3454507749025,
              -0.17012077400537015,
              2474.189504251781,
              false),
          new Boundary(
              "Plane trim",
              120104.516827815,
              -3.211580267016699E7,
              -2.7320493926106706E7,
              -0.012466303659131484,
              1992.2861331287922,
              -2341.973431821864,
              -2.06358937735288E-7,
              2470.850310262602,
              false),
          new Boundary(
              "Coasting",
              120104.516827815,
              -3.211580267016699E7,
              -2.7320493926106706E7,
              -0.012466303659131484,
              1992.2861331287922,
              -2341.973431821864,
              -2.06358937735288E-7,
              2470.850310262602,
              false));

  private static final List<Boundary> MEO_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              140.02193684809941,
              -4163688.087570528,
              -4874526.973244385,
              745459.2510400093,
              1300.995888840786,
              -1718.0379625689575,
              2656.3872476684105,
              208596.7334153376,
              false),
          new Boundary(
              "Booster separation",
              140.0229368480994,
              -4163686.786571548,
              -4874528.691278729,
              745461.9074267017,
              1301.0020715204062,
              -1718.0307243320822,
              2656.386137135452,
              160591.8619139349,
              false),
          new Boundary(
              "Gravity turn (core)",
              468.6268732448901,
              -3191202.226388074,
              -5278046.847593727,
              2056005.2840043546,
              5015.811810383055,
              -850.4263515839713,
              5897.816214453298,
              54003.539389337115,
              false),
          new Boundary(
              "S1 separation",
              473.6268732448901,
              -3166065.417839315,
              -5282203.193680749,
              2085456.7681127666,
              5038.880297762156,
              -812.1085691000349,
              5882.742294925655,
              31003.539389337115,
              false),
          new Boundary(
              "Gravity turn (S2)",
              491.406633,
              -3075286.907655703,
              -5295652.066050243,
              2190327.9432512037,
              5172.605312194095,
              -700.4994001237903,
              5913.782894796835,
              30289.475467585144,
              false),
          new Boundary(
              "Parking",
              5270.223329805271,
              -5462217.2142015,
              -3467858.688513536,
              -1994139.1436300818,
              954.3047140808131,
              -4875.573082297625,
              5853.20127183288,
              29613.17936963525,
              false),
          new Boundary(
              "Coasting parking",
              5595.299942355249,
              -4792110.073702315,
              -4784239.86219572,
              0.0024883943842723966,
              3121.7371100943,
              -3131.37338009925,
              6275.922902657479,
              29613.17936963525,
              false),
          new Boundary(
              "GTO injection",
              8575.95501210003,
              3951527.8055653665,
              5404024.23694479,
              -1489928.9958443313,
              -4991.579095021678,
              2733.6540945316715,
              -7744.987273903818,
              18771.441669391847,
              false),
          new Boundary(
              "S2 separation",
              8580.95501210003,
              3926508.98619468,
              5417608.946615018,
              -1528630.6484665165,
              -5015.914192168016,
              2700.227733330571,
              -7735.637160906648,
              3241.135805750434,
              false),
          new Boundary(
              "Circularization",
              48340.010663474124,
              -1.4417458458661655E7,
              -2.1149112193257373E7,
              6987375.656382819,
              2367.531224101367,
              -597.0010010536313,
              2984.2709900952996,
              2068.912032390451,
              false),
          new Boundary(
              "Trim",
              86995.74306500731,
              -2.0704652298348237E7,
              -1.6051342618719036E7,
              -4490542.836872661,
              960.3230011592524,
              -2107.1448849722324,
              3104.1522186503967,
              2053.2508401400933,
              false),
          new Boundary(
              "Plane trim",
              86995.74306500731,
              -2.0704652298348237E7,
              -1.6051342618719036E7,
              -4490542.836872661,
              960.3230011592524,
              -2107.1448849722324,
              3104.1522186503967,
              2053.2508401400933,
              false),
          new Boundary(
              "Coasting",
              94195.74306500731,
              -4605403.245184219,
              -2.0538414336512446E7,
              1.6232111480355166E7,
              3093.8129146175925,
              977.0690802058652,
              2114.2909881751516,
              2053.2508401400933,
              false));

  private static final List<Boundary> MEO_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              140.02193684809941,
              -4163688.087570528,
              -4874526.973244385,
              745459.2510400093,
              1300.995888840786,
              -1718.0379625689575,
              2656.3872476684105,
              208596.7334153376,
              false),
          new Boundary(
              "Booster separation",
              140.02193684809941,
              -4163688.087570528,
              -4874526.973244385,
              745459.2510400093,
              1300.995888840786,
              -1718.0379625689575,
              2656.3872476684105,
              160591.8619139349,
              false),
          new Boundary(
              "Gravity turn (core)",
              468.6268732448901,
              -3191202.2263880735,
              -5278046.847593723,
              2056005.2840043558,
              5015.811810383075,
              -850.4263515839697,
              5897.816214453302,
              54003.539389337115,
              false),
          new Boundary(
              "S1 separation",
              468.6268732448901,
              -3191202.2263880735,
              -5278046.847593723,
              2056005.2840043558,
              5015.811810383075,
              -850.4263515839697,
              5897.816214453302,
              31003.539389337115,
              false),
          new Boundary(
              "Gravity turn (S2)",
              491.406633,
              -3075286.907655701,
              -5295652.066050238,
              2190327.943251204,
              5172.605312194115,
              -700.4994001237881,
              5913.782894796839,
              30289.475467585144,
              false),
          new Boundary(
              "Parking",
              5270.223329805399,
              -5462217.214201404,
              -3467858.688514072,
              -1994139.14362943,
              954.3047140815984,
              -4875.573082297088,
              5853.201271833107,
              29613.179369635767,
              false),
          new Boundary(
              "Coasting parking",
              5270.223329805399,
              -5462217.214201404,
              -3467858.688514072,
              -1994139.14362943,
              954.3047140815984,
              -4875.573082297088,
              5853.201271833107,
              29613.179369635767,
              false),
          new Boundary(
              "GTO injection",
              5801.688797782264,
              -3933790.4075968764,
              -5410218.626104359,
              1489480.3376479647,
              5001.115573917801,
              -2721.8453882648914,
              7748.691678648473,
              18781.82323856102,
              false),
          new Boundary(
              "S2 separation",
              5801.688797782264,
              -3933790.4075968764,
              -5410218.626104359,
              1489480.3376479647,
              5001.115573917801,
              -2721.8453882648914,
              7748.691678648473,
              3241.135805750434,
              false),
          new Boundary(
              "Circularization",
              45558.166565327076,
              1.4361515328838123E7,
              2.118673160385937E7,
              -6988220.517442497,
              -2369.186440756752,
              590.6733443653515,
              -2984.224484106824,
              2068.3630426238424,
              false),
          new Boundary(
              "Trim",
              84210.44100383752,
              2.066543562351465E7,
              1.6099323348487247E7,
              4499345.591511322,
              -964.5727925482656,
              2105.6027218681975,
              -3103.8825578965807,
              2052.7003838815463,
              false),
          new Boundary(
              "Plane trim",
              84210.44100383752,
              2.066543562351465E7,
              1.6099323348487247E7,
              4499345.591511322,
              -964.5727925482656,
              2105.6027218681975,
              -3103.8825578965807,
              2052.7003838815463,
              false),
          new Boundary(
              "Coasting",
              84210.44100383752,
              2.066543562351465E7,
              1.6099323348487247E7,
              4499345.591511322,
              -964.5727925482656,
              2105.6027218681975,
              -3103.8825578965807,
              2052.7003838815463,
              false));

  private static final List<Boundary> POLAR_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              168.0484944674448,
              -4221886.1492863335,
              -4797042.21574298,
              803824.5097710971,
              158.93354105048795,
              -138.09487756611915,
              4348.308845063971,
              255740.00000000003,
              false),
          new Boundary(
              "Booster separation",
              168.0494944674448,
              -4221885.990349638,
              -4797042.353834274,
              803828.8580793397,
              158.93984885615237,
              -138.08771039048997,
              4348.307640168432,
              211740.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              197.05258115177696,
              -4214724.238449367,
              -4796522.055570137,
              948180.2088004072,
              337.8901226390488,
              186.2963423524857,
              5708.916028330961,
              133650.0,
              false),
          new Boundary(
              "S1 separation",
              199.05258115177696,
              -4214035.952121161,
              -4796135.230028548,
              959595.206814082,
              350.3949357597121,
              200.52794967259968,
              5706.07653415691,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              449.04858115177694,
              -3910791.3337068358,
              -4469613.891131882,
              2677459.9164828206,
              2219.270810330322,
              2619.4846934679704,
              8479.427623040507,
              39787.816228502255,
              false),
          new Boundary(
              "Plane trim",
              4646.100474498913,
              9057031.85821228,
              1.0402925563383779E7,
              -54482.83584628778,
              -17.170876707182785,
              -19.722493715367335,
              -4369.187073399609,
              32616.01884741695,
              false));

  private static final List<Boundary> POLAR_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              168.0484944674448,
              -4221886.1492863335,
              -4797042.21574298,
              803824.5097710971,
              158.93354105048795,
              -138.09487756611915,
              4348.308845063971,
              255740.00000000003,
              false),
          new Boundary(
              "Booster separation",
              168.0484944674448,
              -4221886.1492863335,
              -4797042.21574298,
              803824.5097710971,
              158.93354105048795,
              -138.09487756611915,
              4348.308845063971,
              211740.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              197.05258115177696,
              -4214724.238449323,
              -4796522.05556903,
              948180.2088126355,
              337.89012263197367,
              186.29634234468065,
              5708.916028331711,
              133650.00000000015,
              false),
          new Boundary(
              "S1 separation",
              197.05258115177696,
              -4214724.238449323,
              -4796522.05556903,
              948180.2088126355,
              337.89012263197367,
              186.29634234468065,
              5708.916028331711,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              449.04858115177694,
              -3910791.3337083412,
              -4469613.891132536,
              2677459.916494705,
              2219.270810324871,
              2619.484693461432,
              8479.42762303639,
              39787.81622850228,
              false),
          new Boundary(
              "Plane trim",
              4646.100474513956,
              9057031.858217455,
              1.0402925563387645E7,
              -54482.835844932284,
              -17.170876705065787,
              -19.722493713063198,
              -4369.187073395155,
              32616.018847612268,
              false));

  // ════════════════════════════════════════════════════════════════════════
  // The four profiles, each flown twice
  // ════════════════════════════════════════════════════════════════════════

  @Test
  void leo400_hasNotMoved() {
    assertPinned(
        "LEO-400 REPLAY", fly(leo400Mission(), 277.941688, 0.535226, 0.995822), LEO_400_REPLAY);
    assertPinned(
        "LEO-400 STANDALONE",
        flyStandalone(leo400Mission(), 277.941688, 0.535226, 0.995822),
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
    assertPinned("GEO REPLAY", fly(geoMission(), 344.203004, 0.395827, 0.894372), GEO_REPLAY);
    assertPinned(
        "GEO STANDALONE",
        flyStandalone(geoMission(), 344.203004, 0.395827, 0.894372),
        GEO_STANDALONE);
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
    assertPinned("MEO REPLAY", fly(meoMission(), 485.406633, 0.343362, 0.815679), MEO_REPLAY);
    assertPinned(
        "MEO STANDALONE",
        flyStandalone(meoMission(), 485.406633, 0.343362, 0.815679),
        MEO_STANDALONE);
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
            POLAR_TURN_HOLD,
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
            POLAR_TURN_HOLD,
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
   * @param hold where the thrust ends its turn, a fixed literal
   * @return the boundary state of every stage flown, in flight order
   */
  private static List<Boundary> fly(
      Mission mission, double transitionTime, double exponent, double hold) {
    return fly(
        mission,
        entry -> transitionTime,
        exponent,
        hold,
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
   * @param hold where the thrust ends its turn, a fixed literal
   * @param chain picks the stages to fly out of the mission's own list
   * @return the boundary state of every stage flown, in flight order
   */
  private static List<Boundary> fly(
      Mission mission,
      ToDoubleFunction<SpacecraftState> transitionTime,
      double exponent,
      double hold,
      UnaryOperator<List<MissionStage>> chain) {
    SpacecraftState initial = mission.getInitialState(epoch());
    SpacecraftState entry = armFirstBurn(mission, initial, transitionTime, exponent, hold);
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
   * @param hold where the thrust ends its turn, a fixed literal
   * @return the boundary state of every stage flown, in flight order
   */
  private static List<Boundary> flyStandalone(
      Mission mission, double transitionTime, double exponent, double hold) {
    return flyStandalone(
        mission,
        entry -> transitionTime,
        exponent,
        hold,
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
   * @param hold where the thrust ends its turn, a fixed literal
   * @param chain picks the stages to fly out of the mission's own list
   * @return the boundary state of every stage flown, in flight order
   */
  private static List<Boundary> flyStandalone(
      Mission mission,
      ToDoubleFunction<SpacecraftState> transitionTime,
      double exponent,
      double hold,
      UnaryOperator<List<MissionStage>> chain) {
    SpacecraftState initial = mission.getInitialState(epoch());
    SpacecraftState entry = armFirstBurn(mission, initial, transitionTime, exponent, hold);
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
      double exponent,
      double hold) {
    mission.setCurrentState(initial);
    SpacecraftState entry = mission.getStages().getFirst().propagateStandalone(initial, mission);
    GravityTurnFirstBurnStage firstBurn = firstBurnOf(mission);
    double[] variables = {transitionTime.applyAsDouble(entry), exponent, hold};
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
