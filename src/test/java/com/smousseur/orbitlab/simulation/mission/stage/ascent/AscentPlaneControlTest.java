package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.Physics;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.maneuver.GravityTurnManeuver;
import com.smousseur.orbitlab.simulation.mission.operation.EarthOrbitMission;
import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import com.smousseur.orbitlab.simulation.mission.operation.NodeBranch;
import com.smousseur.orbitlab.simulation.mission.optimizer.OptimizationResult;
import com.smousseur.orbitlab.simulation.mission.runtime.StageChainRunner;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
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
 * <b>MIS-7 / P1, test T1 — the commanded plane actually flies</b>.
 *
 * <p>This is the fixture {@code AscentAzimuthAuthorityTest} was written to be replaced by. That one
 * measured, on the pre-MIS-7 ascent, that the commanded azimuth had <b>≤ 0.02 % of authority</b>
 * over the orbital plane: the pitch kick rotates only the radial component of a velocity dominated
 * by 463 m/s of Earth-rotation entrainment, and {@code GravityTurnAttitudeProvider} then thrust
 * along the current tangential velocity, keeping the thrust inside the {@code (r, v)} plane, which
 * cannot change a plane at all. Commanding due north instead of due east moved the achieved
 * inclination by 0.0007°.
 *
 * <p>With the commanded-plane attitude, the horizontal target becomes the prograde direction <em>in
 * the plane the heading opens</em>, and that heading takes the speed the Earth's rotation already
 * gives away from the orbital one. The fixtures below assert what that buys, at <b>fixed
 * variables</b> — no search, the commanded plane being the only difference between two runs.
 *
 * <p><b>The node sign is asserted, not just the inclination</b>. An inclination is blind to a
 * mirrored plane: fly azimuth {@code −A} instead of {@code A} and the inclination is exactly right
 * while the orbit sweeps the opposite side of the ground track. That is the failure mode the
 * east/west basis defect of §1.1c would have produced, and no inclination assertion in the suite
 * could ever have caught it — so this one compares the achieved angular momentum against the
 * commanded plane normal, which is sensitive to both.
 */
class AscentPlaneControlTest {
  private static final Logger logger = LogManager.getLogger(AscentPlaneControlTest.class);

  /** Kourou, the site every profile in the catalog flies from. */
  private static final double LAT_DEG = 5.23;

  private static final double LAT_RAD = FastMath.toRadians(LAT_DEG);
  private static final double TARGET_ALT = 400_000.0;

  /** The schedule every case below flies. */
  private static final double BURN2_SECONDS = 250.0;

  private static final double TURN_EXPONENT = 0.65;
  private static final double TURN_HOLD = 0.9;

  /** How much of the commanded plane change the ascent must actually deliver. */
  private static final double MIN_AUTHORITY = 0.97;

  /**
   * The largest inclination error the ascent may hand over to the burns that follow, in degrees.
   */
  private static final double MAX_RESIDUAL_DEG = 2.0;

  /**
   * The share of the ground speed across the target plane that may survive the ascent. A heading
   * that ignores the Earth's rotation leaves the whole of it.
   */
  private static final double MAX_GROUND_SPEED_LEFT = 0.5;

  private static final Vector3D EARTH_ROTATION =
      new Vector3D(0.0, 0.0, Constants.WGS84_EARTH_ANGULAR_VELOCITY);

  /**
   * How far the speed a plane costs may exceed what the budget charges for it (m/s): a twentieth of
   * a percent of the 9 400 m/s of an ascent.
   */
  private static final double UNCHARGED_LOSS_MPS = 5.0;

  /** Eastward entrainment at the equator (m/s), the same constant {@code PropellantBudget} uses. */
  private static final double EQUATORIAL_ROTATION_MS = 465.0;

  /** Legacy name kept for the sign checks, where a degree is the right order of magnitude. */
  private static final double PLANE_TOLERANCE_DEG = 1.0;

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  // ════════════════════════════════════════════════════════════════════════
  // T1 — the four commanded inclinations of §9.2
  // ════════════════════════════════════════════════════════════════════════

  /**
   * The measurement MIS-7 exists for: four planes commanded from Kourou, each flown to MECO, each
   * read back. The last one is the sun-synchronous target of §5 — retrograde, so it also proves the
   * azimuth can go west of north.
   *
   * <p><b>Three assertions, and the middle one is the real gate.</b> Authority says the plane is
   * controlled at all. The speed left across the target plane says that the heading makes up for
   * the Earth's rotation. The bound says the burns that follow can absorb what is left.
   */
  @Test
  void commandedInclinations_areReachedAtMeco() {
    SpacecraftState entry = postVerticalAscentState();
    SpacecraftState dueEast = flyCommanded(entry, LaunchPlane.dueEast(LAT_DEG));
    double dueEastInclination = Physics.inclinationDeg(dueEast);

    logger.info(
        "T1 commanded plane from Kourou (φ = {}°), burn 2 = {} s, exponent {}:",
        fmt(LAT_DEG, 2),
        fmt(BURN2_SECONDS, 0),
        fmt(TURN_EXPONENT, 2));
    logger.info(
        "  due east reference -> inclination {}°, MECO mass {} kg",
        fmt(dueEastInclination, 4),
        fmt(dueEast.getMass(), 1));

    for (double targetDeg : new double[] {28.5, 51.6, 90.0, 98.19}) {
      LaunchPlane plane = LaunchPlane.ofDegrees(targetDeg);
      SpacecraftState meco = flyCommanded(entry, plane);

      double achievedDeg = Physics.inclinationDeg(meco);
      double residualDeg = FastMath.abs(achievedDeg - targetDeg);
      double groundSpeedAcross = groundSpeedAcross(plane);
      double speedLeftAcross =
          Vector3D.dotProduct(meco.getPVCoordinates().getVelocity(), commandedNormal(plane));
      double authority = (achievedDeg - dueEastInclination) / (targetDeg - dueEastInclination);
      // It does NOT show up as mass: the schedule is fixed and the stages burn to the same
      // depletion whatever the heading. It shows up as speed, the orbital energy lost at MECO.
      double steeringLossMps =
          dueEast.getPVCoordinates().getVelocity().getNorm()
              - meco.getPVCoordinates().getVelocity().getNorm();

      logger.info(
          "  i = {}° (azimuth {}°) -> achieved {}°, {} % authority,"
              + " residual {}°, across the plane {} m/s of the ground's {} m/s, plane error {}°,"
              + " steering loss {} m/s",
          fmt(targetDeg, 2),
          fmt(FastMath.toDegrees(plane.launchAzimuth(LAT_RAD)), 2),
          fmt(achievedDeg, 4),
          fmt(100.0 * authority, 1),
          fmt(residualDeg, 4),
          fmt(speedLeftAcross, 1),
          fmt(groundSpeedAcross, 1),
          fmt(planeErrorDeg(meco, plane), 4),
          fmt(steeringLossMps, 1));

      assertTrue(
          authority > MIN_AUTHORITY,
          () ->
              "commanding i = "
                  + fmt(targetDeg, 2)
                  + "° delivered only "
                  + fmt(100.0 * authority, 1)
                  + " % of the swing (achieved "
                  + fmt(achievedDeg, 4)
                  + "°, free plane "
                  + fmt(dueEastInclination, 4)
                  + "°) — the commanded-plane attitude has lost its authority");
      assertTrue(
          FastMath.abs(speedLeftAcross) < MAX_GROUND_SPEED_LEFT * FastMath.abs(groundSpeedAcross),
          () ->
              "at i = "
                  + fmt(targetDeg, 2)
                  + "° the ascent still carries "
                  + fmt(speedLeftAcross, 1)
                  + " m/s across the target plane, out of the "
                  + fmt(groundSpeedAcross, 1)
                  + " m/s the ground gave it: the heading does not make up for the Earth's"
                  + " rotation");
      assertTrue(
          residualDeg < MAX_RESIDUAL_DEG,
          () ->
              "the ascent hands the trim a residual of "
                  + fmt(residualDeg, 4)
                  + "°, beyond the "
                  + fmt(MAX_RESIDUAL_DEG, 1)
                  + "° it is sized for");
    }
  }

  /**
   * The rule the heading is built on: what the ascent pushes, added to the speed the ground already
   * has, is an orbital velocity lying in the target plane. The two speeds are solved for here from
   * the heading alone, so the test does not repeat the subtraction the production code makes.
   */
  @Test
  void theHeading_addsUpWithTheGroundSpeedToAnOrbitInTheTargetPlane() {
    SpacecraftState entry = postVerticalAscentState();
    Vector3D site = entry.getPosition();
    Vector3D ground = Vector3D.crossProduct(EARTH_ROTATION, site);
    double circularSpeed = FastMath.sqrt(entry.getOrbit().getMu() / site.getNorm());

    for (double targetDeg : new double[] {28.5, 51.6, 90.0, 98.19}) {
      for (NodeBranch branch : NodeBranch.values()) {
        LaunchPlane plane = LaunchPlane.ofDegrees(targetDeg, branch);
        Vector3D wanted = Physics.localHorizontalDirection(site, plane.launchAzimuth(LAT_RAD));
        Vector3D across = commandedNormal(plane);
        Vector3D steered =
            maneuver(mission(), entry, plane)
                .plan(entry, new double[] {400.0, TURN_EXPONENT, TURN_HOLD})
                .commandedPlaneNormal();
        Vector3D heading = Vector3D.crossProduct(steered, site.normalize());

        double pushed = -Vector3D.dotProduct(ground, across) / Vector3D.dotProduct(heading, across);
        Vector3D reached = new Vector3D(pushed, heading).add(ground);

        String label = targetDeg + "° " + branch;
        assertEquals(circularSpeed, reached.getNorm(), 1.0e-6, label);
        assertEquals(0.0, Vector3D.angle(reached, wanted), 1.0e-9, label);
      }
    }
  }

  /** The speed the ground gives the launcher across the target plane (m/s), signed. */
  private static double groundSpeedAcross(LaunchPlane plane) {
    return Vector3D.dotProduct(
        Vector3D.crossProduct(EARTH_ROTATION, postVerticalAscentState().getPosition()),
        commandedNormal(plane));
  }

  /**
   * What reaching a plane costs the climb, against what the budget charges for it. The budget
   * charges the part of the Earth's rotation a heading gives up against due east, {@code 465 · cos
   * φ · (1 − sin A)}; the climb loses that, plus the few metres per second of pushing slightly off
   * the target plane to cancel what the rotation gives across it. Measured from Kourou, the loss is
   * 96 % to 101 % of the charge over the four targets, so no term of its own is owed.
   */
  @Test
  void theSpeedAPlaneCosts_isWhatTheBudgetCharges() {
    SpacecraftState entry = postVerticalAscentState();
    double dueEastSpeed =
        flyCommanded(entry, LaunchPlane.dueEast(LAT_DEG))
            .getPVCoordinates()
            .getVelocity()
            .getNorm();

    logger.info("T1 speed a plane costs vs the assist correction the budget applies:");

    for (double targetDeg : new double[] {28.5, 51.6, 90.0, 98.19}) {
      LaunchPlane plane = LaunchPlane.ofDegrees(targetDeg);
      double azimuth = plane.launchAzimuth(LAT_RAD);

      double loss =
          dueEastSpeed - flyCommanded(entry, plane).getPVCoordinates().getVelocity().getNorm();
      double assistCorrection =
          EQUATORIAL_ROTATION_MS * FastMath.cos(LAT_RAD) * (1.0 - FastMath.sin(azimuth));

      logger.info(
          "  i = {}° -> loss {} m/s, budget already charges {} m/s ({} % covered)",
          fmt(targetDeg, 2),
          fmt(loss, 1),
          fmt(assistCorrection, 1),
          fmt(100.0 * loss / assistCorrection, 1));

      assertTrue(
          loss <= assistCorrection + UNCHARGED_LOSS_MPS,
          () ->
              "steering to i = "
                  + fmt(targetDeg, 2)
                  + "° costs "
                  + fmt(loss, 1)
                  + " m/s but the budget only charges "
                  + fmt(assistCorrection, 1)
                  + " m/s for it: the ascent budget now underestimates the plane");
    }
  }

  /**
   * The two branches reaching one inclination must be told apart. They have the same inclination by
   * construction, so only the node distinguishes them — this is the sharpest form of the sign
   * check, and it fails outright if the local horizontal basis ever flips back.
   */
  @Test
  void theTwoNodeBranches_flyOppositeNodesAtTheSameInclination() {
    SpacecraftState entry = postVerticalAscentState();
    LaunchPlane ascending = LaunchPlane.ofDegrees(51.6, NodeBranch.ASCENDING);
    LaunchPlane descending = LaunchPlane.ofDegrees(51.6, NodeBranch.DESCENDING);

    SpacecraftState north = flyCommanded(entry, ascending);
    SpacecraftState south = flyCommanded(entry, descending);

    double inclinationNorth = Physics.inclinationDeg(north);
    double inclinationSouth = Physics.inclinationDeg(south);
    double planeSeparation = FastMath.toDegrees(Vector3D.angle(momentum(north), momentum(south)));

    logger.info("T1 node branches at i = 51.6° from Kourou:");
    logger.info(
        "  ascending  (azimuth {}°) -> inclination {}°",
        fmt(FastMath.toDegrees(ascending.launchAzimuth(LAT_RAD)), 2),
        fmt(inclinationNorth, 4));
    logger.info(
        "  descending (azimuth {}°) -> inclination {}°",
        fmt(FastMath.toDegrees(descending.launchAzimuth(LAT_RAD)), 2),
        fmt(inclinationSouth, 4));
    logger.info("  angle between the two achieved planes: {}°", fmt(planeSeparation, 2));

    assertTrue(
        FastMath.abs(inclinationNorth - inclinationSouth) < PLANE_TOLERANCE_DEG,
        () ->
            "both branches must reach the same inclination, got "
                + fmt(inclinationNorth, 4)
                + "° and "
                + fmt(inclinationSouth, 4)
                + "°");
    assertTrue(
        planeSeparation > 10.0,
        () ->
            "the two branches must be distinguishable planes, but their normals are only "
                + fmt(planeSeparation, 2)
                + "° apart — the node branch is being ignored");
    // Each branch must sit near ITS OWN commanded normal. Since the two normals are ~98° apart, a
    // mirrored basis would put each flight beside the other's target and blow this open by an order
    // of magnitude, while leaving both inclinations perfectly correct.
    assertTrue(
        planeErrorDeg(north, ascending) < MAX_RESIDUAL_DEG
            && planeErrorDeg(south, descending) < MAX_RESIDUAL_DEG,
        () ->
            "each branch must fly its own node, not the other's: ascending is "
                + fmt(planeErrorDeg(north, ascending), 3)
                + "° from its target plane, descending "
                + fmt(planeErrorDeg(south, descending), 3)
                + "°");
  }

  /**
   * The non-regression counterpart of the above, at this level: a due-east target must still land
   * on the site latitude, i.e. the commanded machinery must not have leaked into the free plane.
   * {@code EarthOrbitNonRegressionTest} holds the same line on the trajectory itself.
   */
  @Test
  void aDueEastTarget_stillFallsIntoTheSiteLatitude() {
    SpacecraftState meco = flyCommanded(postVerticalAscentState(), LaunchPlane.dueEast(LAT_DEG));

    assertTrue(
        FastMath.abs(Physics.inclinationDeg(meco) - LAT_DEG) < PLANE_TOLERANCE_DEG,
        () ->
            "a due-east launch reaches the site latitude and nothing else, got "
                + fmt(Physics.inclinationDeg(meco), 4)
                + "°");
  }

  // ════════════════════════════════════════════════════════════════════════
  // Fixtures
  // ════════════════════════════════════════════════════════════════════════

  private static EarthOrbitMission mission() {
    return new EarthOrbitMission("T1 plane control", TARGET_ALT);
  }

  /** The state at gravity-turn entry: the mission's own vertical ascent, actually flown. */
  private static SpacecraftState postVerticalAscentState() {
    EarthOrbitMission mission = mission();
    mission.setCurrentState(mission.getInitialState(epoch()));
    MissionStage verticalAscent = mission.getStages().getFirst();
    return verticalAscent.propagateStandalone(mission.getCurrentState(), mission);
  }

  /**
   * Flies the three explicit ascent phases into a commanded plane, at fixed variables, exactly as
   * {@code StageChainRunner} drives them on the replay path.
   *
   * @param entry the state at gravity-turn entry, shared by every case
   * @param plane the commanded plane
   * @return the state at MECO
   */
  private static SpacecraftState flyCommanded(SpacecraftState entry, LaunchPlane plane) {
    EarthOrbitMission mission = mission();
    AscentProfile profile = Launchers.FALCON_HEAVY.ascentProfile();
    List<MissionStage> ascent =
        AscentSequence.gravityTurn(
            mission.getVehicle(),
            profile,
            UpperStageInsertion.direct(TARGET_ALT, TARGET_ALT, plane, LAT_DEG),
            plane,
            LAT_DEG);

    GravityTurnManeuver reference = maneuver(mission, entry, plane);
    double[] variables = {
      reference.getStagingCompleteTime() + BURN2_SECONDS, TURN_EXPONENT, TURN_HOLD
    };
    ((GravityTurnFirstBurnStage) ascent.getFirst())
        .applyOptimization(new OptimizationResult(variables, 0.0, entry, 1, entry));

    mission.setCurrentState(entry);
    SpacecraftState meco = StageChainRunner.plain().run(ascent, entry, mission);
    assertTrue(
        meco.getMass() < entry.getMass() - 1.0,
        () -> "the ascent must actually fly at inclination " + plane.targetInclinationDeg() + "°");
    return meco;
  }

  private static GravityTurnManeuver maneuver(
      EarthOrbitMission mission, SpacecraftState entry, LaunchPlane plane) {
    AscentProfile profile = Launchers.FALCON_HEAVY.ascentProfile();
    return new GravityTurnManeuver(
        mission.getVehicle(),
        entry.getMass(),
        profile.verticalAscentDuration(),
        FastMath.toRadians(profile.pitchKickAngleDeg()),
        plane.launchAzimuth(LAT_RAD),
        profile.interstageCoastDuration(),
        plane.commands(LAT_RAD),
        FlightContext.earth());
  }

  /**
   * Angle between the plane actually flown and the plane commanded, in degrees. Unlike the
   * inclination it is sensitive to the node, so a mirrored plane shows up here at twice the
   * commanded azimuth rather than not at all.
   */
  private static double planeErrorDeg(SpacecraftState meco, LaunchPlane plane) {
    return FastMath.toDegrees(Vector3D.angle(momentum(meco), commandedNormal(plane)));
  }

  private static Vector3D momentum(SpacecraftState state) {
    return Vector3D.crossProduct(state.getPosition(), state.getPVCoordinates().getVelocity())
        .normalize();
  }

  /** The normal of the target plane at the launch site, before any allowance for the rotation. */
  private static Vector3D commandedNormal(LaunchPlane plane) {
    Vector3D site = postVerticalAscentState().getPosition();
    return Vector3D.crossProduct(
            site.normalize(), Physics.localHorizontalDirection(site, plane.launchAzimuth(LAT_RAD)))
        .normalize();
  }

  private static AbsoluteDate epoch() {
    return new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC());
  }

  private static String fmt(double value, int decimals) {
    return String.format(Locale.ROOT, "%." + decimals + "f", value);
  }
}
