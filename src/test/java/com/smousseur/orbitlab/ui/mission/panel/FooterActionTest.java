package com.smousseur.orbitlab.ui.mission.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The next step the footer offers, for each state a mission can be in. */
class FooterActionTest {

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  @Test
  void aMissionWhoseWindowIsSearchedCannotBeComputedYet() {
    assertEquals(FooterAction.COMPUTE_GREYED, FooterAction.of(in(MissionStatus.CREATING)));
    assertEquals(FooterAction.COMPUTE_GREYED, FooterAction.of(in(MissionStatus.UPDATING)));
  }

  @Test
  void aDraftOrAFailureIsComputed() {
    assertEquals(FooterAction.COMPUTE, FooterAction.of(in(MissionStatus.DRAFT)));
    assertEquals(FooterAction.COMPUTE, FooterAction.of(in(MissionStatus.FAILED)));
  }

  @Test
  void aComputationUnderWayCannotBeStartedAgain() {
    assertEquals(FooterAction.COMPUTE_GREYED, FooterAction.of(in(MissionStatus.COMPUTING)));
  }

  @Test
  void aResultOfAnotherModeIsComputedAgain() {
    MissionEntry mission = computed();
    mission.chooseOptimizationType(OptimizationType.PRECISE);

    assertEquals(FooterAction.COMPUTE, FooterAction.of(mission));
  }

  @Test
  void aComputedMissionIsWatched() {
    assertEquals(FooterAction.WATCH, FooterAction.of(computed()));
  }

  @Test
  void aMissionSaidReadyBeforeItsTrajectoryIsThereCannotBeWatchedYet() {
    assertEquals(FooterAction.WATCH_GREYED, FooterAction.of(in(MissionStatus.READY)));
  }

  private static MissionEntry computed() {
    MissionEntry mission = in(MissionStatus.READY);
    mission.setEphemeris(SyntheticFlight.overOneMinute());
    return mission;
  }

  private static MissionEntry in(MissionStatus status) {
    Map<String, Object> form =
        Map.of(
            "MISSION_NAME", "LEO-001",
            "LAUNCH_SITE_NAME", "Kourou - French Guiana",
            "LAUNCH_SITE_LAT", 5.236,
            "LAUNCH_SITE_LONG", -52.769,
            "LAUNCH_SITE_ALT", 14d,
            "LAUNCHER_TYPE", "FALCON_HEAVY",
            "PAYLOAD_TYPE", "EARTH_OBS_SAT",
            "PAYLOAD_MASS", 10_000d,
            "LEO_PERIGEE_ALT", 400d,
            "LEO_APOGEE_ALT", 400d);
    MissionEntry mission =
        new MissionEntry(MissionFactory.specFromWizardValues(form, MissionType.LEO));
    mission.mission().setStatus(status);
    return mission;
  }
}
