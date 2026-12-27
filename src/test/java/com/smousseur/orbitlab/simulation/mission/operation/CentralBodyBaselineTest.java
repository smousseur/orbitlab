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
              96.49734695879036,
              -4129652.0898105865,
              -4858686.920358743,
              590246.400255588,
              2739.1856206572593,
              -2796.1469882290044,
              14.914747767631509,
              208150.00000000003,
              false),
          new Boundary(
              "Booster separation",
              96.49834695879036,
              -4129649.350621827,
              -4858689.716502038,
              590246.4151698856,
              2739.1918981429726,
              -2796.139602489042,
              14.913847549821645,
              164150.00000000003,
              false),
          new Boundary(
              "Gravity turn (core)",
              111.12597039815482,
              -4085403.9916598243,
              -4902885.101355763,
              590421.4884999463,
              3334.836894310572,
              -3268.7802005706612,
              8.967248922140078,
              126150.0,
              false),
          new Boundary(
              "S1 separation",
              113.12597039815482,
              -4078721.9365209327,
              -4909407.788168501,
              590437.6267264297,
              3347.2141542436593,
              -3253.904174235012,
              7.171073486360917,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              314.193166,
              -3107037.948980717,
              -5562970.639618697,
              572801.1619255465,
              6651.699711999877,
              -3319.6889195330077,
              -198.93739890323403,
              46352.620458106314,
              false),
          new Boundary(
              "Transfert",
              3016.2452986307317,
              2964372.920412989,
              6066237.303019182,
              -596929.3322670511,
              -6879.184453362374,
              3382.247357871153,
              209.78979961479516,
              36671.92622047835,
              false),
          new Boundary(
              "Trim",
              8566.048858865735,
              2881345.211146574,
              6106704.662654516,
              -592701.0088281942,
              -6928.57974913633,
              3290.886650951792,
              225.15037891022914,
              36613.98214805163,
              false),
          new Boundary(
              "Coasting",
              15766.048858865735,
              -6695217.149409038,
              986863.6212782505,
              369687.3061336038,
              -1084.5427509846536,
              -7575.960925549812,
              571.6018897667657,
              36613.98214805163,
              false));

  private static final List<Boundary> LEO_400_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              96.49734695879036,
              -4129652.0898105865,
              -4858686.920358743,
              590246.400255588,
              2739.1856206572593,
              -2796.1469882290044,
              14.914747767631509,
              208150.00000000003,
              false),
          new Boundary(
              "Booster separation",
              96.49734695879036,
              -4129652.0898105865,
              -4858686.920358743,
              590246.400255588,
              2739.1856206572593,
              -2796.1469882290044,
              14.914747767631509,
              164150.00000000003,
              false),
          new Boundary(
              "Gravity turn (core)",
              111.12597039815482,
              -4085403.9916599253,
              -4902885.101355649,
              590421.4884999454,
              3334.8368943108067,
              -3268.7802005704502,
              8.967248922111102,
              126150.00000000001,
              false),
          new Boundary(
              "S1 separation",
              111.12597039815482,
              -4085403.9916599253,
              -4902885.101355649,
              590421.4884999454,
              3334.8368943108067,
              -3268.7802005704502,
              8.967248922111102,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              314.193166,
              -3107037.9489804097,
              -5562970.639618793,
              572801.1619255351,
              6651.699711994262,
              -3319.688919532399,
              -198.93739890290917,
              46352.620458106336,
              false),
          new Boundary(
              "Transfert",
              3016.245298631219,
              2964372.9204090238,
              6066237.303021163,
              -596929.3322669315,
              -6879.184453365833,
              3382.24735786728,
              209.78979961522936,
              36671.92622042945,
              false),
          new Boundary(
              "Trim",
              8566.04885886819,
              2881345.2111503426,
              6106704.6626527235,
              -592701.0088283172,
              -6928.579749136036,
              3290.886650956918,
              225.15037890981242,
              36613.98214799763,
              false),
          new Boundary(
              "Coasting",
              8566.04885886819,
              2881345.2111503426,
              6106704.6626527235,
              -592701.0088283172,
              -6928.579749136036,
              3290.886650956918,
              225.15037890981242,
              36613.98214799763,
              false));

  private static final List<Boundary> GEO_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              174.94478628699534,
              -3999853.21766204,
              -4944065.654485505,
              587712.1403707908,
              3707.091418653477,
              -3236.5130977382664,
              -17.926757100989622,
              259590.0031729205,
              false),
          new Boundary(
              "Booster separation",
              174.94578628699531,
              -3999849.5105675566,
              -4944068.890994814,
              587712.1224435819,
              3707.0975484293785,
              -3236.505520935826,
              -17.927660769987735,
              215590.00000000006,
              false),
          new Boundary(
              "Gravity turn (core)",
              204.97525825449378,
              -3873684.7472024327,
              -5051487.164768599,
              586916.5519887417,
              4771.5767865344105,
              -3979.6976578712784,
              -35.718909389465466,
              137500.0,
              false),
          new Boundary(
              "S1 separation",
              206.97525825449378,
              -3864129.7660036483,
              -5059431.115516467,
              586843.314798359,
              4783.399090593177,
              -3964.249640443268,
              -37.51817363894684,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              371.90139,
              -2895694.575188861,
              -5688615.798346298,
              567523.6579583784,
              7103.663376896827,
              -3654.190915282633,
              -206.67147829252963,
              68091.53132649037,
              false),
          new Boundary(
              "Parking",
              5727.422839050785,
              -3439564.131610866,
              -5786021.143493538,
              607565.5549235343,
              6601.8608835415125,
              -3941.5823817694118,
              -161.64012930896865,
              65856.8197359363,
              false),
          new Boundary(
              "Coasting parking",
              6905.496009298685,
              4864084.499910057,
              -4703396.970070865,
              -1.0368239600211382E-10,
              5325.0471966979285,
              5491.310785104645,
              -710.1811133316511,
              65856.8197359363,
              false),
          new Boundary(
              "GTO injection",
              9760.845204100207,
              -5366841.579043379,
              4154873.699248339,
              71798.68977441377,
              -6509.99329477436,
              -7614.093348016814,
              928.1912439736516,
              32544.59053956017,
              false),
          new Boundary(
              "S2 separation",
              9762.845204100207,
              -5379847.854957954,
              4139634.9197675195,
              73654.88683378072,
              -6496.278103636312,
              -7624.678865664274,
              928.0050375945722,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              34161.63385628386,
              3.819955391022914E7,
              -1.654148247386365E7,
              -52738.34639870845,
              1020.8037319890503,
              2760.061703964412,
              1.7587226662982816,
              2614.3850981881337,
              false),
          new Boundary(
              "Trim",
              101740.49045351827,
              2.8417641776450124E7,
              -3.1155292966340292E7,
              -57701.8494008422,
              2271.3911168067607,
              2071.90301791522,
              0.16946805756497235,
              2473.55434347105,
              false),
          new Boundary(
              "Plane trim",
              122745.74162413506,
              3.224231092132506E7,
              2.717108289390927E7,
              0.012295231947810237,
              -1981.3905724588526,
              2351.1986537252023,
              2.1798744676004844E-7,
              2470.2310628274895,
              false),
          new Boundary(
              "Coasting",
              129945.74162413506,
              1.4279881036810236E7,
              3.967278176137792E7,
              -0.6565632950261324,
              -2893.0214974803152,
              1041.3535863553077,
              -1.6003732000295567E-4,
              2470.2310628274895,
              false));

  private static final List<Boundary> GEO_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              174.94478628699534,
              -3999853.21766204,
              -4944065.654485505,
              587712.1403707908,
              3707.091418653477,
              -3236.5130977382664,
              -17.926757100989622,
              259590.0031729205,
              false),
          new Boundary(
              "Booster separation",
              174.94478628699534,
              -3999853.21766204,
              -4944065.654485505,
              587712.1403707908,
              3707.091418653477,
              -3236.5130977382664,
              -17.926757100989622,
              215590.00000000006,
              false),
          new Boundary(
              "Gravity turn (core)",
              204.97525825449378,
              -3873684.747202433,
              -5051487.164768599,
              586916.5519887414,
              4771.576786534405,
              -3979.697657871278,
              -35.718909389467626,
              137500.0,
              false),
          new Boundary(
              "S1 separation",
              204.97525825449378,
              -3873684.747202433,
              -5051487.164768599,
              586916.5519887414,
              4771.576786534405,
              -3979.697657871278,
              -35.718909389467626,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              371.90139,
              -2895694.5751888147,
              -5688615.798346292,
              567523.6579583741,
              7103.663376896586,
              -3654.1909152826393,
              -206.67147829251843,
              68091.53132649038,
              false),
          new Boundary(
              "Parking",
              5727.4228390495255,
              -3439564.1316163414,
              -5786021.143490246,
              607565.554923666,
              6601.86088353804,
              -3941.5823817757623,
              -161.64012930832462,
              65856.8197359273,
              false),
          new Boundary(
              "Coasting parking",
              5727.4228390495255,
              -3439564.1316163414,
              -5786021.143490246,
              607565.554923666,
              6601.86088353804,
              -3941.5823817757623,
              -161.64012930832462,
              65856.8197359273,
              false),
          new Boundary(
              "GTO injection",
              6990.729077281024,
              5382131.471654498,
              -4128854.6874209642,
              -71780.84189057458,
              6478.6395444184445,
              7644.943364741197,
              -928.3649991319905,
              32570.1219072898,
              false),
          new Boundary(
              "S2 separation",
              6990.729077281024,
              5382131.471654498,
              -4128854.6874209642,
              -71780.84189057458,
              6478.6395444184445,
              7644.943364741197,
              -928.3649991319905,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              31390.242638544274,
              -3.827113943939092E7,
              1.63739782304323E7,
              52409.77570398561,
              -1008.5704771889177,
              -2764.473299261612,
              -1.7489612174488751,
              2614.1482148721384,
              false),
          new Boundary(
              "Trim",
              98961.51863729977,
              -2.8553035761607926E7,
              3.103128215381247E7,
              57354.3216993613,
              -2262.347557023805,
              -2081.7723519694287,
              -0.1685402020478891,
              2473.2391487788373,
              false),
          new Boundary(
              "Plane trim",
              119966.46860483506,
              -3.212431408281777E7,
              -2.7310475416134614E7,
              -0.012073887443037279,
              1991.55609658675,
              -2342.594743308237,
              -1.9063397527219195E-7,
              2469.936111246075,
              false),
          new Boundary(
              "Coasting",
              119966.46860483506,
              -3.212431408281777E7,
              -2.7310475416134614E7,
              -0.012073887443037279,
              1991.55609658675,
              -2342.594743308237,
              -1.9063397527219195E-7,
              2469.936111246075,
              false));

  private static final List<Boundary> MEO_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              140.02193684809941,
              -4182967.8553464203,
              -4892371.1580387205,
              728851.5230976673,
              918.7086819238435,
              -2086.8540398549135,
              2380.699017795371,
              208598.59892644314,
              false),
          new Boundary(
              "Booster separation",
              140.0229368480994,
              -4182966.936634667,
              -4892373.244889168,
              728853.9037961481,
              918.7148243419085,
              -2086.846855692922,
              2380.697944070412,
              160591.8619139349,
              false),
          new Boundary(
              "Gravity turn (core)",
              468.6268732448901,
              -3333106.20557279,
              -5447034.068989624,
              1933375.181582645,
              4869.436828416024,
              -1207.8014392920084,
              5497.992209956816,
              54003.539389337115,
              false),
          new Boundary(
              "S1 separation",
              473.6268732448901,
              -3308703.204182016,
              -5452981.605833016,
              1960832.4379997656,
              4891.7351466946475,
              -1171.2087356757415,
              5484.880293306188,
              31003.539389337115,
              false),
          new Boundary(
              "Gravity turn (S2)",
              504.913955,
              -3151670.637837672,
              -5486373.714967141,
              2133294.771712926,
              5146.964712813693,
              -961.9772487808152,
              5538.896202661536,
              29746.96904685945,
              false),
          new Boundary(
              "Parking",
              3263.9037254685154,
              3427144.302035746,
              5512257.825177543,
              -1929689.3276434834,
              -5130.979830974268,
              1066.2201945433003,
              -5608.909185243307,
              28690.672777711643,
              false),
          new Boundary(
              "Coasting parking",
              5652.558465266742,
              -4795027.803252965,
              -4724941.266512005,
              1.280568540096283E-9,
              3244.21049984814,
              -3463.856329143387,
              6091.804269718446,
              28690.672777711643,
              false),
          new Boundary(
              "GTO injection",
              8682.423636161799,
              3981854.525374761,
              5432722.80476216,
              -1403564.692895602,
              -5192.48840487956,
              3053.094319222747,
              -7465.84341271553,
              18072.08122403205,
              false),
          new Boundary(
              "S2 separation",
              8687.423636161799,
              3955831.2784119886,
              5447905.061010507,
              -1440872.1800941108,
              -5216.775472862651,
              3019.8041607413234,
              -7457.116320554063,
              3241.135805750434,
              false),
          new Boundary(
              "Circularization",
              48484.34009695476,
              -1.45141639702758E7,
              -2.1067042119871356E7,
              7032397.3565270025,
              2368.6941411730395,
              -605.7218928270465,
              2982.9804357714806,
              2064.7811054215535,
              false),
          new Boundary(
              "Trim",
              87077.11151487047,
              -2.0879149383728616E7,
              -1.5750254399595795E7,
              -4738908.487177823,
              911.6216586187303,
              -2140.1056212906724,
              3096.3444187907053,
              2049.802724855088,
              false),
          new Boundary(
              "Plane trim",
              87077.11151487047,
              -2.0879149383728616E7,
              -1.5750254399595795E7,
              -4738908.487177823,
              911.6216586187303,
              -2140.1056212906724,
              3096.3444187907053,
              2049.802724855088,
              false),
          new Boundary(
              "Coasting",
              94277.11151487047,
              -4981701.108211042,
              -2.058394422774086E7,
              1.6061807008201832E7,
              3091.6687681982294,
              922.7452391672858,
              2141.7277371347036,
              2049.802724855088,
              false));

  private static final List<Boundary> MEO_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              140.02193684809941,
              -4182967.8553464203,
              -4892371.1580387205,
              728851.5230976673,
              918.7086819238435,
              -2086.8540398549135,
              2380.699017795371,
              208598.59892644314,
              false),
          new Boundary(
              "Booster separation",
              140.02193684809941,
              -4182967.8553464203,
              -4892371.1580387205,
              728851.5230976673,
              918.7086819238435,
              -2086.8540398549135,
              2380.699017795371,
              160591.8619139349,
              false),
          new Boundary(
              "Gravity turn (core)",
              468.6268732448901,
              -3333106.205572791,
              -5447034.068989628,
              1933375.1815826453,
              4869.436828416017,
              -1207.8014392920102,
              5497.99220995682,
              54003.539389337115,
              false),
          new Boundary(
              "S1 separation",
              468.6268732448901,
              -3333106.205572791,
              -5447034.068989628,
              1933375.1815826453,
              4869.436828416017,
              -1207.8014392920102,
              5497.99220995682,
              31003.539389337115,
              false),
          new Boundary(
              "Gravity turn (S2)",
              504.913955,
              -3151670.637837674,
              -5486373.7149671465,
              2133294.7717129258,
              5146.964712813686,
              -961.9772487808176,
              5538.896202661541,
              29746.96904685945,
              false),
          new Boundary(
              "Parking",
              3263.903725468516,
              3427144.302035798,
              5512257.825177557,
              -1929689.3276434448,
              -5130.9798309742155,
              1066.220194543367,
              -5608.909185243319,
              28690.67277771166,
              false),
          new Boundary(
              "Coasting parking",
              3263.903725468516,
              3427144.302035798,
              5512257.825177557,
              -1929689.3276434448,
              -5130.9798309742155,
              1066.220194543367,
              -5608.909185243319,
              28690.67277771166,
              false),
          new Boundary(
              "GTO injection",
              5850.056278421435,
              -3937387.822402133,
              -5391133.444164422,
              1382191.5154476247,
              5216.96823111405,
              -3071.14845024621,
              7510.032322870913,
              18295.09605103802,
              false),
          new Boundary(
              "S2 separation",
              5850.056278421435,
              -3937387.822402133,
              -5391133.444164422,
              1382191.5154476247,
              5216.96823111405,
              -3071.14845024621,
              7510.032322870913,
              3241.135805750434,
              false),
          new Boundary(
              "Circularization",
              45563.75262513377,
              1.4477851990140544E7,
              2.109910737054924E7,
              -7007966.22194835,
              -2367.473215453983,
              601.5983752474247,
              -2982.2863576775167,
              2060.0330782242377,
              false),
          new Boundary(
              "Trim",
              84203.74036736376,
              2.0737980246809322E7,
              1.60318275255712E7,
              4407262.171280064,
              -964.3861577762874,
              2101.5271697688354,
              -3106.6640945185973,
              2043.730429219713,
              false),
          new Boundary(
              "Plane trim",
              84203.74036736376,
              2.0737980246809322E7,
              1.60318275255712E7,
              4407262.171280064,
              -964.3861577762874,
              2101.5271697688354,
              -3106.6640945185973,
              2043.730429219713,
              false),
          new Boundary(
              "Coasting",
              84203.74036736376,
              2.0737980246809322E7,
              1.60318275255712E7,
              4407262.171280064,
              -964.3861577762874,
              2101.5271697688354,
              -3106.6640945185973,
              2043.730429219713,
              false));

  private static final List<Boundary> POLAR_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              175.1600659596391,
              -4209920.864969113,
              -4807311.52071676,
              801850.4106298211,
              -2.1255093576740673,
              -706.748233619542,
              4084.9208851422404,
              255740.00000000012,
              false),
          new Boundary(
              "Booster separation",
              175.16106595963907,
              -4209920.867091477,
              -4807312.227461402,
              801854.4955501052,
              -2.119218188786045,
              -706.7410496868436,
              4084.9196829695093,
              211740.00000000006,
              false),
          new Boundary(
              "Gravity turn (core)",
              205.19053792713754,
              -4209568.415976575,
              -4828105.401950048,
              942228.4657924277,
              25.16239044851877,
              -679.0487491706973,
              5367.685858425353,
              133650.0,
              false),
          new Boundary(
              "S1 separation",
              207.19053792713754,
              -4209505.714132589,
              -4829449.302321647,
              952961.0476957608,
              37.53699399350618,
              -664.8537506293238,
              5364.891319946136,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              457.1865379271376,
              -3995481.4767886964,
              -4760583.29621808,
              2592083.8690505093,
              1903.7874620272007,
              1481.276390341906,
              8198.256783600202,
              39787.816228502255,
              false),
          new Boundary(
              "Plane trim",
              4509.067836652199,
              7261645.135139437,
              8256473.010080945,
              -42895.626980637615,
              -17.94250154881246,
              -20.39882161973629,
              -5208.367818238307,
              35052.607656864035,
              false));

  private static final List<Boundary> POLAR_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              175.1600659596391,
              -4209920.864969113,
              -4807311.52071676,
              801850.4106298211,
              -2.1255093576740673,
              -706.748233619542,
              4084.9208851422404,
              255740.00000000012,
              false),
          new Boundary(
              "Booster separation",
              175.1600659596391,
              -4209920.864969113,
              -4807311.52071676,
              801850.4106298211,
              -2.1255093576740673,
              -706.748233619542,
              4084.9208851422404,
              211740.00000000006,
              false),
          new Boundary(
              "Gravity turn (core)",
              205.19053792713754,
              -4209568.4159765765,
              -4828105.401950046,
              942228.4657924309,
              25.162390448520828,
              -679.0487491706951,
              5367.685858425293,
              133650.0,
              false),
          new Boundary(
              "S1 separation",
              205.19053792713754,
              -4209568.4159765765,
              -4828105.401950046,
              942228.4657924309,
              25.162390448520828,
              -679.0487491706951,
              5367.685858425293,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              457.1865379271376,
              -3995481.4767884403,
              -4760583.296217787,
              2592083.869050935,
              1903.7874620253228,
              1481.2763903398077,
              8198.256783596942,
              39787.816228502255,
              false),
          new Boundary(
              "Plane trim",
              4509.067836645469,
              7261645.135121741,
              8256473.010060649,
              -42895.62698109188,
              -17.942501551820833,
              -20.398821620360035,
              -5208.367818248491,
              35052.60765685188,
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
   * within 8 km of 20 200 on both passes, with 44 to 50 kg left to the satellite.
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
