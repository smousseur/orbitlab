package com.smousseur.orbitlab.simulation.mission.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What becomes of the selection when a mission leaves the session. */
class MissionContextSelectionTest {

  private final MissionContext missions = new MissionContext();

  @BeforeAll
  static void readOrekitData() {
    OrekitService.get().initialize();
  }

  @Test
  void nothingIsSelectedOnceTheSelectedMissionIsGone() {
    MissionEntry gone = mission();
    mission();
    missions.setSelectedMissionId(gone.id());

    missions.removeMission(gone.id());

    assertNull(missions.getSelectedMissionId());
  }

  @Test
  void theSelectionOutlivesTheOtherMissions() {
    MissionEntry gone = mission();
    MissionEntry kept = mission();
    missions.setSelectedMissionId(kept.id());

    missions.removeMission(gone.id());

    assertEquals(kept.id(), missions.getSelectedMissionId());
  }

  private MissionEntry mission() {
    MissionEntry entry =
        new MissionEntry(
            MissionFactory.specFromWizardValues(
                Map.of(
                    "MISSION_NAME", "Coastal imager",
                    "LAUNCH_SITE_LAT", 5.236,
                    "LAUNCH_SITE_LONG", -52.769,
                    "LAUNCH_SITE_ALT", 14d,
                    "LAUNCHER_TYPE", "FALCON_HEAVY",
                    "PAYLOAD_TYPE", "EARTH_OBS_SAT",
                    "PAYLOAD_MASS", 10_000d,
                    "LEO_PERIGEE_ALT", 400d,
                    "LEO_APOGEE_ALT", 400d),
                MissionType.LEO));
    missions.addMission(entry);
    return entry;
  }
}
