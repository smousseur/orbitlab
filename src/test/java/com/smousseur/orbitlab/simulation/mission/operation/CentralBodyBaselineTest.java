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
              91.69902682844237,
              -4137416.2410437153,
              -4853084.904906133,
              590361.4935561995,
              2688.8852914390027,
              -2846.071744000011,
              21.509468606011026,
              208150.0000000001,
              false),
          new Boundary(
              "Booster separation",
              91.70002682844238,
              -4137413.5521552805,
              -4853087.7509741895,
              590361.5150652181,
              2688.8915784433525,
              -2846.064369452663,
              21.508568539599032,
              164150.00000000003,
              false),
          new Boundary(
              "Gravity turn (core)",
              106.32765026780683,
              -4093939.878821344,
              -4898045.986529003,
              590637.5740034485,
              3279.543340850447,
              -3323.279449124892,
              16.193776758176504,
              126150.00000000003,
              false),
          new Boundary(
              "S1 separation",
              108.32765026780683,
              -4087368.395331643,
              -4904677.69901832,
              590668.1661416786,
              3291.9359799692143,
              -3308.430711894869,
              14.398469836102022,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              314.193166,
              -3095792.542556809,
              -5587043.173325904,
              573719.3286670092,
              6700.081211855552,
              -3401.740921361216,
              -196.4325645341704,
              44973.321820127356,
              false),
          new Boundary(
              "Transfert",
              3010.0756256028167,
              3029834.174121582,
              6033613.170216472,
              -598933.8033852195,
              -6842.5800336944185,
              3456.1366830852826,
              202.49793646487373,
              36946.37051364027,
              false),
          new Boundary(
              "Trim",
              8560.050642706214,
              2946115.4064942966,
              6075515.272023132,
              -594814.4457878919,
              -6893.5777193648155,
              3364.0540022491386,
              218.03038591811094,
              36888.03339237904,
              false),
          new Boundary(
              "Coasting",
              15760.050642706214,
              -6684671.24500854,
              1057815.4826664757,
              364347.9644962413,
              -1164.9355347897097,
              -7563.676097449193,
              576.0547812460413,
              36888.03339237904,
              false));

  private static final List<Boundary> LEO_400_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              91.69902682844237,
              -4137416.2410437153,
              -4853084.904906133,
              590361.4935561995,
              2688.8852914390027,
              -2846.071744000011,
              21.509468606011026,
              208150.0000000001,
              false),
          new Boundary(
              "Booster separation",
              91.69902682844237,
              -4137416.2410437153,
              -4853084.904906133,
              590361.4935561995,
              2688.8852914390027,
              -2846.071744000011,
              21.509468606011026,
              164150.00000000003,
              false),
          new Boundary(
              "Gravity turn (core)",
              106.32765026780683,
              -4093939.8788214275,
              -4898045.986528908,
              590637.5740034473,
              3279.543340850654,
              -3323.279449124712,
              16.193776758151394,
              126150.00000000003,
              false),
          new Boundary(
              "S1 separation",
              106.32765026780683,
              -4093939.8788214275,
              -4898045.986528908,
              590637.5740034473,
              3279.543340850654,
              -3323.279449124712,
              16.193776758151394,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              314.193166,
              -3095792.542557205,
              -5587043.173325985,
              573719.3286670407,
              6700.0812118527265,
              -3401.740921361502,
              -196.43256453396384,
              44973.32182012739,
              false),
          new Boundary(
              "Transfert",
              3010.075625603056,
              3029834.174120694,
              6033613.170216907,
              -598933.8033851933,
              -6842.580033694914,
              3456.136683084289,
              202.49793646496508,
              36946.37051362882,
              false),
          new Boundary(
              "Trim",
              8560.050642706956,
              2946115.4064898505,
              6075515.27202534,
              -594814.4457877562,
              -6893.577719363563,
              3364.054002242274,
              218.03038591848423,
              36888.03339241165,
              false),
          new Boundary(
              "Coasting",
              8560.050642706956,
              2946115.4064898505,
              6075515.27202534,
              -594814.4457877562,
              -6893.577719363563,
              3364.054002242274,
              218.03038591848423,
              36888.03339241165,
              false));

  private static final List<Boundary> GEO_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              171.10476717430134,
              -4007612.32210519,
              -4946186.976409382,
              588351.9231488094,
              3644.8588000382847,
              -3287.574541244566,
              -10.46363295173953,
              259590.00000000006,
              false),
          new Boundary(
              "Booster separation",
              171.10576717430132,
              -4007608.677243328,
              -4946190.263980145,
              588351.9126847255,
              3644.864922793034,
              -3287.566984531954,
              -10.464534812452184,
              215590.00000000006,
              false),
          new Boundary(
              "Gravity turn (core)",
              201.1352391417998,
              -3883403.9545059684,
              -5055228.804161088,
              587792.3496138222,
              4703.011014375503,
              -4036.925536770644,
              -27.420576745315657,
              137500.0,
              false),
          new Boundary(
              "S1 separation",
              203.1352391417998,
              -3873986.1249084077,
              -5063287.264154992,
              587735.7139867744,
              4714.813201239846,
              -4021.5311616653253,
              -29.214928715846366,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              371.90139,
              -2890350.319037657,
              -5717281.7067213105,
              569132.4455666109,
              7094.175353456408,
              -3718.735315108881,
              -201.63085428885103,
              66987.70061322619,
              false),
          new Boundary(
              "Parking",
              5606.2169568259515,
              -4901934.7054688055,
              -4612132.433195084,
              623199.1984644087,
              5271.526194479019,
              -5598.639849073327,
              35.4324500134557,
              64393.80822280793,
              false),
          new Boundary(
              "Coasting parking",
              7030.222438304106,
              4868303.909315822,
              -4703877.87761293,
              -0.40706492475442246,
              5320.183303940958,
              5490.971074213237,
              -709.8365198011167,
              64393.80822280793,
              false),
          new Boundary(
              "GTO injection",
              9883.625014471598,
              -5355042.322638731,
              4164449.2027400467,
              70156.82059114626,
              -6520.543154719887,
              -7608.914198103833,
              928.5451449190522,
              31833.54659278752,
              false),
          new Boundary(
              "S2 separation",
              9885.625014471598,
              -5368069.707309299,
              4149220.740765871,
              72013.72936940654,
              -6506.836960766486,
              -7619.540516394762,
              928.3628534432145,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              34285.34051112736,
              3.8205691953026265E7,
              -1.6526503207417231E7,
              -52637.77612361152,
              1019.6413270196019,
              2760.4466442517714,
              1.7558831433481212,
              2614.209391435309,
              false),
          new Boundary(
              "Trim",
              101859.53177367024,
              2.8428893301823515E7,
              -3.114502904164687E7,
              -57594.77714351019,
              2270.6425176497028,
              2072.723181504437,
              0.16920631489025595,
              2473.3347467082363,
              false),
          new Boundary(
              "Plane trim",
              122864.5924117014,
              3.223287353862238E7,
              2.718227607234969E7,
              0.01223486595210943,
              -1982.206909117509,
              2350.5105710737657,
              2.1452713028224935E-7,
              2470.01789087371,
              false),
          new Boundary(
              "Coasting",
              130064.5924117014,
              1.4266103278567841E7,
              3.967773728228646E7,
              -0.6578704491876264,
              -2893.382987424207,
              1040.3489709063506,
              -1.6036689827505235E-4,
              2470.01789087371,
              false));

  private static final List<Boundary> GEO_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              171.10476717430134,
              -4007612.32210519,
              -4946186.976409382,
              588351.9231488094,
              3644.8588000382847,
              -3287.574541244566,
              -10.46363295173953,
              259590.00000000006,
              false),
          new Boundary(
              "Booster separation",
              171.10476717430134,
              -4007612.32210519,
              -4946186.976409382,
              588351.9231488094,
              3644.8588000382847,
              -3287.574541244566,
              -10.46363295173953,
              215590.00000000006,
              false),
          new Boundary(
              "Gravity turn (core)",
              201.1352391417998,
              -3883403.9545059684,
              -5055228.804161085,
              587792.3496138223,
              4703.011014375502,
              -4036.9255367706464,
              -27.42057674531561,
              137500.0,
              false),
          new Boundary(
              "S1 separation",
              201.1352391417998,
              -3883403.9545059684,
              -5055228.804161085,
              587792.3496138223,
              4703.011014375502,
              -4036.9255367706464,
              -27.42057674531561,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              371.90139,
              -2890350.319037603,
              -5717281.706721308,
              569132.4455666066,
              7094.17535345611,
              -3718.735315108892,
              -201.63085428883824,
              66987.70061322619,
              false),
          new Boundary(
              "Parking",
              5606.216956824287,
              -4901934.704729925,
              -4612132.433847286,
              623199.198462297,
              5271.526195706242,
              -5598.639848134939,
              35.43244987012673,
              64393.80822284389,
              false),
          new Boundary(
              "Coasting parking",
              5606.216956824287,
              -4901934.704729925,
              -4612132.433847286,
              623199.198462297,
              5271.526195706242,
              -5598.639848134939,
              35.43244987012673,
              64393.80822284389,
              false),
          new Boundary(
              "GTO injection",
              7113.508670665141,
              5374668.175414537,
              -4142797.902790001,
              -70128.91317383794,
              6486.189503922404,
              7635.71605481485,
              -928.2495619196728,
              31841.71097856664,
              false),
          new Boundary(
              "S2 separation",
              7113.508670665141,
              5374668.175414537,
              -4142797.902790001,
              -70128.91317383794,
              6486.189503922404,
              7635.71605481485,
              -928.2495619196728,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              31515.83849008784,
              -3.827739714483932E7,
              1.6360371063740212E7,
              52514.20782535558,
              -1007.6758200312576,
              -2764.8391839760684,
              -1.7518483955473363,
              2614.3985957925147,
              false),
          new Boundary(
              "Trim",
              99092.42137682182,
              -2.8566159934136737E7,
              3.1019201049842235E7,
              57465.328700568556,
              -2261.4668131244803,
              -2082.72913889832,
              -0.16881652687811366,
              2473.5310995026734,
              false),
          new Boundary(
              "Plane trim",
              120097.55887513453,
              -3.211238860913308E7,
              -2.7324500722030636E7,
              -0.01214534869981776,
              1992.5786630774776,
              -2341.7248719166014,
              -1.93570482134795E-7,
              2470.221316663002,
              false),
          new Boundary(
              "Coasting",
              120097.55887513453,
              -3.211238860913308E7,
              -2.7324500722030636E7,
              -0.01214534869981776,
              1992.5786630774776,
              -2341.7248719166014,
              -1.93570482134795E-7,
              2470.221316663002,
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
              171.32006665737586,
              -4215405.116591027,
              -4810784.728657989,
              799859.7375374301,
              -53.11424018981383,
              -763.8145208851018,
              4070.91468368441,
              255740.00281153535,
              false),
          new Boundary(
              "Booster separation",
              171.32106665737584,
              -4215405.169702127,
              -4810785.492468925,
              799863.8084515159,
              -53.10795820665189,
              -763.8073515984009,
              4070.913487812207,
              211740.00000000006,
              false),
          new Boundary(
              "Gravity turn (core)",
              201.3505386248743,
              -4216656.618801616,
              -4833374.476614269,
              939799.5479516777,
              -30.877364099512832,
              -741.8154092862842,
              5352.5681222055455,
              133650.0,
              false),
          new Boundary(
              "S1 separation",
              203.3505386248743,
              -4216706.022737628,
              -4834843.948824211,
              950501.9121980534,
              -18.529116835835467,
              -727.6590291740903,
              5349.791463437389,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              453.3465386248743,
              -4018141.0614787624,
              -4783453.300767362,
              2586523.3394649453,
              1834.900394832455,
              1402.7003949709165,
              8191.236520155364,
              39787.81622850226,
              false),
          new Boundary(
              "Plane trim",
              4558.946522480272,
              7215045.412089395,
              8199311.304456884,
              -49917.525059474385,
              -21.02529430355571,
              -23.89117379059212,
              -5243.862208072366,
              34314.55085232231,
              false));

  private static final List<Boundary> POLAR_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              171.32006665737586,
              -4215405.116591027,
              -4810784.728657989,
              799859.7375374301,
              -53.11424018981383,
              -763.8145208851018,
              4070.91468368441,
              255740.00281153535,
              false),
          new Boundary(
              "Booster separation",
              171.32006665737586,
              -4215405.116591027,
              -4810784.728657989,
              799859.7375374301,
              -53.11424018981383,
              -763.8145208851018,
              4070.91468368441,
              211740.00000000006,
              false),
          new Boundary(
              "Gravity turn (core)",
              201.3505386248743,
              -4216656.618801616,
              -4833374.476614268,
              939799.5479516796,
              -30.87736409950875,
              -741.8154092862819,
              5352.568122205512,
              133650.0,
              false),
          new Boundary(
              "S1 separation",
              201.3505386248743,
              -4216656.618801616,
              -4833374.476614268,
              939799.5479516796,
              -30.87736409950875,
              -741.8154092862819,
              5352.568122205512,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              453.3465386248743,
              -4018141.061478437,
              -4783453.300766989,
              2586523.3394654994,
              1834.900394830088,
              1402.700394968263,
              8191.236520151223,
              39787.81622850227,
              false),
          new Boundary(
              "Plane trim",
              4558.946518892213,
              7215045.413857047,
              8199311.304924694,
              -49917.50636734021,
              -21.02528835403142,
              -23.891167022116782,
              -5243.862207205627,
              34314.5508771804,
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
