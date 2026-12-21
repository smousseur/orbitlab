package com.smousseur.orbitlab.ui.mission.wizard.step;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import com.smousseur.orbitlab.ui.mission.wizard.SiteCoordinates;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The PARAMETERS step as the user meets it: what it says, what it refuses, what it publishes. */
class StepParametersTest {

  private static final String AT_THE_DATE = "the mission leaves at this date";
  private static final String NEXT_WINDOW = "earliest date - leaves at the next launch window";
  private static final String CHOSEN_WINDOW = "best instant of the chosen launch window";
  private static final String DATE_REFUSAL = "expected: yyyy-MM-dd HH:mm:ss";
  private static final String WINDOW_BUTTON = "Launch window >";
  private static final String TARGET_PLANE = "TARGET PLANE (RAAN)";

  private static HeadlessInterface app;

  private final MissionContext missions = new MissionContext();
  private double latitude = 28.5624;
  private StepParameters step;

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
  void buildTheStep() {
    step =
        new StepParameters(
            missions,
            () -> latitude,
            () -> Optional.of(new SiteCoordinates(latitude, -80.577, 3.0)));
    show(MissionProfile.LEO);
  }

  @Test
  void aMissionWithoutANodeLeavesAtItsDate() {
    assertTrue(texts().contains(AT_THE_DATE), texts().toString());
  }

  @Test
  void aMissionWithANodeLeavesAtTheNextWindow() {
    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 45.0));
    frame();

    assertTrue(texts().contains(NEXT_WINDOW), texts().toString());
  }

  @Test
  void aLunarMissionAlwaysWaitsForAWindow() {
    show(MissionProfile.LUNAR);

    assertTrue(texts().contains(NEXT_WINDOW), texts().toString());
  }

  @Test
  void aGeostationaryMissionLeavesAtItsDateWhateverNodeWasTypedOnAnotherCard() {
    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 45.0));
    show(MissionProfile.GEO);

    assertTrue(texts().contains(AT_THE_DATE), texts().toString());
    assertTrue(buttons(WINDOW_BUTTON).isEmpty());
  }

  @Test
  void theDateOfAChosenWindowIsNamedSoUntilSomethingElseIsAskedFor() {
    chooseTheSecondWindow();
    assertTrue(texts().contains(CHOSEN_WINDOW), texts().toString());

    latitude = 5.236;
    frame();
    assertTrue(texts().contains(NEXT_WINDOW), texts().toString());
  }

  @Test
  void aChosenWindowDateThatIsEditedIsTheUsersAgain() {
    chooseTheSecondWindow();
    TextField date = field((String) step.getValues().get(FormField.LAUNCH_DATE.key()));

    date.setText("2027-01-01 00:00:00");
    frame();

    assertTrue(texts().contains(NEXT_WINDOW), texts().toString());
  }

  @Test
  void theDateOpensInTheFormatOfTheApplication() {
    String date = (String) step.getValues().get(FormField.LAUNCH_DATE.key());

    assertTrue(date.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"), date);
  }

  @Test
  void everyRefusedFieldIsMarkedAtOnce() {
    step.applyValues(
        Map.of(
            FormField.LAUNCH_DATE.key(), "tomorrow",
            FormField.MISSION_HORIZON_DAYS.key(), "45",
            FormField.TARGET_INCLINATION.key(), "12",
            FormField.TARGET_RAAN.key(), "east"));

    assertEquals(4, step.validate().size());
    frame();
    assertTrue(texts().contains(DATE_REFUSAL), texts().toString());
    assertTrue(texts().contains("expected: 1 minute to 30 days"), texts().toString());
    assertTrue(
        texts().contains("unreachable - this site reaches 28.563 to 151.437 deg"),
        texts().toString());
    assertTrue(texts().contains("expected: a number of degrees"), texts().toString());
  }

  @Test
  void aRefusalBringsTheLaunchWindowPageBackToTheFields() {
    step.applyValues(
        Map.of(FormField.TARGET_RAAN.key(), 45.0, FormField.LAUNCH_DATE.key(), "tomorrow"));
    frame();
    SimulatedPointer.click(buttons(WINDOW_BUTTON).getFirst());
    frame();

    assertEquals(1, step.validate().size());
    assertFalse(texts().contains(DATE_REFUSAL), texts().toString());
    step.revealRefusal();

    assertTrue(texts().contains(DATE_REFUSAL), texts().toString());
  }

  @Test
  void theWayToTheWindowsIsShownOnlyWhenTheMissionWaitsForOne() {
    assertTrue(buttons(WINDOW_BUTTON).isEmpty(), "no node");

    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 45.0));
    frame();
    assertEquals(1, buttons(WINDOW_BUTTON).size(), "a node");

    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), "east"));
    frame();
    assertTrue(buttons(WINDOW_BUTTON).isEmpty(), "a node that cannot be read");

    show(MissionProfile.LUNAR);
    assertEquals(1, buttons(WINDOW_BUTTON).size(), "the Moon");
  }

  @ParameterizedTest
  @EnumSource(MissionProfile.class)
  void theTargetPlaneStandsOnTheEarthCardsOnly(MissionProfile profile) {
    show(profile);

    assertEquals(
        MissionProfile.earthOrbitProfiles().contains(profile),
        texts().contains(TARGET_PLANE),
        texts().toString());
  }

  @Test
  void aNodeTypedOnOneEarthCardIsStillThereOnTheNext() {
    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 120.0));
    frame();

    show(MissionProfile.POLAR);

    assertEquals(120.0, step.getValues().get(FormField.TARGET_RAAN.key()));
    assertTrue(fields().contains("120.0"), fields().toString());
  }

  @Test
  void theTargetPlaneStandsUnderTheMissionDuration() {
    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 120.0));
    frame();
    step.getNode().updateGeometricState();

    List<TextField> typed = all(TextField.class);
    TextField node = field("120.0");
    TextField duration = typed.getLast();

    assertEquals(
        duration.getWorldTranslation().x, node.getWorldTranslation().x, 0.5f, "x of the node");
  }

  @ParameterizedTest
  @EnumSource(
      value = MissionProfile.class,
      names = {"LEO", "MEO"})
  void anInclinationTheNewSiteCannotReachIsMarkedWithoutWaitingForNext(MissionProfile profile) {
    show(profile);
    step.applyValues(Map.of(FormField.TARGET_INCLINATION.key(), "30"));
    frame();
    assertTrue(texts().stream().noneMatch(text -> text.startsWith("unreachable")));

    latitude = 45.965;
    frame();

    assertTrue(
        texts().contains("unreachable - this site reaches 45.965 to 134.035 deg"),
        texts().toString());
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.001", "1", "30"})
  void takesADurationOfAMinuteToAMonth(String days) {
    step.applyValues(Map.of(FormField.MISSION_HORIZON_DAYS.key(), days));

    assertEquals(List.of(), step.validate());
    assertEquals(days, step.getValues().get(FormField.MISSION_HORIZON_DAYS.key()));
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.0001", "0", "-1", "30.01", "a week", "NaN"})
  void refusesAnyOtherDuration(String days) {
    step.applyValues(Map.of(FormField.MISSION_HORIZON_DAYS.key(), days));

    assertEquals(List.of("expected: 1 minute to 30 days"), step.validate());
  }

  @Test
  void whatTheWizardComputesIsNotPublishedAsAChoice() {
    Map<String, Object> values = step.getValues();

    assertFalse(values.containsKey(FormField.MISSION_HORIZON_DAYS.key()));
    assertFalse(values.containsKey(FormField.TARGET_INCLINATION.key()));
  }

  @Test
  void theProposedInclinationIsAcceptedOnceItIsTheUsers() {
    SimulatedPointer.click(autoSwitches().getFirst());
    frame();

    assertEquals(28.563, step.getValues().get(FormField.TARGET_INCLINATION.key()));
    assertEquals(List.of(), step.validate());
  }

  @Test
  void anInclinationTheNewSiteReachesIsNotRefusedAnyMore() {
    step.applyValues(Map.of(FormField.TARGET_INCLINATION.key(), "12"));
    assertEquals(1, step.validate().size());
    frame();
    assertTrue(texts().stream().anyMatch(text -> text.startsWith("unreachable")));

    latitude = 5.236;
    frame();

    assertTrue(texts().stream().noneMatch(text -> text.startsWith("unreachable")));
  }

  @Test
  void theLaunchWindowPagePromisesNothingWithoutADate() {
    step.applyValues(
        Map.of(FormField.TARGET_RAAN.key(), 45.0, FormField.LAUNCH_DATE.key(), "tomorrow"));
    frame();
    SimulatedPointer.click(buttons(WINDOW_BUTTON).getFirst());
    frame();

    assertTrue(fields().contains("--"), fields().toString());
    assertFalse(texts().contains(AT_THE_DATE), texts().toString());
  }

  @Test
  void theInclinationOnAutoFollowsTheSite() {
    assertTrue(fields().contains("28.563"), fields().toString());

    latitude = 5.236;
    frame();

    assertTrue(fields().contains("5.236"), fields().toString());
  }

  @Test
  void theDurationOnAutoFollowsTheOrbit() {
    List<String> before = fields();
    step.applyValues(
        Map.of(FormField.LEO_PERIGEE_ALT.key(), 1500L, FormField.LEO_APOGEE_ALT.key(), 1500L));
    frame();

    assertNotEquals(before.getLast(), fields().getLast());
    assertFalse(step.getValues().containsKey(FormField.MISSION_HORIZON_DAYS.key()));
  }

  @ParameterizedTest
  @EnumSource(MissionProfile.class)
  void everyCardLeavesRoomAboveTheFooter(MissionProfile profile) {
    show(profile);
    Container page = (Container) step.getNode().getLayout().getChildren().iterator().next();

    Vector3f used = new Vector3f();
    page.getLayout().calculatePreferredSize(used);

    assertTrue(FormStyles.CONTENT_HEIGHT - used.y >= 20f, profile + " takes " + used.y + " px");
  }

  private void chooseTheSecondWindow() {
    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 45.0));
    frame();
    SimulatedPointer.click(buttons(WINDOW_BUTTON).getFirst());
    frame();
    List<Spatial> targets = SimulatedPointer.targets(step.getNode());
    List<Spatial> windows =
        targets.stream()
            .filter(target -> !(target instanceof TextField) && !(target instanceof ActionButton))
            .toList();
    SimulatedPointer.click(windows.get(1));
    frame();
    step.onStepEntered();
    frame();
  }

  private void show(MissionProfile profile) {
    missions.setSelectedMissionType(profile.missionType());
    step.setProfile(profile);
    frame();
  }

  private void frame() {
    step.update(0.016f);
    step.getNode().updateLogicalState(0.016f);
  }

  private List<String> texts() {
    List<String> found = new ArrayList<>();
    for (Label label : all(Label.class)) {
      found.add(label.getText());
    }
    return found;
  }

  private List<String> fields() {
    return all(TextField.class).stream().map(TextField::getText).toList();
  }

  private TextField field(String text) {
    return all(TextField.class).stream()
        .filter(field -> text.equals(field.getText()))
        .findFirst()
        .orElseThrow();
  }

  private List<ActionButton> buttons(String text) {
    return all(ActionButton.class).stream().filter(b -> text.equals(b.getText())).toList();
  }

  /** The "Auto" switches of the page, from top to bottom. */
  private List<Spatial> autoSwitches() {
    return all(Label.class).stream()
        .filter(label -> "Auto".equals(label.getText()))
        .<Spatial>map(Spatial::getParent)
        .toList();
  }

  private <T extends Spatial> List<T> all(Class<T> type) {
    List<T> found = new ArrayList<>();
    step.getNode()
        .depthFirstTraversal(
            spatial -> {
              if (type.isInstance(spatial)) {
                found.add(type.cast(spatial));
              }
            });
    return found;
  }
}
