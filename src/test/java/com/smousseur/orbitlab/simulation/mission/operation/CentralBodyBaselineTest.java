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
              90.33078882936977,
              -4181585.1369257923,
              -4862874.518134922,
              593821.0635749579,
              2141.190016971098,
              -2995.953257361214,
              66.27246829714392,
              209850.0,
              false),
          new Boundary(
              "Booster separation",
              90.33178882936977,
              -4181582.995732652,
              -4862877.514084547,
              593821.1298469811,
              2141.1962640779416,
              -2995.9459923853065,
              66.27157823712483,
              165850.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              104.62245506031023,
              -4146192.0557093867,
              -4908535.485007758,
              594655.5609646889,
              2831.5215400024167,
              -3409.5122000940873,
              50.30584888530325,
              127850.0,
              false),
          new Boundary(
              "S1 separation",
              106.62245506031023,
              -4140516.700754193,
              -4915339.9203381045,
              594754.4001899014,
              2843.82913165957,
              -3394.921509396364,
              48.53354023396891,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              284.941688,
              -3396760.472607033,
              -5513170.16363626,
              587817.9153094885,
              5704.9924774163865,
              -3395.8276878719453,
              -133.7418748896242,
              52891.6243312037,
              false),
          new Boundary(
              "Transfert",
              3215.8049694395754,
              1743439.5806470742,
              6526955.972676185,
              -549714.412251241,
              -7394.703064455362,
              2003.3575735240026,
              334.2327445051711,
              35491.76278916952,
              false),
          new Boundary(
              "Trim",
              8765.43432057616,
              1655193.034024363,
              6550626.036656666,
              -543057.9233983462,
              -7425.370042647011,
              1904.992909163567,
              348.38539668602306,
              35435.42529608722,
              false),
          new Boundary(
              "Coasting",
              15965.43432057616,
              -6754806.104741109,
              -313837.9607395744,
              458111.2596327242,
              388.55319698398876,
              -7649.631332299903,
              480.42856690609426,
              35435.42529608722,
              false));

  private static final List<Boundary> LEO_400_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              90.33078882936977,
              -4181585.1369257923,
              -4862874.518134922,
              593821.0635749579,
              2141.190016971098,
              -2995.953257361214,
              66.27246829714392,
              209850.0,
              false),
          new Boundary(
              "Booster separation",
              90.33078882936977,
              -4181585.1369257923,
              -4862874.518134922,
              593821.0635749579,
              2141.190016971098,
              -2995.953257361214,
              66.27246829714392,
              165850.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              104.62245506031023,
              -4146192.055704333,
              -4908535.485012097,
              594655.5609646606,
              2831.5215399996673,
              -3409.512200097266,
              50.305848885697046,
              127850.0,
              false),
          new Boundary(
              "S1 separation",
              104.62245506031023,
              -4146192.055704333,
              -4908535.485012097,
              594655.5609646606,
              2831.5215399996673,
              -3409.512200097266,
              50.305848885697046,
              104150.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              284.941688,
              -3396760.4726026575,
              -5513170.163640909,
              587817.9153095254,
              5704.992477414197,
              -3395.8276878728357,
              -133.74187488941777,
              52891.624331203726,
              false),
          new Boundary(
              "Transfert",
              3215.8049694417655,
              1743439.5806289755,
              6526955.972681086,
              -549714.4122504214,
              -7394.70306446083,
              2003.3575735035533,
              334.2327445068595,
              35491.76278918771,
              false),
          new Boundary(
              "Trim",
              8765.434320578204,
              1655193.0340074715,
              6550626.036661056,
              -543057.9233975571,
              -7425.370042651809,
              1904.992909144437,
              348.38539668757073,
              35435.42529610528,
              false),
          new Boundary(
              "Coasting",
              8765.434320578204,
              1655193.0340074715,
              6550626.036661056,
              -543057.9233975571,
              -7425.370042651809,
              1904.992909144437,
              348.38539668757073,
              35435.42529610528,
              false));

  private static final List<Boundary> GEO_REPLAY =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              167.66784303208888,
              -4042074.242363757,
              -4957602.606221776,
              591306.9032042489,
              3524.8686181574258,
              -3441.029784365004,
              7.416433331166404,
              261290.00000000003,
              false),
          new Boundary(
              "Booster separation",
              167.66884303208886,
              -4042070.717492095,
              -4957606.047247828,
              591306.9106202355,
              3524.8747052545355,
              -3441.0223185185932,
              7.415539930765811,
              217290.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              196.62044571535273,
              -3924725.5893408116,
              -5067060.021468803,
              591208.8985351877,
              4655.149172011307,
              -4186.892332874785,
              -14.387446978951019,
              139200.0000000001,
              false),
          new Boundary(
              "S1 separation",
              198.62044571535273,
              -3915403.550600976,
              -5075418.628259912,
              591178.3479654548,
              4666.884091354286,
              -4171.7113568141485,
              -16.16298184611636,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              351.203004,
              -3054139.676358186,
              -5696084.304957785,
              578109.5526698584,
              6714.769101154507,
              -3993.2006852871477,
              -159.0582891814518,
              71639.7468685661,
              false),
          new Boundary(
              "Parking",
              4287.577028446843,
              -5169541.753377068,
              4353266.943780535,
              40199.08854173218,
              -4929.408565130467,
              -5860.635836383658,
              709.5223858213087,
              67640.63665403855,
              false),
          new Boundary(
              "Coasting parking",
              6995.350522565064,
              4872944.061756863,
              -4711580.7849456975,
              -2.2180491941981018E-4,
              5308.298266591526,
              5488.537758314565,
              -708.9393410148069,
              67640.63665403855,
              false),
          new Boundary(
              "GTO injection",
              9848.472232452126,
              -5372470.2567554405,
              4129787.5580696505,
              73811.16363902317,
              -6501.032777489871,
              -7633.727830574771,
              928.951807354636,
              33462.42204014622,
              false),
          new Boundary(
              "S2 separation",
              9850.472232452126,
              -5385458.531294432,
              4114509.523073047,
              75668.87575223863,
              -6487.237265875925,
              -7644.299826312142,
              928.7595245214702,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              34243.402025823765,
              3.819960498771839E7,
              -1.6537787132776417E7,
              -52293.51256235605,
              1020.2092106935793,
              2760.1204841159474,
              1.7461756331731013,
              2613.536036865793,
              false),
          new Boundary(
              "Trim",
              101802.79356141956,
              2.8414335535203446E7,
              -3.1158316161585145E7,
              -57228.065546442456,
              2271.6106772844296,
              2071.661613197239,
              0.16827240937742655,
              2472.5413173987454,
              false),
          new Boundary(
              "Plane trim",
              122807.30668883378,
              3.2246655976774845E7,
              2.716591686170062E7,
              0.011999585635152243,
              -1981.0143564760233,
              2351.516106701418,
              2.0515793064390664E-7,
              2469.2465138754164,
              false),
          new Boundary(
              "Coasting",
              130007.30668883378,
              1.4286225346448563E7,
              3.96704918774968E7,
              -0.657879545135577,
              -2892.8551290426685,
              1041.816600756245,
              -1.603039297139502E-4,
              2469.2465138754164,
              false));

  private static final List<Boundary> GEO_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              167.66784303208888,
              -4042074.242363757,
              -4957602.606221776,
              591306.9032042489,
              3524.8686181574258,
              -3441.029784365004,
              7.416433331166404,
              261290.00000000003,
              false),
          new Boundary(
              "Booster separation",
              167.66784303208888,
              -4042074.242363757,
              -4957602.606221776,
              591306.9032042489,
              3524.8686181574258,
              -3441.029784365004,
              7.416433331166404,
              217290.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              196.62044571535273,
              -3924725.589340828,
              -5067060.021468787,
              591208.8985351877,
              4655.1491720113245,
              -4186.892332874771,
              -14.387446978952438,
              139200.00000000003,
              false),
          new Boundary(
              "S1 separation",
              196.62044571535273,
              -3924725.589340828,
              -5067060.021468787,
              591208.8985351877,
              4655.1491720113245,
              -4186.892332874771,
              -14.387446978952438,
              115500.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              351.203004,
              -3054139.676358239,
              -5696084.30495776,
              578109.5526698612,
              6714.769101154692,
              -3993.2006852871714,
              -159.05828918145568,
              71639.74686856613,
              false),
          new Boundary(
              "Parking",
              4287.577028447666,
              -5169541.753380944,
              4353266.943775954,
              40199.088542282,
              -4929.40856512521,
              -5860.635836388061,
              709.5223858212619,
              67640.63665404204,
              false),
          new Boundary(
              "Coasting parking",
              4287.577028447666,
              -5169541.753380944,
              4353266.943775954,
              40199.088542282,
              -4929.40856512521,
              -5860.635836388061,
              709.5223858212619,
              67640.63665404204,
              false),
          new Boundary(
              "GTO injection",
              7083.1250081323815,
              5404730.340196725,
              -4120004.1865977184,
              -73807.10410387906,
              6457.265136215072,
              7649.142577046424,
              -927.2995827533107,
              33409.29047387625,
              false),
          new Boundary(
              "S2 separation",
              7083.1250081323815,
              5404730.340196725,
              -4120004.1865977184,
              -73807.10410387906,
              6457.265136215072,
              7649.142577046424,
              -927.2995827533107,
              4000.0,
              false),
          new Boundary(
              "Circularization",
              31484.13097637723,
              -3.827319020247839E7,
              1.6372700524020484E7,
              53001.48158054015,
              -1008.8125221505761,
              -2764.560360036894,
              -1.766070689657487,
              2614.946472634175,
              false),
          new Boundary(
              "Trim",
              99075.0699059371,
              -2.8559266175171725E7,
              3.1025539233103037E7,
              57986.671085687696,
              -2261.9297893207076,
              -2082.2270047756188,
              -0.17018605324006095,
              2474.2128100477667,
              false),
          new Boundary(
              "Plane trim",
              120080.83518269483,
              -3.211720498571494E7,
              -2.731884536502591E7,
              -0.012490316177945715,
              1992.165913443517,
              -2342.075690186559,
              -2.0693969471352602E-7,
              2470.872251258025,
              false),
          new Boundary(
              "Coasting",
              120080.83518269483,
              -3.211720498571494E7,
              -2.731884536502591E7,
              -0.012490316177945715,
              1992.165913443517,
              -2342.075690186559,
              -2.0693969471352602E-7,
              2470.872251258025,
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
              167.92935326500884,
              -4221634.192053888,
              -4796755.358601321,
              802877.9914608771,
              161.87956933040417,
              -136.02937200191607,
              4333.523466834994,
              257440.0000000001,
              false),
          new Boundary(
              "Booster separation",
              167.93035326500882,
              -4221634.030171164,
              -4796755.494627109,
              802882.3249837421,
              161.88587822274675,
              -136.02220359227317,
              4333.522263078288,
              213440.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              196.9085164120131,
              -4214396.060679198,
              -4796195.652511093,
              946491.4409050125,
              340.5738083388537,
              186.84934269001127,
              5680.113655610159,
              135350.00000000006,
              false),
          new Boundary(
              "S1 separation",
              198.9085164120131,
              -4213702.403821519,
              -4795807.717229499,
              957848.8383192675,
              353.0817917102072,
              201.08470572784597,
              5677.2783303975175,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              448.9045164120131,
              -3909820.820922912,
              -4469168.401398809,
              2668689.2657285486,
              2221.395745671601,
              2619.6249156363474,
              8452.49846944068,
              39787.81622850226,
              false),
          new Boundary(
              "Plane trim",
              4560.401337939102,
              8879392.570196781,
              1.0198768086691545E7,
              -55339.78220968248,
              -17.85549617697005,
              -20.50859833488508,
              -4440.319423042089,
              32620.011135177683,
              false));

  private static final List<Boundary> POLAR_STANDALONE =
      List.of(
          new Boundary(
              "Gravity turn (S1)",
              167.92935326500884,
              -4221634.192053888,
              -4796755.358601321,
              802877.9914608771,
              161.87956933040417,
              -136.02937200191607,
              4333.523466834994,
              257440.0000000001,
              false),
          new Boundary(
              "Booster separation",
              167.92935326500884,
              -4221634.192053888,
              -4796755.358601321,
              802877.9914608771,
              161.87956933040417,
              -136.02937200191607,
              4333.523466834994,
              213440.0,
              false),
          new Boundary(
              "Gravity turn (core)",
              196.9085164120131,
              -4214396.060679199,
              -4796195.652511088,
              946491.4409050418,
              340.57380833883707,
              186.84934268999115,
              5680.113655610166,
              135350.00000000003,
              false),
          new Boundary(
              "S1 separation",
              196.9085164120131,
              -4214396.060679199,
              -4796195.652511088,
              946491.4409050418,
              340.57380833883707,
              186.84934268999115,
              5680.113655610166,
              111650.0,
              false),
          new Boundary(
              "Gravity turn (S2)",
              448.9045164120131,
              -3909820.820922898,
              -4469168.401398782,
              2668689.2657286236,
              2221.3957456714206,
              2619.6249156361177,
              8452.498469440408,
              39787.81622850228,
              false),
          new Boundary(
              "Plane trim",
              4560.401338867486,
              8879392.57061726,
              1.0198768087141283E7,
              -55339.786282118286,
              -17.855497046872173,
              -20.50859933410922,
              -4440.319422722255,
              32620.01114206163,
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
