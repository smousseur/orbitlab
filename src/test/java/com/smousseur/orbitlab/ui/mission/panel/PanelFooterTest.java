package com.smousseur.orbitlab.ui.mission.panel;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.simsilica.lemur.Label;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** How the details of the selected mission word its launch. */
class PanelFooterTest {

  private static HeadlessInterface app;

  private final PanelFooter footer = new PanelFooter(720f);
  private MissionEntry mission;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void composeAMission() {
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
    mission = new MissionEntry(MissionFactory.specFromWizardValues(form, MissionType.LEO));
  }

  @Test
  void writesTheLaunchDateAsTheRestOfTheInterfaceDoes() {
    mission.setScheduledDate(TimeConverter.parseUtcDate("2026-12-19 19:40:10").orElseThrow());

    footer.setSelectedMission(mission);

    assertTrue(texts().contains("2026-12-19 19:40:10"), () -> "shown: " + texts());
  }

  @Test
  void saysWhenNoLaunchIsScheduled() {
    footer.setSelectedMission(mission);

    assertTrue(texts().contains("unscheduled"), () -> "shown: " + texts());
  }

  private List<String> texts() {
    return footer.getNode().descendantMatches(Label.class).stream().map(Label::getText).toList();
  }
}
