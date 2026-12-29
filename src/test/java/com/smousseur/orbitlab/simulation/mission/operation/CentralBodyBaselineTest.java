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
  //
  // All eighty were measured again when the launchers began to carry their fairing, and the core of
  // the Ariane 64 to keep the propellant it does not burn. The variables are kept. The final orbits
  // of the LEO, GEO and MEO profiles hold to 0.1 km. The LEO ends 281 kg lighter. On the REPLAY
  // pass, the upper stage is released with 280 kg less on the GEO profile and 1 240 on the MEO.
  // The polar profile, whose ascent is frozen and never circularized, climbs 270 km less high.
  //
  // The fifty-four of the Falcon Heavy were measured again when its core and its boosters each got
  // their own thrust: the core goes down to 51 % from 15 s on, the boosters to 70 % while the air
  // is at its thickest. The variables are kept. The final orbits of the LEO and GEO profiles hold
  // to 0.1 km. On the REPLAY pass, the LEO ends 456 kg heavier and the upper stage is released with
  // 1 046 kg more on the GEO profile. The polar profile, whose ascent is frozen, ends 4.5 t lighter
  // and 823 km higher. The twenty-six of the Ariane 64 did not move by a bit.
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
              88.52291835277752,
              -4187533.4781076727,
              -4854895.885854223,
              593660.5566143888,
              1972.9727039708323,
              -2796.543971946706,
              63.50590464581713,
              228428.58636568632,
              false),
          new Boundary(
              "Booster separation",
              88.52391835277753,
              -4187531.5051318374,
              -4854898.682394564,
              593660.620119848,
              1972.978966295668,
              -2796.53671154815,
              63.50501392278205,
              184428.58389715038,
              false),
          new Boundary(
              "Gravity turn (core)",
              118.48949143097148,
              -4113704.1599158924,
              -4945684.750806002,
              595099.9417568385,
              3007.540887011983,
              -3304.2391934002676,
              31.983047890501027,
              127850.0,
              false),
          new Boundary(
              "S1 separation",
              120.48949143097148,
              -4107676.905661883,
              -4952278.581170308,
              595162.1402912565,
              3019.7092420725558,
              -3289.5893044928093,
              30.215623629910485,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              284.941688,
              -3412204.3265055954,
              -5484188.234007265,
              586843.5890154188,
              5603.440308720296,
              -3244.0815761160256,
              -137.5290877252952,
              56877.76611817745,
              false),
          new Boundary(
              "Transfert",
              3274.844363174332,
              1234549.4689059984,
              6643982.037233464,
              -524993.4223584344,
              -7524.752975031655,
              1428.2698723543901,
              380.68895039637755,
              35948.68504409805,
              false),
          new Boundary(
              "Trim",
              8823.942005380315,
              1147906.2640982538,
              6660305.691753572,
              -517585.8840316772,
              -7547.1399267891,
              1331.2502668884001,
              393.9741676440532,
              35890.94781910769,
              false),
          new Boundary(
              "Coasting",
              16023.942005380315,
              -6708727.6052809665,
              -830510.4106825611,
              488652.9439387735,
              973.3607465916346,
              -7599.907465104885,
              439.0281183824383,
              35890.94781910769,
              false));

  private static final List<Boundary> LEO_400_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              88.52291835277752,
              -4187533.4781076727,
              -4854895.885854223,
              593660.5566143888,
              1972.9727039708323,
              -2796.543971946706,
              63.50590464581713,
              228428.58636568632,
              false),
          new Boundary(
              "Booster separation",
              88.52291835277752,
              -4187533.4781076727,
              -4854895.885854223,
              593660.5566143888,
              1972.9727039708323,
              -2796.543971946706,
              63.50590464581713,
              184428.58389715038,
              false),
          new Boundary(
              "Gravity turn (core)",
              118.48949143097148,
              -4113704.1599158947,
              -4945684.750806003,
              595099.9417568385,
              3007.5408870119822,
              -3304.2391934002694,
              31.98304789050074,
              127850.0,
              false),
          new Boundary(
              "S1 separation",
              118.48949143097148,
              -4113704.1599158947,
              -4945684.750806003,
              595099.9417568385,
              3007.5408870119822,
              -3304.2391934002694,
              31.98304789050074,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              284.941688,
              -3412204.3265054305,
              -5484188.234007306,
              586843.5890154109,
              5603.440308719452,
              -3244.081576115789,
              -137.5290877252575,
              56877.766118177475,
              false),
          new Boundary(
              "Transfert",
              3274.8443631745563,
              1234549.4689038298,
              6643982.037233871,
              -524993.4223583236,
              -7524.752975032108,
              1428.2698723519393,
              380.6889503965697,
              35948.685044089434,
              false),
          new Boundary(
              "Trim",
              8823.942005380484,
              1147906.2640964151,
              6660305.691753907,
              -517585.8840315816,
              -7547.13992679106,
              1331.2502668865973,
              393.9741676442944,
              35890.947819081826,
              false),
          new Boundary(
              "Coasting",
              8823.942005380484,
              1147906.2640964151,
              6660305.691753907,
              -517585.8840315816,
              -7547.13992679106,
              1331.2502668865973,
              393.9741676442944,
              35890.947819081826,
              false));

  private static final List<Boundary> GEO_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              176.77573155957336,
              -4047071.142578615,
              -4936570.662630691,
              590202.3997811618,
              3177.898328302075,
              -2788.7599497105716,
              -14.576012366800317,
              328689.8388733647,
              false),
          new Boundary(
              "Booster separation",
              176.77673155957334,
              -4047067.96467722,
              -4936573.451386901,
              590202.3852047008,
              3177.9044605865142,
              -2788.752469591361,
              -14.576909624475725,
              284689.83887336456,
              false),
          new Boundary(
              "Gravity turn (core)",
              230.7144348006632,
              -3830356.725765569,
              -5112852.982434754,
              588267.6832428202,
              5048.848397046529,
              -3915.9926323087793,
              -58.0131945743828,
              139200.0,
              false),
          new Boundary(
              "S1 separation",
              232.7144348006632,
              -3820247.457905677,
              -5120669.500973001,
              588149.872502599,
              5060.41419277815,
              -3900.522203389809,
              -59.79745843622202,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              351.203004,
              -3132226.5842605755,
              -5570571.984161543,
              574584.1984441024,
              6601.836984688588,
              -3704.8800530433955,
              -171.5427185557178,
              81440.21691457511,
              false),
          new Boundary(
              "Parking",
              3054.1279476164327,
              2978683.347014578,
              6036667.282437159,
              -595409.3207475132,
              -6886.654318632673,
              3418.3898762160334,
              212.287684770661,
              69858.59496747525,
              false),
          new Boundary(
              "Coasting parking",
              4167.0884592443645,
              -4881938.2870548535,
              4682227.457882966,
              0.6382233425877075,
              -5303.702672633732,
              -5514.460746956203,
              710.3439676859899,
              69858.59496747525,
              false),
          new Boundary(
              "GTO injection",
              7027.33684489432,
              5415064.3872377705,
              -4096895.747494491,
              -76338.54937492422,
              6446.0079375618825,
              7664.896152725433,
              -927.5741993946064,
              34508.38035681048,
              false),
          new Boundary(
              "S2 separation",
              7029.33684489432,
              5427942.588682908,
              -4081555.525028999,
              -78193.50111738476,
              6432.189121643422,
              7675.318977682738,
              -927.3767684167834,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              31423.55319292289,
              -3.826491452796457E7,
              1.6389969346704924E7,
              52793.09970646749,
              -1009.9025986067351,
              -2764.107557575514,
              -1.7603143355577573,
              2614.4032728052944,
              false),
          new Boundary(
              "Trim",
              99004.74326161502,
              -2.853978459084552E7,
              3.1043460223205585E7,
              57765.13693431064,
              -2263.236310945759,
              -2080.8067903428687,
              -0.16961147542763402,
              2473.606892809525,
              false),
          new Boundary(
              "Plane trim",
              120010.21426279665,
              -3.2134926548284225E7,
              -2.729799112259312E7,
              -0.01233624203551642,
              1990.6454864631696,
              -2343.3683747321525,
              -2.009027832983179E-7,
              2470.279842540139,
              false),
          new Boundary(
              "Coasting",
              127210.21426279665,
              -1.412334307937833E7,
              -3.972876944865269E7,
              0.6921574108618262,
              2897.1051848452184,
              -1029.9382969933251,
              1.6956615498248866E-4,
              2470.279842540139,
              false));

  private static final List<Boundary> GEO_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              176.77573155957336,
              -4047071.142578615,
              -4936570.662630691,
              590202.3997811618,
              3177.898328302075,
              -2788.7599497105716,
              -14.576012366800317,
              328689.8388733647,
              false),
          new Boundary(
              "Booster separation",
              176.77573155957336,
              -4047071.142578615,
              -4936570.662630691,
              590202.3997811618,
              3177.898328302075,
              -2788.7599497105716,
              -14.576012366800317,
              284689.83887336456,
              false),
          new Boundary(
              "Gravity turn (core)",
              230.7144348006632,
              -3830356.7257655435,
              -5112852.982434785,
              588267.68324282,
              5048.8483970464795,
              -3915.9926323087916,
              -58.01319457437749,
              139200.00000000003,
              false),
          new Boundary(
              "S1 separation",
              230.7144348006632,
              -3830356.7257655435,
              -5112852.982434785,
              588267.68324282,
              5048.8483970464795,
              -3915.9926323087916,
              -58.01319457437749,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              351.203004,
              -3132226.5842605634,
              -5570571.984161577,
              574584.1984441034,
              6601.836984688566,
              -3704.880053043409,
              -171.54271855571062,
              81440.21691457511,
              false),
          new Boundary(
              "Parking",
              3054.12794761644,
              2978683.3470146074,
              6036667.282437165,
              -595409.3207475159,
              -6886.654318632322,
              3418.389876215901,
              212.2876847706426,
              69858.59496748308,
              false),
          new Boundary(
              "Coasting parking",
              3054.12794761644,
              2978683.3470146074,
              6036667.282437165,
              -595409.3207475159,
              -6886.654318632322,
              3418.389876215901,
              212.2876847706426,
              69858.59496748308,
              false),
          new Boundary(
              "GTO injection",
              4257.614492423125,
              -5428246.406879839,
              4068579.0763030173,
              76227.03740906918,
              -6415.54018070146,
              -7697.544642333881,
              928.068257720958,
              34543.92150849218,
              false),
          new Boundary(
              "S2 separation",
              4257.614492423125,
              -5428246.406879839,
              4068579.0763030173,
              76227.03740906918,
              -6415.54018070146,
              -7697.544642333881,
              928.068257720958,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              28651.714389016663,
              3.833662883167191E7,
              -1.6219464607816601E7,
              -52325.95127508973,
              997.3732705135328,
              2768.5260578082157,
              1.746552506618654,
              2613.9820233470646,
              false),
          new Boundary(
              "Trim",
              96220.51909650605,
              2.867599713780172E7,
              -3.0917636563445576E7,
              -57260.48697455227,
              2254.0654120466174,
              2090.7402113589606,
              0.16827971431957772,
              2473.061778534636,
              false),
          new Boundary(
              "Plane trim",
              117225.2545636704,
              3.2015987732009966E7,
              2.743735885478875E7,
              0.012022871759121756,
              -2000.8098546144809,
              2334.6965234615773,
              2.2652938631748642E-7,
              2469.764394227792,
              false),
          new Boundary(
              "Coasting",
              117225.2545636704,
              3.2015987732009966E7,
              2.743735885478875E7,
              0.012022871759121756,
              -2000.8098546144809,
              2334.6965234615773,
              2.2652938631748642E-7,
              2469.764394227792,
              false));

  private static final List<Boundary> MEO_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              140.0217727791181,
              -4163650.1105240155,
              -4873609.685403926,
              744470.8492914658,
              1298.3591599375186,
              -1702.5890934904396,
              2636.090423018241,
              211198.72253991128,
              false),
          new Boundary(
              "Booster separation",
              140.02277277911807,
              -4163648.812161763,
              -4873611.3879894,
              744473.4853813341,
              1298.3653449544495,
              -1702.5818538134865,
              2636.0893135271544,
              160591.8619139349,
              false),
          new Boundary(
              "Gravity turn (core)",
              456.911660765989,
              -3249477.9832554655,
              -5262165.171148855,
              1980834.352749501,
              4816.9256132403225,
              -851.3581798483499,
              5674.309647494792,
              57803.539389337115,
              false),
          new Boundary(
              "S1 separation",
              461.911660765989,
              -3225334.3355025137,
              -5266326.128431421,
              2009169.5510704063,
              4840.504029810114,
              -813.0199354605497,
              5659.735278791356,
              31003.539389337115,
              false),
          new Boundary(
              "Gravity turn (S2)",
              491.406633,
              -3079270.1314767087,
              -5287600.284125194,
              2176912.171363704,
              5063.997995642252,
              -628.9232825168298,
              5714.164995657897,
              29818.9471134103,
              false),
          new Boundary(
              "Parking",
              3208.5766191566136,
              3105479.284576699,
              5515263.421257919,
              -2400930.6355310027,
              -5190.522482108865,
              441.03100774339634,
              -5640.461040483718,
              27648.11466834597,
              false),
          new Boundary(
              "Coasting parking",
              5575.595428459845,
              -4794643.5070350785,
              -4781209.942034796,
              3.6670826375484467E-9,
              3114.268977629971,
              -3150.871948824911,
              6270.345287869322,
              27648.11466834597,
              false),
          new Boundary(
              "GTO injection",
              8549.861217574457,
              4017102.727317771,
              5367825.3186378,
              -1389444.368564102,
              -4933.812914336317,
              2829.1624822507547,
              -7760.324840380116,
              17531.293510718202,
              false),
          new Boundary(
              "S2 separation",
              8554.861217574457,
              3992371.407708966,
              5381887.703053564,
              -1428224.1543328466,
              -4958.680998232105,
              2795.78791407801,
              -7751.552163473546,
              3241.135805750434,
              false),
          new Boundary(
              "Circularization",
              48327.08459907302,
              -1.4430820630995557E7,
              -2.1140563375731234E7,
              6985800.742625361,
              2366.9803062172737,
              -598.4786816575511,
              2984.18785260951,
              2069.0595162578634,
              false),
          new Boundary(
              "Trim",
              86990.1834760586,
              -2.070197913123553E7,
              -1.6065616975385476E7,
              -4452110.336421981,
              964.559141027742,
              -2103.469541908274,
              3105.321050708765,
              2053.2851215999412,
              false),
          new Boundary(
              "Plane trim",
              86990.1834760586,
              -2.070197913123553E7,
              -1.6065616975385476E7,
              -4452110.336421981,
              964.559141027742,
              -2103.469541908274,
              3105.321050708765,
              2053.2851215999412,
              false),
          new Boundary(
              "Coasting",
              94190.1834760586,
              -4578934.369733938,
              -2.052374149538012E7,
              1.6258231575326242E7,
              3095.5731319765987,
              980.683151410055,
              2110.0259828907956,
              2053.2851215999412,
              false));

  private static final List<Boundary> MEO_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              140.0217727791181,
              -4163650.1105240155,
              -4873609.685403926,
              744470.8492914658,
              1298.3591599375186,
              -1702.5890934904396,
              2636.090423018241,
              211198.72253991128,
              false),
          new Boundary(
              "Booster separation",
              140.0217727791181,
              -4163650.1105240155,
              -4873609.685403926,
              744470.8492914658,
              1298.3591599375186,
              -1702.5890934904396,
              2636.090423018241,
              160591.8619139349,
              false),
          new Boundary(
              "Gravity turn (core)",
              456.911660765989,
              -3249477.983255463,
              -5262165.171148853,
              1980834.3527495016,
              4816.92561324032,
              -851.3581798483518,
              5674.309647494798,
              57803.539389337115,
              false),
          new Boundary(
              "S1 separation",
              456.911660765989,
              -3249477.983255463,
              -5262165.171148853,
              1980834.3527495016,
              4816.92561324032,
              -851.3581798483518,
              5674.309647494798,
              31003.539389337115,
              false),
          new Boundary(
              "Gravity turn (S2)",
              491.406633,
              -3079270.131476706,
              -5287600.284125192,
              2176912.1713637044,
              5063.99799564225,
              -628.9232825168313,
              5714.164995657899,
              29818.9471134103,
              false),
          new Boundary(
              "Parking",
              3208.5766191566127,
              3105479.284576192,
              5515263.421257906,
              -2400930.6355314897,
              -5190.522482109289,
              441.0310077429531,
              -5640.461040483691,
              27648.114668344948,
              false),
          new Boundary(
              "Coasting parking",
              3208.5766191566127,
              3105479.284576192,
              5515263.421257906,
              -2400930.6355314897,
              -5190.522482109289,
              441.0310077429531,
              -5640.461040483691,
              27648.114668344948,
              false),
          new Boundary(
              "GTO injection",
              5767.584891491285,
              -4002867.680511111,
              -5374460.261377266,
              1385854.6137032034,
              4940.377910554274,
              -2820.2087546909306,
              7763.51095855341,
              17558.849091885128,
              false),
          new Boundary(
              "S2 separation",
              5767.584891491285,
              -4002867.680511111,
              -5374460.261377266,
              1385854.6137032034,
              4940.377910554274,
              -2820.2087546909306,
              7763.51095855341,
              3241.135805750434,
              false),
          new Boundary(
              "Circularization",
              45540.04817171437,
              1.437768106816714E7,
              2.1177560716980327E7,
              -6983161.926711481,
              -2368.2368255713345,
              592.5786389039787,
              -2984.168766687574,
              2068.817241646676,
              false),
          new Boundary(
              "Trim",
              84207.35067291466,
              2.065164154687702E7,
              1.6137750855422102E7,
              4425293.372555686,
              -973.8303734722716,
              2097.9844393971794,
              -3106.1297054008073,
              2052.93824492117,
              false),
          new Boundary(
              "Plane trim",
              84207.35067291466,
              2.065164154687702E7,
              1.6137750855422102E7,
              4425293.372555686,
              -973.8303734722716,
              2097.9844393971794,
              -3106.1297054008073,
              2052.93824492117,
              false),
          new Boundary(
              "Coasting",
              84207.35067291466,
              2.065164154687702E7,
              1.6137750855422102E7,
              4425293.372555686,
              -973.8303734722716,
              2097.9844393971794,
              -3106.1297054008073,
              2052.93824492117,
              false));

  private static final List<Boundary> POLAR_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              176.8178267140245,
              -4210351.292236444,
              -4792257.71086766,
              778048.0224224174,
              332.5575377175264,
              -3.175851533061218,
              3618.530645310472,
              324839.8439996859,
              false),
          new Boundary(
              "Booster separation",
              176.81882671402448,
              -4210350.9596757395,
              -4792257.714039908,
              778051.6409524757,
              332.5638704444288,
              -3.1686435200431697,
              3618.529471215341,
              280839.83887336456,
              false),
          new Boundary(
              "Gravity turn (core)",
              230.7830831114033,
              -4183418.164709681,
              -4777638.069745031,
              1024133.5617389166,
              674.8572177055108,
              578.3367851930167,
              5763.647133129118,
              135350.00000000003,
              false),
          new Boundary(
              "S1 separation",
              232.7830831114033,
              -4182055.9038559077,
              -4776467.067224625,
              1035657.7626789389,
              687.4028579594742,
              592.6650383985193,
              5760.548051916756,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              482.77908311140334,
              -3788419.1146938754,
              -4344397.245174294,
              2760249.453580642,
              2621.528040931413,
              3089.119294618134,
              8462.672439447606,
              39787.816228502226,
              false),
          new Boundary(
              "Plane trim",
              4464.762820652796,
              9401040.648325348,
              1.0835556297505846E7,
              -87966.62368395043,
              -25.797526022315395,
              -29.734103993145176,
              -4341.159761048788,
              28113.287621940468,
              false));

  private static final List<Boundary> POLAR_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              176.8178267140245,
              -4210351.292236444,
              -4792257.71086766,
              778048.0224224174,
              332.5575377175264,
              -3.175851533061218,
              3618.530645310472,
              324839.8439996859,
              false),
          new Boundary(
              "Booster separation",
              176.8178267140245,
              -4210351.292236444,
              -4792257.71086766,
              778048.0224224174,
              332.5575377175264,
              -3.175851533061218,
              3618.530645310472,
              280839.83887336456,
              false),
          new Boundary(
              "Gravity turn (core)",
              230.7830831114033,
              -4183418.1647096695,
              -4777638.069744943,
              1024133.5617397971,
              674.8572177049937,
              578.3367851924562,
              5763.647133129359,
              135350.00000000006,
              false),
          new Boundary(
              "S1 separation",
              230.7830831114033,
              -4183418.1647096695,
              -4777638.069744943,
              1024133.5617397971,
              674.8572177049937,
              578.3367851924562,
              5763.647133129359,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              482.77908311140334,
              -3788419.114694181,
              -4344397.245174594,
              2760249.4535811218,
              2621.5280409323473,
              3089.119294619441,
              8462.672439450644,
              39787.816228502255,
              false),
          new Boundary(
              "Plane trim",
              4464.7628206618865,
              9401040.64834981,
              1.0835556297534112E7,
              -87966.62368396301,
              -25.797526020811347,
              -29.734103991471873,
              -4341.159761040574,
              28113.28762193514,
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
