package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.operation.EarthOrbitMission;
import com.smousseur.orbitlab.simulation.mission.optimizer.problems.GravityTurnProblem;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/**
 * The flight profile a mission flies comes from <b>its own launcher</b>, not from a default shared
 * by the catalog.
 *
 * <p>{@code AscentProfile} has been a field of {@code LauncherModel} since the catalog existed, but
 * with a single launcher in it no test could tell a wired profile from a hardcoded one: every
 * mission legitimately flew Falcon Heavy's numbers. Two launchers with different profiles is what
 * makes the property observable, and that is the point of this file.
 *
 * <p>Deliberately white-box on {@code ConstantThrustStage.duration}: the field is {@code protected}
 * and this test sits in its package, which is cheaper than adding a production accessor that only
 * tests would call.
 */
class LauncherProfileWiringTest {

  private static final double TARGET_ALT = 400_000.0;

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  @Test
  void verticalAscent_carriesTheLaunchersOwnProfile() {
    assertEquals(
        Launchers.FALCON_HEAVY.ascentProfile().verticalAscentDuration(),
        verticalAscentDuration(Launchers.FALCON_HEAVY),
        1e-9,
        "Falcon Heavy mission must fly Falcon Heavy's vertical ascent");
    assertEquals(
        Launchers.ARIANE_64.ascentProfile().verticalAscentDuration(),
        verticalAscentDuration(Launchers.ARIANE_64),
        1e-9,
        "Ariane 64 mission must fly Ariane 64's vertical ascent");
  }

  /**
   * Guards the test above against becoming vacuous: it compares each mission to its own launcher,
   * so it would still pass if both launchers declared the same profile — and would then prove
   * nothing about the wiring. The catalog must keep the two profiles distinguishable.
   */
  @Test
  void theTwoLaunchersDeclareDistinguishableProfiles() {
    assertNotEquals(
        Launchers.FALCON_HEAVY.ascentProfile().verticalAscentDuration(),
        Launchers.ARIANE_64.ascentProfile().verticalAscentDuration(),
        "profiles must differ, otherwise the wiring test above is vacuous");
  }

  /**
   * The search of an ascent flown in air stops at a cost read off <b>its own launcher</b>. Both
   * figures were flown from Kourou to a parking orbit: 0.354 is the best ascent a Falcon Heavy has,
   * while 0.372 is an Ariane 64 whose core was cut 17.6 t of propellant early, on a trajectory that
   * falls back to the ground — where that launcher otherwise reaches 0.0001.
   */
  @Test
  void ascentSearch_stopsAtTheCostItsOwnLauncherCanReach() {
    double falcon = acceptableAscentCost(Launchers.FALCON_HEAVY);
    double ariane = acceptableAscentCost(Launchers.ARIANE_64);

    assertTrue(falcon > 0.354, () -> "Falcon Heavy's best ascent must be accepted: " + falcon);
    assertTrue(ariane < 0.372, () -> "Ariane 64's failed ascent must be refused: " + ariane);
  }

  /**
   * An ascent is charged for the pressure <b>its own launcher</b> forbids, and for the pressure it
   * really met: read back from the charge, the peak is the one of a Falcon Heavy low in its climb.
   * The peak belongs to the first phase of the turn, so this also holds it across the phases after.
   */
  @Test
  void ascentSearch_chargesThePressureItsOwnLauncherForbids() {
    double limit = 20_000.0;
    double charge =
        costOfOneAscent(limitedTo(limit), AtmosphereModel.NRLMSISE)
            - costOfOneAscent(limitedTo(AscentProfile.NO_PRESSURE_LIMIT), AtmosphereModel.NRLMSISE);

    double peak = limit * (1.0 + Math.sqrt(charge / 100.0));
    assertTrue(peak > 30_000.0 && peak < 60_000.0, () -> "peak read back: " + peak + " Pa");
  }

  /** With no air there is no pressure to limit: a vacuum ascent is graded as it always was. */
  @Test
  void ascentSearch_inVacuum_ignoresThePressureLimit() {
    assertEquals(
        costOfOneAscent(limitedTo(AscentProfile.NO_PRESSURE_LIMIT), AtmosphereModel.NONE),
        costOfOneAscent(limitedTo(20_000.0), AtmosphereModel.NONE),
        0.0);
  }

  @Test
  void everyLauncherOfTheCatalogLimitsItsPressure() {
    for (LauncherModel launcher : Launchers.all()) {
      assertTrue(
          Double.isFinite(launcher.ascentProfile().maxDynamicPressure()),
          () -> launcher.id() + " declares no limit");
    }
  }

  private static LauncherModel limitedTo(double maxDynamicPressure) {
    AscentProfile profile = Launchers.FALCON_HEAVY.ascentProfile();
    return new LauncherModel(
        "FALCON_HEAVY_LIMITED",
        "Falcon Heavy with another pressure limit",
        Launchers.FALCON_HEAVY.stages(),
        new AscentProfile(
            profile.verticalAscentDuration(),
            profile.pitchKickAngleDeg(),
            profile.interstageCoastDuration(),
            profile.coreThrottle(),
            profile.dragHandoffAngleDeg(),
            maxDynamicPressure));
  }

  private static double costOfOneAscent(LauncherModel launcher, AtmosphereModel atmosphere) {
    GravityTurnProblem search = ascentSearch(launcher, atmosphere);
    return search.computeCost(search.propagate(new double[] {190.0, 1.0}));
  }

  private static double acceptableAscentCost(LauncherModel launcher) {
    return ascentSearch(launcher, AtmosphereModel.NRLMSISE).getAcceptableCost();
  }

  private static GravityTurnProblem ascentSearch(
      LauncherModel launcher, AtmosphereModel atmosphere) {
    Mission mission = mission(launcher);
    mission.setAtmosphere(atmosphere);
    mission.setCurrentState(mission.getInitialState(AbsoluteDate.J2000_EPOCH));
    GravityTurnFirstBurnStage turn =
        mission.getStages().stream()
            .filter(GravityTurnFirstBurnStage.class::isInstance)
            .map(GravityTurnFirstBurnStage.class::cast)
            .findFirst()
            .orElseThrow();
    return turn.buildProblem(mission);
  }

  private static Mission mission(LauncherModel launcher) {
    return new EarthOrbitMission(
        "profile wiring", LaunchConfiguration.fullyLoaded(launcher, Spacecraft.LEGACY), TARGET_ALT);
  }

  private static double verticalAscentDuration(LauncherModel launcher) {
    Mission mission = mission(launcher);
    ConstantThrustStage verticalAscent = (ConstantThrustStage) mission.getStages().getFirst();
    return verticalAscent.duration;
  }
}
