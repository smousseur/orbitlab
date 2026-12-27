package com.smousseur.orbitlab.simulation.mission.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.maneuver.GravityTurnManeuver;
import com.smousseur.orbitlab.simulation.mission.optimizer.OptimizationResult;
import com.smousseur.orbitlab.simulation.mission.runtime.StageChainRunner;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticPlaneTrimAtNodeStage;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.GravityTurnFirstBurnStage;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.GravityTurnSecondBurnStage;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropellantBudget;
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
 *       This is the optimization pass, minus CMA-ES.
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
 * <p><b>Fixed variables, never an optimizer output.</b> No CMA-ES runs here. Only the gravity turn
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
 * compared at strict {@code double} equality, and a lunar propagation earlier in the same JVM moves
 * them by the last bit through Orekit's shared time caches. {@code gateTest} forks one JVM per
 * class, which removes the contamination; {@code test} runs everything in one JVM and excludes this
 * class. It carried {@code @Disabled("To be run only standalone")} from 2026-08-31 to PHY-8 / L0,
 * which had the same effect and no way to run it.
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

  private static final double MEO_PARKING_ALTITUDE = 400_000.0;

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
              -4129652.090532052,
              -4858686.919428472,
              590246.4002385554,
              2739.185622737817,
              -2796.1469865723757,
              14.914747522495219,
              208150.00000000003,
              false),
          new Boundary(
              "Booster separation",
              96.49834695879036,
              -4129649.3513432904,
              -4858689.715571766,
              590246.4151528528,
              2739.1919002235322,
              -2796.1396008324136,
              14.913847304685278,
              164150.00000000003,
              false),
          new Boundary(
              "Gravity turn (core)",
              111.12597039815482,
              -4085403.992351387,
              -4902885.10040194,
              590421.488479406,
              3334.8368963145317,
              -3268.7801990112666,
              8.967248688190445,
              126150.0,
              false),
          new Boundary(
              "S1 separation",
              113.12597039815482,
              -4078721.9372084844,
              -4909407.787211559,
              590437.6267054213,
              3347.214156251415,
              -3253.904172676465,
              7.171073252226229,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              314.193166,
              -3107037.9492456513,
              -5562970.638372003,
              572801.1618577616,
              6651.699714214198,
              -3319.688918173303,
              -198.93739913813135,
              46352.62045810633,
              false),
          new Boundary(
              "Transfert",
              3016.2452982696414,
              2964372.921522456,
              6066237.302468783,
              -596929.3323002602,
              -6879.184452748925,
              3382.2473591257426,
              209.7897994957638,
              36671.926201393755,
              false),
          new Boundary(
              "Trim",
              8566.04885848894,
              2881345.2116319775,
              6106704.662352974,
              -592701.008838998,
              -6928.579749064119,
              3290.8866513030257,
              225.15037888696446,
              36613.98212899605,
              false),
          new Boundary(
              "Coasting",
              15766.04885848894,
              -6695217.149208039,
              986863.6212425205,
              369687.30612701306,
              -1084.5427511854725,
              -7575.960925765288,
              571.6018897923052,
              36613.98212899605,
              false));

  private static final List<Boundary> LEO_400_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              96.49734695879036,
              -4129652.090532052,
              -4858686.919428472,
              590246.4002385554,
              2739.185622737817,
              -2796.1469865723757,
              14.914747522495219,
              208150.00000000003,
              false),
          new Boundary(
              "Booster separation",
              96.49734695879036,
              -4129652.090532052,
              -4858686.919428472,
              590246.4002385554,
              2739.185622737817,
              -2796.1469865723757,
              14.914747522495219,
              164150.00000000003,
              false),
          new Boundary(
              "Gravity turn (core)",
              111.12597039815482,
              -4085403.992351489,
              -4902885.100401824,
              590421.4884794052,
              3334.8368963147677,
              -3268.780199011058,
              8.967248688161407,
              126150.00000000001,
              false),
          new Boundary(
              "S1 separation",
              111.12597039815482,
              -4085403.992351489,
              -4902885.100401824,
              590421.4884794052,
              3334.8368963147677,
              -3268.780199011058,
              8.967248688161407,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              314.193166,
              -3107037.9492453462,
              -5562970.638372105,
              572801.1618577502,
              6651.699714208578,
              -3319.6889181726983,
              -198.93739913780811,
              46352.620458106336,
              false),
          new Boundary(
              "Transfert",
              3016.2452982702657,
              2964372.921517425,
              6066237.302471245,
              -596929.3323001048,
              -6879.184452753155,
              3382.2473591207813,
              209.78979949631486,
              36671.92620134301,
              false),
          new Boundary(
              "Trim",
              8566.048858491971,
              2881345.211634351,
              6106704.662351805,
              -592701.0088390751,
              -6928.579749060577,
              3290.8866513046773,
              225.1503788865679,
              36613.98212898962,
              false),
          new Boundary(
              "Coasting",
              8566.048858491971,
              2881345.211634351,
              6106704.662351805,
              -592701.0088390751,
              -6928.579749060577,
              3290.8866513046773,
              225.1503788865679,
              36613.98212898962,
              false));

  private static final List<Boundary> GEO_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              174.94478628699534,
              -3999853.2158439537,
              -4944065.657099101,
              587712.1404312882,
              3707.0914357364168,
              -3236.5131294703847,
              -17.926756046686123,
              259590.00000000015,
              false),
          new Boundary(
              "Booster separation",
              174.94578628699531,
              -3999849.508749453,
              -4944068.893608442,
              587712.1225040803,
              3707.097565512313,
              -3236.5055526679434,
              -17.927659715683948,
              215590.00000000006,
              false),
          new Boundary(
              "Gravity turn (core)",
              204.97525825449378,
              -3873684.744866821,
              -5051487.168328382,
              586916.5520801746,
              4771.5768039667155,
              -3979.6976890919595,
              -35.71890839068279,
              137500.0,
              false),
          new Boundary(
              "S1 separation",
              206.97525825449378,
              -3864129.763633187,
              -5059431.11913869,
              586843.3148917903,
              4783.399108010385,
              -3964.249671663311,
              -37.51817263924029,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              371.90139,
              -2895694.5700275763,
              -5688615.807044593,
              567523.658217188,
              7103.66339314084,
              -3654.190945505564,
              -206.67147728227968,
              68091.53132649034,
              false),
          new Boundary(
              "Parking",
              5727.422807590359,
              -3439564.87891259,
              -5786020.697989883,
              607565.5732895688,
              6601.860379014658,
              -3941.583229460775,
              -161.64003984618944,
              65856.82040715392,
              false),
          new Boundary(
              "Coasting parking",
              6905.496091616011,
              4864084.502118574,
              -4703396.9703456,
              -2.1827872842550278E-10,
              5325.047194291293,
              5491.310784802016,
              -710.1811131517995,
              65856.82040715392,
              false),
          new Boundary(
              "GTO injection",
              9760.845287436336,
              -5366841.584146213,
              4154873.6910007866,
              71798.69052867073,
              -6509.993288426408,
              -7614.093354551787,
              928.1912440033049,
              32544.590874713198,
              false),
          new Boundary(
              "S2 separation",
              9762.845287436336,
              -5379847.860048073,
              4139634.911506913,
              73654.88758809498,
              -6496.27809726928,
              -7624.678872182863,
              928.0050376222097,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              34161.63394013259,
              3.8199553916813776E7,
              -1.6541482459278647E7,
              -52738.34638438038,
              1020.8037313698733,
              2760.0617046874727,
              1.75872266555701,
              2614.3850976203216,
              false),
          new Boundary(
              "Trim",
              101740.49055812987,
              2.8417641765989438E7,
              -3.1155292975825943E7,
              -57701.849381739376,
              2271.391117502987,
              2071.9030171558875,
              0.16946805700612927,
              2473.55434332055,
              false),
          new Boundary(
              "Plane trim",
              122745.74173035611,
              3.2242310927189723E7,
              2.7171082886946764E7,
              0.012295232154741598,
              -1981.3905719510972,
              2351.1986541528345,
              2.1799595550930917E-7,
              2470.2310626784247,
              false),
          new Boundary(
              "Coasting",
              129945.74173035611,
              1.427988104537455E7,
              3.967278175829196E7,
              -0.656563237974538,
              -2893.021497255463,
              1041.3535869796162,
              -1.600373130887519E-4,
              2470.2310626784247,
              false));

  private static final List<Boundary> GEO_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              174.94478628699534,
              -3999853.2158439537,
              -4944065.657099101,
              587712.1404312882,
              3707.0914357364168,
              -3236.5131294703847,
              -17.926756046686123,
              259590.00000000015,
              false),
          new Boundary(
              "Booster separation",
              174.94478628699534,
              -3999853.2158439537,
              -4944065.657099101,
              587712.1404312882,
              3707.0914357364168,
              -3236.5131294703847,
              -17.926756046686123,
              215590.00000000006,
              false),
          new Boundary(
              "Gravity turn (core)",
              204.97525825449378,
              -3873684.7448668205,
              -5051487.168328383,
              586916.5520801741,
              4771.576803966717,
              -3979.6976890919586,
              -35.718908390683275,
              137500.0,
              false),
          new Boundary(
              "S1 separation",
              204.97525825449378,
              -3873684.7448668205,
              -5051487.168328383,
              586916.5520801741,
              4771.576803966717,
              -3979.6976890919586,
              -35.718908390683275,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              371.90139,
              -2895694.570027529,
              -5688615.807044585,
              567523.6582171832,
              7103.663393140599,
              -3654.1909455055675,
              -206.6714772822712,
              68091.53132649038,
              false),
          new Boundary(
              "Parking",
              5727.4228075889605,
              -3439564.880120611,
              -5786020.6973292455,
              607565.5733238652,
              6601.860378416231,
              -3941.5832303476973,
              -161.64003974766433,
              65856.82040712927,
              false),
          new Boundary(
              "Coasting parking",
              5727.4228075889605,
              -3439564.880120611,
              -5786020.6973292455,
              607565.5733238652,
              6601.860378416231,
              -3941.5832303476973,
              -161.64003974766433,
              65856.82040712927,
              false),
          new Boundary(
              "GTO injection",
              6990.729163154451,
              5382131.490519753,
              -4128854.665636216,
              -71780.84443756621,
              6478.639514520332,
              7644.9433881845025,
              -928.3649987741102,
              32570.12223523788,
              false),
          new Boundary(
              "S2 separation",
              6990.729163154451,
              5382131.490519753,
              -4128854.665636216,
              -71780.84443756621,
              6478.639514520332,
              7644.9433881845025,
              -928.3649987741102,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              31390.242722322517,
              -3.827113948647315E7,
              1.6373978119742861E7,
              52409.78607812933,
              -1008.5704687765013,
              -2764.4733018551246,
              -1.7489615383027906,
              2614.1482154175137,
              false),
          new Boundary(
              "Trim",
              98961.51870105049,
              -2.855303587277891E7,
              3.10312820515534E7,
              57354.332896249405,
              -2262.3475495645885,
              -2081.7723600718423,
              -0.1685402354292326,
              2473.239148921921,
              false),
          new Boundary(
              "Plane trim",
              119966.46867134176,
              -3.2124313979545932E7,
              -2.731047553761101E7,
              -0.012082700135131574,
              1991.5561054452537,
              -2342.5947357775112,
              -1.906334956558453E-7,
              2469.936110747063,
              false),
          new Boundary(
              "Coasting",
              119966.46867134176,
              -3.2124313979545932E7,
              -2.731047553761101E7,
              -0.012082700135131574,
              1991.5561054452537,
              -2342.5947357775112,
              -1.906334956558453E-7,
              2469.936110747063,
              false));

  private static final List<Boundary> MEO_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              130.01395054861578,
              -4181147.0239757053,
              -4849056.837177314,
              693171.5898373628,
              990.8168896003506,
              -2101.691655150398,
              2465.6417599080482,
              198831.8620316959,
              false),
          new Boundary(
              "Booster separation",
              130.0149505486158,
              -4181146.0331556913,
              -4849058.938865346,
              693174.055478603,
              990.8231381561349,
              -2101.684408386968,
              2465.6407205982896,
              154831.86203169587,
              false),
          new Boundary(
              "Gravity turn (core)",
              479.9880107334525,
              -3242839.325101181,
              -5393940.7344444515,
              1962744.225255426,
              5031.583144255974,
              -934.5657898969802,
              5388.078694684702,
              44003.53938933713,
              false),
          new Boundary(
              "S1 separation",
              484.9880107334525,
              -3217625.113449188,
              -5398519.658635045,
              1989650.1985776117,
              5054.073117599737,
              -896.9971438943041,
              5374.278795276398,
              30003.539389337115,
              false),
          new Boundary(
              "Gravity turn (S2)",
              504.913955,
              -3115260.536771893,
              -5415027.891585052,
              2097083.4244698456,
              5220.674652206111,
              -759.3504184287041,
              5408.6584740586,
              29203.27637663899,
              false),
          new Boundary(
              "Parking",
              3249.913386399196,
              2722136.6615743036,
              5611375.012554329,
              -2652458.757283245,
              -5536.11797098791,
              337.2460150105146,
              -5296.002562648084,
              27125.939826768223,
              false),
          new Boundary(
              "Coasting parking",
              5620.332239876923,
              -4862164.220426754,
              -4789911.363909742,
              3.6961864680051804E-9,
              3371.413073420703,
              -3256.7728816400177,
              6003.094956457142,
              27125.939826768223,
              false),
          new Boundary(
              "GTO injection",
              8526.41303522701,
              3991197.903329069,
              5343218.1232366795,
              -1311773.7122576302,
              -5176.802439511966,
              3153.731708676675,
              -7526.420475303026,
              17316.159888155275,
              false),
          new Boundary(
              "S2 separation",
              8531.41303522701,
              3965250.6695836056,
              5358901.881180704,
              -1349384.7324156936,
              -5202.055141082468,
              3119.76626145148,
              -7517.950526704407,
              3241.135805750434,
              false),
          new Boundary(
              "Circularization",
              48233.47855535031,
              -1.4517120701275835E7,
              -2.1062793331501413E7,
              7035015.539790626,
              2368.4968859804544,
              -604.2231987407574,
              2980.7622074903757,
              2058.735567624035,
              false),
          new Boundary(
              "Trim",
              86870.8389230675,
              -2.077247428675083E7,
              -1.5997551442504339E7,
              -4369510.148743448,
              963.6824313984226,
              -2100.1722355314932,
              3107.7919237929013,
              2042.3282845707765,
              false),
          new Boundary(
              "Plane trim",
              86870.8389230675,
              -2.077247428675083E7,
              -1.5997551442504339E7,
              -4369510.148743448,
              963.6824313984226,
              -2100.1722355314932,
              3107.7919237929013,
              2042.3282845707765,
              false),
          new Boundary(
              "Coasting",
              94070.8389230675,
              -4619504.636204656,
              -2.0470448552200124E7,
              1.6314137703086274E7,
              3103.997702745678,
              973.6657642683572,
              2100.846020256155,
              2042.3282845707765,
              false));

  private static final List<Boundary> MEO_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              130.01395054861578,
              -4181147.0239757053,
              -4849056.837177314,
              693171.5898373628,
              990.8168896003506,
              -2101.691655150398,
              2465.6417599080482,
              198831.8620316959,
              false),
          new Boundary(
              "Booster separation",
              130.01395054861578,
              -4181147.0239757053,
              -4849056.837177314,
              693171.5898373628,
              990.8168896003506,
              -2101.691655150398,
              2465.6417599080482,
              154831.86203169587,
              false),
          new Boundary(
              "Gravity turn (core)",
              479.9880107334525,
              -3242839.3251011847,
              -5393940.73444445,
              1962744.2252554232,
              5031.583144255949,
              -934.5657898969805,
              5388.078694684698,
              44003.539389337115,
              false),
          new Boundary(
              "S1 separation",
              479.9880107334525,
              -3242839.3251011847,
              -5393940.73444445,
              1962744.2252554232,
              5031.583144255949,
              -934.5657898969805,
              5388.078694684698,
              30003.539389337115,
              false),
          new Boundary(
              "Gravity turn (S2)",
              504.913955,
              -3115260.5367718977,
              -5415027.89158505,
              2097083.4244698423,
              5220.674652206088,
              -759.3504184287056,
              5408.658474058595,
              29203.27637663899,
              false),
          new Boundary(
              "Parking",
              3249.913386399198,
              2722136.6615744005,
              5611375.012554257,
              -2652458.757283089,
              -5536.117970988022,
              337.24601501052075,
              -5296.002562648212,
              27125.93982676736,
              false),
          new Boundary(
              "Coasting parking",
              3249.913386399198,
              2722136.6615744005,
              5611375.012554257,
              -2652458.757283089,
              -5536.117970988022,
              337.24601501052075,
              -5296.002562648212,
              27125.93982676736,
              false),
          new Boundary(
              "GTO injection",
              5810.155184285311,
              -4036433.9600865054,
              -5419197.832796609,
              1316606.7270726345,
              5139.719306497465,
              -3122.569156831722,
              7469.939355475307,
              17093.041817806286,
              false),
          new Boundary(
              "S2 separation",
              5810.155184285311,
              -4036433.9600865054,
              -5419197.832796609,
              1316606.7270726345,
              5139.719306497465,
              -3122.569156831722,
              7469.939355475307,
              3241.135805750434,
              false),
          new Boundary(
              "Circularization",
              45641.193373192895,
              1.4484051463708503E7,
              2.1098284440259486E7,
              -7001909.637268221,
              -2366.9689238662745,
              603.8895704668656,
              -2984.0603632374077,
              2066.235669641908,
              false),
          new Boundary(
              "Trim",
              84264.6671566686,
              2.0805402854273323E7,
              1.588074963734417E7,
              4627675.339500492,
              -933.0096593695961,
              2125.65425136455,
              -3099.8965534364866,
              2050.9360429989592,
              false),
          new Boundary(
              "Plane trim",
              84264.6671566686,
              2.0805402854273323E7,
              1.588074963734417E7,
              4627675.339500492,
              -933.0096593695961,
              2125.65425136455,
              -3099.8965534364866,
              2050.9360429989592,
              false),
          new Boundary(
              "Coasting",
              84264.6671566686,
              2.0805402854273323E7,
              1.588074963734417E7,
              4627675.339500492,
              -933.0096593695961,
              2125.65425136455,
              -3099.8965534364866,
              2050.9360429989592,
              false));

  private static final List<Boundary> POLAR_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              175.1600659596391,
              -4209920.8700563,
              -4807311.526483009,
              801850.4264483777,
              -2.125538891868203,
              -706.7482661279922,
              4084.920826947977,
              255740.00333821998,
              false),
          new Boundary(
              "Booster separation",
              175.16106595963907,
              -4209920.872178693,
              -4807312.233227683,
              801854.5113686036,
              -2.119247723000764,
              -706.7410821953174,
              4084.919624775227,
              211740.00000000006,
              false),
          new Boundary(
              "Gravity turn (core)",
              205.19053792713754,
              -4209568.421933881,
              -4828105.40867405,
              942228.4798638349,
              25.162362119771014,
              -679.048780351954,
              5367.6858002711315,
              133650.0,
              false),
          new Boundary(
              "S1 separation",
              207.19053792713754,
              -4209505.720146599,
              -4829449.309108064,
              952961.0616508325,
              37.5369656193064,
              -664.8537818630496,
              5364.891261764863,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              457.1865379271376,
              -3995481.4905268946,
              -4760583.311567211,
              2592083.8684931663,
              1903.7874273301302,
              1481.2763515467427,
              8198.25672773225,
              39787.816228502226,
              false),
          new Boundary(
              "Plane trim",
              4509.067758920844,
              7261644.910766582,
              8256472.75258444,
              -42895.63273975452,
              -17.942504606228397,
              -20.398825089539695,
              -5208.3679545528785,
              35052.607144960435,
              false));

  private static final List<Boundary> POLAR_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              175.1600659596391,
              -4209920.8700563,
              -4807311.526483009,
              801850.4264483777,
              -2.125538891868203,
              -706.7482661279922,
              4084.920826947977,
              255740.00333821998,
              false),
          new Boundary(
              "Booster separation",
              175.1600659596391,
              -4209920.8700563,
              -4807311.526483009,
              801850.4264483777,
              -2.125538891868203,
              -706.7482661279922,
              4084.920826947977,
              211740.00000000006,
              false),
          new Boundary(
              "Gravity turn (core)",
              205.19053792713754,
              -4209568.421933884,
              -4828105.408674052,
              942228.4798638382,
              25.16236211977015,
              -679.0487803519535,
              5367.685800271072,
              133650.0,
              false),
          new Boundary(
              "S1 separation",
              205.19053792713754,
              -4209568.421933884,
              -4828105.408674052,
              942228.4798638382,
              25.16236211977015,
              -679.0487803519535,
              5367.685800271072,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              457.1865379271376,
              -3995481.4905266417,
              -4760583.311566918,
              2592083.868493592,
              1903.787427328243,
              1481.2763515446366,
              8198.256727728993,
              39787.816228502255,
              false),
          new Boundary(
              "Plane trim",
              4509.0677589141405,
              7261644.910748947,
              8256472.752564183,
              -42895.632740205096,
              -17.942504604719545,
              -20.39882508958757,
              -5208.36795456323,
              35052.60714490151,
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
   * <p><b>RE-RECORDED again at PHY-8, closing the L3 fallout.</b> {@code PropellantBudget} now
   * reserves 1 300 m/s of insertion ΔV on the top stage, and this is the one profile of the four
   * that reads its loads from the budget — {@link #meoSpec()} calls {@code loadsForHighOrbit},
   * where the LEO and polar fixtures fly hand-written loads and the GEO one the historical
   * constructor. Those three are therefore untouched, and that is the witness: 204 lines moved
   * here, none anywhere else in this file, and no boundary gained or lost.
   *
   * <p>The reserve exists because the Falcon Heavy's throttled core hands over with more energy
   * than an upper stage sized on the ideal ΔV chain can correct — measured at 448 m/s aboard
   * against the ~1 300 the transfer asked for. See {@code PropellantBudget.TOP_STAGE_INSERTION_-
   * RESERVE_DV} for why it is added rather than floored.
   *
   * <p><b>RE-RECORDED a third time, from the circularization on.</b> The satellite used to give it
   * in one burn over 77° of its orbit, and ended the Trim with a dry tank, its perigee short of the
   * target. It now burns at two apogees and keeps 42 kg; the nine boundaries before are untouched.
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
    return MissionComposer.compose(meoSpec(), OptimizationType.FAST);
  }

  private static Mission polarMission(LaunchPlane plane) {
    return MissionComposer.compose(polarSpec(plane), OptimizationType.FAST);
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
   * each. No CMA-ES runs; the variables are the fixed literals, so what remains is exactly the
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

  /** A copy of {@code MeoMissionTest}'s hand-built spec: Ariane 64 to 20 200 km at 55°. */
  private static MissionSpec.EarthOrbit meoSpec() {
    PayloadModel model = Payloads.GEO_SAT;
    double payloadDryMass = model.defaultDryMass();
    LaunchPlane plane = LaunchPlane.ofDegrees(MEO_INCLINATION_DEG, NodeBranch.ASCENDING);
    double azimuth = plane.launchAzimuth(FastMath.toRadians(LAT));

    PropellantBudget.SizedLoads loads =
        PropellantBudget.loadsForHighOrbit(
            Launchers.ARIANE_64,
            model,
            payloadDryMass,
            MEO_PARKING_ALTITUDE,
            MEO_ALTITUDE,
            LAT,
            0.0,
            azimuth);
    Spacecraft payload = model.toSpacecraft(payloadDryMass, loads.payloadLoad());

    return new MissionSpec.EarthOrbit(
        "MEO Galileo",
        new LaunchConfiguration(Launchers.ARIANE_64, loads.launcherLoads(), payload, model.id()),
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
