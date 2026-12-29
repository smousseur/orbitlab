package com.smousseur.orbitlab.ui.mission.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.core.GuiControl;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgress;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.report.MadeUpMissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * How the details of the selected mission word its launch and the search for its window, and the
 * next step they offer.
 */
class PanelFooterTest {

  private static HeadlessInterface app;

  private static final float WIDTH = 720f;
  private static final float PADDING = 32f;

  /** What the identity line leaves the main button: its width and the gap before it. */
  private static final float BUTTON_ROOM = ActionButton.WIDTH + 12f;

  private final PanelFooter footer = new PanelFooter(WIDTH);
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
    compose("LEO-001");
  }

  private void compose(String name) {
    Map<String, Object> form =
        Map.of(
            "MISSION_NAME", name,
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

  @Test
  void aSearchShowsTheTypedDateAsTheEarliestOne() {
    mission.setScheduledDate(TimeConverter.parseUtcDate("2026-12-20 10:00:00").orElseThrow());
    for (MissionStatus searching : List.of(MissionStatus.CREATING, MissionStatus.UPDATING)) {
      mission.mission().setStatus(searching);
      footer.setSelectedMission(mission);
      assertTrue(texts().contains("from 2026-12-20 10:00:00"), () -> "shown: " + texts());
    }

    mission.mission().setStatus(MissionStatus.DRAFT);
    footer.setSelectedMission(mission);
    assertTrue(texts().contains("2026-12-20 10:00:00"), () -> "shown: " + texts());
  }

  @Test
  void aSearchSaysWhetherItWaitsOrHowLongItHasRun() {
    mission.mission().setStatus(MissionStatus.CREATING);
    MissionProgress progress = new MissionProgress();
    mission.setProgress(progress);

    footer.setSelectedMission(mission);
    assertTrue(texts().contains("Waiting for another search..."), () -> "shown: " + texts());

    progress.start();
    footer.update(0.3f);
    assertTrue(
        texts().contains("Looking for a launch window...   0:00"), () -> "shown: " + texts());
  }

  @Test
  void cutsANameTooLongForTheLineAndNothingElse() {
    compose("Sun-synchronous observation demonstrator of the northern coasts and polar seas");

    footer.setSelectedMission(mission);

    String shown = texts().getFirst();
    assertTrue(shown.startsWith("Sun-synchronous") && shown.endsWith("..."), shown);
    assertEquals("[ DRAFT ]", texts().get(1));
    float line = label(shown).getParent().getControl(GuiControl.class).getPreferredSize().x;
    assertTrue(line <= WIDTH - 2 * PADDING - BUTTON_ROOM, "the line takes " + line + " px");
    assertTrue(line > WIDTH - 2 * PADDING - BUTTON_ROOM - 20f, "cut too short: " + line + " px");
  }

  @Test
  void theWidestAttributesCutTheSiteBeforeTheMainButton() {
    Map<String, Object> form =
        Map.of(
            "MISSION_NAME", "Lunar orbiter",
            "LAUNCH_SITE_NAME", "Kourou - French Guiana",
            "LAUNCH_SITE_LAT", 5.236,
            "LAUNCH_SITE_LONG", -52.769,
            "LAUNCH_SITE_ALT", 14d,
            "LAUNCHER_TYPE", "FALCON_HEAVY",
            "PAYLOAD_TYPE", "LUNAR_ORBITER",
            "PAYLOAD_MASS", 2_000d,
            "LUNAR_ORBIT_ALT", 100d);
    mission = new MissionEntry(MissionFactory.specFromWizardValues(form, MissionType.LUNAR_ORBIT));
    mission.setScheduledDate(TimeConverter.parseUtcDate("2026-12-20 10:00:00").orElseThrow());
    mission.mission().setStatus(MissionStatus.CREATING);

    footer.setSelectedMission(mission);

    List<String> shown = texts();
    String site = shown.get(shown.indexOf("SITE") + 1);
    assertTrue(site.startsWith("Kourou") && site.endsWith("..."), site);
    assertTrue(shown.contains("LUNAR ORBIT") && shown.contains("from 2026-12-20 10:00:00"));
    float line = label("TYPE").getParent().getControl(GuiControl.class).getPreferredSize().x;
    assertTrue(line <= WIDTH - 2 * PADDING - BUTTON_ROOM, "the line takes " + line + " px");
    assertTrue(line > WIDTH - 2 * PADDING - BUTTON_ROOM - 20f, "cut too short: " + line + " px");
  }

  @Test
  void aSiteThatFitsIsShownWhole() {
    footer.setSelectedMission(mission);

    assertTrue(texts().contains("Kourou - French Guiana"), () -> "shown: " + texts());
  }

  @Test
  void aComputedMissionSaysWhetherItsObjectiveIsReached() {
    footer.setSelectedMission(MadeUpMissions.lowOrbit());
    assertEquals(FormStyles.SUCCESS, label("OBJECTIVE REACHED   399.7 x 400.3 km").getColor());

    footer.setSelectedMission(MadeUpMissions.flyby());
    assertEquals(FormStyles.SUCCESS, label("OBJECTIVE REACHED   perilune 100.9 km").getColor());

    footer.setSelectedMission(MadeUpMissions.lostFlyby());
    assertEquals(FormStyles.DANGER, label("OBJECTIVE MISSED").getColor());

    footer.setSelectedMission(MadeUpMissions.cutTooSoon());
    assertEquals(FormStyles.WARNING, label("NOT JUDGED").getColor());
  }

  @Test
  void aFlightThatCouldNotBeReadIsNotAMissedObjective() {
    footer.setSelectedMission(MadeUpMissions.unreadable());

    assertEquals(
        FormStyles.TEXT_SECONDARY,
        label("The flight could not be read: there is no verdict to give.").getColor());
    assertTrue(details().isPresent());
  }

  @Test
  void theDetailsAreOfferedInTheSamePlaceForEveryVerdict() {
    List<Float> places = new ArrayList<>();
    for (MissionEntry computed :
        List.of(
            MadeUpMissions.cutTooSoon(),
            MadeUpMissions.wrongInEveryWay(),
            MadeUpMissions.unreadable())) {
      footer.setSelectedMission(computed);
      footer.getNode().updateLogicalState(0.016f);
      footer.getNode().updateGeometricState();
      Button details = details().orElseThrow();
      places.add(details.getWorldTranslation().x);
      assertTrue(places.getLast() + details.getSize().x <= WIDTH - PADDING);
    }

    assertEquals(1, places.stream().distinct().count(), () -> "at " + places);
  }

  @Test
  void aMissionWithoutAResultOffersNoDetails() {
    footer.setSelectedMission(mission);

    assertTrue(texts().contains("No result yet - run Compute"), () -> "shown: " + texts());
    assertTrue(details().isEmpty());
  }

  @Test
  void aFailureGivesItsReasonAndItsDetails() {
    mission.setLastError("the upper stage is dry");
    mission.mission().setStatus(MissionStatus.FAILED);

    footer.setSelectedMission(mission);

    assertEquals(FormStyles.DANGER, label("ERROR  the upper stage is dry").getColor());
    assertTrue(details().isPresent());
  }

  private Optional<Button> details() {
    return footer.getNode().descendantMatches(Button.class).stream()
        .filter(button -> "Details >".equals(button.getText()))
        .findFirst();
  }

  @Test
  void offersTheNextStepOfTheSelectedMission() {
    mission.mission().setStatus(MissionStatus.DRAFT);
    footer.setSelectedMission(mission);
    assertOffers("Compute", true);

    mission.mission().setStatus(MissionStatus.COMPUTING);
    footer.setSelectedMission(mission);
    assertOffers("Compute", false);

    mission.setEphemeris(SyntheticFlight.overOneMinute());
    mission.mission().setStatus(MissionStatus.READY);
    footer.setSelectedMission(mission);
    assertOffers("Watch", true);
  }

  @Test
  void eachStepReachesItsActionWithTheSelectedMission() {
    List<MissionEntry> computed = new ArrayList<>();
    List<MissionEntry> watched = new ArrayList<>();
    footer.setOnCompute(computed::add);
    footer.setOnWatch(watched::add);

    footer.setSelectedMission(mission);
    mainButton().click();
    assertEquals(List.of(mission), computed);

    mission.mission().setStatus(MissionStatus.READY);
    mission.setEphemeris(SyntheticFlight.overOneMinute());
    footer.setSelectedMission(mission);
    mainButton().click();
    assertEquals(List.of(mission), watched);
    assertEquals(List.of(mission), computed);
  }

  @Test
  void aGreyedStepDoesNothing() {
    List<MissionEntry> asked = new ArrayList<>();
    footer.setOnCompute(asked::add);
    footer.setOnWatch(asked::add);
    for (MissionStatus status : List.of(MissionStatus.COMPUTING, MissionStatus.CREATING)) {
      mission.mission().setStatus(status);
      footer.setSelectedMission(mission);
      mainButton().click();
    }

    assertEquals(List.of(), asked);
  }

  @Test
  void offersNothingWithoutASelectedMission() {
    footer.setSelectedMission(mission);
    footer.setSelectedMission(null);
    assertFalse(texts().contains("Compute"), () -> "shown: " + texts());

    footer.setSelectedMission(mission);
    footer.clear();
    assertFalse(texts().contains("Compute"), () -> "shown: " + texts());
  }

  private void assertOffers(String step, boolean enabled) {
    Button button = mainButton();
    assertEquals(step, button.getText());
    assertEquals(enabled, button.isEnabled(), step + " enabled");
  }

  private Button mainButton() {
    return footer.getNode().descendantMatches(Button.class).stream()
        .filter(button -> List.of("Compute", "Watch").contains(button.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no main button; shown: " + texts()));
  }

  @Test
  void saysNothingWhenThereIsNoMissionToSelect() {
    footer.setSelectedMission(mission);

    footer.clear();

    assertEquals(List.of(), texts());
  }

  private Label label(String text) {
    return footer.getNode().descendantMatches(Label.class).stream()
        .filter(label -> text.equals(label.getText()))
        .findFirst()
        .orElseThrow();
  }

  private List<String> texts() {
    return footer.getNode().descendantMatches(Label.class).stream().map(Label::getText).toList();
  }
}
