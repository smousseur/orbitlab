package com.smousseur.orbitlab.ui.mission.wizard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Where the Next and the confirmation button lead when a value of the form cannot be used, and when
 * the form of an existing mission counts as changed.
 */
class MissionWizardWidgetTest {

  private static final String SITE = "LAUNCH SITE";
  private static final String PARAMETERS = "PARAMETERS LEO";
  private static final String LAUNCHER = "LAUNCHER & PAYLOAD";

  private static HeadlessInterface app;

  private final List<Map<String, Object>> submitted = new ArrayList<>();
  private int cancelled;
  private Node screen;
  private MissionWizardWidget wizard;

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
  void openOnANewMission() {
    open(null);
  }

  @Test
  void nextLeavesASiteThatCanBeUsed() {
    wizard.goToStep(MissionWizardStep.SITE);

    next();

    assertTrue(shows(PARAMETERS));
  }

  @Test
  void nextStaysOnASiteThatCannotAndMarksIt() {
    wizard.goToStep(MissionWizardStep.SITE);
    type("5.236", "123");

    next();

    assertTrue(shows(SITE));
    assertMarked("123");
  }

  @Test
  void nextStaysOnTheParametersAndShowsThePageOfTheRefusedOne() {
    open(Map.of(FormField.TARGET_RAAN.key(), "north"));
    wizard.goToStep(MissionWizardStep.PARAMETERS);

    next();

    assertMarked("north");
  }

  @Test
  void createSubmitsTheFormOnceWhenAllOfItCanBeUsed() {
    wizard.goToStep(MissionWizardStep.LAUNCHER);

    next();

    assertEquals(1, submitted.size());
    assertEquals(5.236, submitted.getFirst().get(FormField.LAUNCH_SITE_LAT.key()));
  }

  @Test
  void createGoesBackToTheFirstRefusedStepWithEveryFieldMarked() {
    wizard.goToStep(MissionWizardStep.SITE);
    type("5.236", "123");
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    type("10000", "heavy");

    next();

    assertTrue(shows(SITE));
    assertMarked("123");
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    assertMarked("heavy");
    assertEquals(List.of(), submitted);
  }

  @Test
  void createGoesBackToTheParametersOnThePageOfTheRefusedOne() {
    open(Map.of(FormField.TARGET_RAAN.key(), "north"));
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    type("10000", "heavy");

    next();

    assertMarked("north");
    assertEquals(List.of(), submitted);
  }

  @Test
  void createStaysOnTheLauncherWhenOnlyItsMassIsRefused() {
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    type("10000", "heavy");

    next();

    assertTrue(shows(LAUNCHER));
    assertMarked("heavy");
    assertEquals(List.of(), submitted);
  }

  @Test
  void createSaysWhyAMissionWhoseFieldsAreRightCannotBeFlown() {
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    SimulatedPointer.click(label("Deorbit at end of mission").getParent());
    SimulatedPointer.click(label("Earth observation satellite").getParent());
    SimulatedPointer.click(label("GEO communications satellite").getParent());

    next();

    assertTrue(shows(LAUNCHER));
    assertTrue(
        labels().stream()
            .anyMatch(label -> label.getText().startsWith("The payload carries a disposal")));
    assertEquals(List.of(), submitted);
  }

  @ParameterizedTest
  @EnumSource(MissionProfile.class)
  void aReopenedMissionIsUnchangedWhateverIsLookedAt(MissionProfile profile) {
    open(WizardPrefill.fromEntry(mission(profile)), profile.missionType());
    assertFalse(wizard.isModified());

    for (MissionWizardStep step : MissionWizardStep.values()) {
      wizard.goToStep(step);
      frame();
      assertFalse(wizard.isModified(), step::name);
    }
    wizard.goToStep(MissionWizardStep.PARAMETERS);
    if (profile != MissionProfile.GEO) {
      ((Button) label("Launch window >")).click();
      frame();
      assertFalse(wizard.isModified(), "the launch windows have been looked at");
    }
  }

  @Test
  void roundingAValueForTheFormIsNotAChange() {
    MissionEntry entry = mission(MissionProfile.LEO);
    Map<String, Object> values = WizardPrefill.fromEntry(entry);
    values.put(FormField.LEO_PERIGEE_ALT.key(), 412.37);
    values.put(FormField.LEO_APOGEE_ALT.key(), 655.62);

    open(values);

    assertFalse(wizard.isModified());
  }

  @Test
  void aValueChangedThenPutBackIsNotAChange() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.LEO)));
    wizard.goToStep(MissionWizardStep.SITE);

    type("5.236", "7.5");
    frame();
    assertTrue(wizard.isModified());

    type("7.5", "5.236");
    frame();
    assertFalse(wizard.isModified());
  }

  /** Read as the value it falls back on, an entry nobody can use would be lost without a word. */
  @ParameterizedTest
  @EnumSource(MissionProfile.class)
  void anythingTypedInAnyFieldIsAChangeEvenWhenItCannotBeRead(MissionProfile profile) {
    open(WizardPrefill.fromEntry(mission(profile)), profile.missionType());
    Set<TextField> fields = fieldsOfEveryPage(profile);
    assertTrue(fields.size() >= 8, () -> fields.size() + " fields have been found");

    for (TextField field : fields) {
      String opened = field.getText();

      field.setText(opened + "?");
      assertTrue(wizard.isModified(), () -> "typed after \"" + opened + "\"");

      field.setText(opened);
      assertFalse(wizard.isModified(), () -> "back to \"" + opened + "\"");
    }
  }

  /** Those a pointer can reach: the others are read only, and follow what is typed elsewhere. */
  private Set<TextField> fieldsOfEveryPage(MissionProfile profile) {
    Set<TextField> fields = new LinkedHashSet<>();
    for (MissionWizardStep step : MissionWizardStep.values()) {
      wizard.goToStep(step);
      frame();
      fields.addAll(screen.descendantMatches(TextField.class));
    }
    if (profile != MissionProfile.GEO) {
      wizard.goToStep(MissionWizardStep.PARAMETERS);
      ((Button) label("Launch window >")).click();
      frame();
      fields.addAll(screen.descendantMatches(TextField.class));
    }
    fields.removeIf(field -> field.getControl(MouseEventControl.class) == null);
    return fields;
  }

  @Test
  void anAltitudeStillBeingTypedIsAChange() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.POLAR)));
    wizard.goToStep(MissionWizardStep.PARAMETERS);
    TextField altitude = altitudeOf(MissionProfile.POLAR);

    GuiGlobals.getInstance().requestFocus(altitude);
    frame();
    altitude.setText("650");
    frame();

    assertTrue(wizard.isModified());
  }

  @Test
  void anAltitudeIsTakenWhenItsStepIsLeftByTheStepper() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.POLAR)));
    wizard.goToStep(MissionWizardStep.PARAMETERS);
    TextField altitude = altitudeOf(MissionProfile.POLAR);
    GuiGlobals.getInstance().requestFocus(altitude);
    frame();
    altitude.setText("650");
    frame();

    wizard.goToStep(MissionWizardStep.LAUNCHER);
    frame();
    next();

    assertEquals(1, submitted.size());
    assertEquals(650L, submitted.getFirst().get(FormField.LEO_PERIGEE_ALT.key()));
  }

  private TextField altitudeOf(MissionProfile profile) {
    String shown = Long.toString(Math.round(profile.altitudes().defaultKm()));
    return screen.descendantMatches(TextField.class).stream()
        .filter(field -> shown.equals(field.getText()))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void updateShowsTheValueThatCannotBeReadRatherThanLeaving() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.LEO)));
    wizard.goToStep(MissionWizardStep.SITE);
    type("14", "1O0");
    wizard.goToStep(MissionWizardStep.LAUNCHER);

    next();

    assertEquals(0, cancelled);
    assertEquals(List.of(), submitted);
    assertTrue(shows(SITE));
    assertMarked("1O0");
  }

  @Test
  void aNewNameIsAChange() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.LEO)));
    wizard.goToStep(MissionWizardStep.PARAMETERS);

    type("Reopened", "Renamed");
    frame();

    assertTrue(wizard.isModified());
  }

  @Test
  void updateLeavesLikeCancelWhenNothingHasChanged() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.LEO)));
    wizard.goToStep(MissionWizardStep.LAUNCHER);

    next();

    assertEquals(1, cancelled);
    assertEquals(List.of(), submitted);
  }

  @Test
  void updateSubmitsAFormThatHasChanged() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.LEO)));
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    type("10000", "9000");

    next();

    assertEquals(0, cancelled);
    assertEquals(1, submitted.size());
  }

  /** The mission a card creates when only a vehicle that can fly it is chosen. */
  private MissionEntry mission(MissionProfile profile) {
    Map<String, Object> form = new HashMap<>();
    form.put(FormField.MISSION_PROFILE.key(), profile.name());
    form.put(FormField.MISSION_NAME.key(), "Reopened");
    form.put(FormField.LAUNCH_DATE.key(), "2026-12-20 10:00:00");
    if (profile == MissionProfile.MEO) {
      form.put(FormField.LAUNCHER_TYPE.key(), "ARIANE_64");
    } else if (profile == MissionProfile.GEO) {
      form.put(FormField.PAYLOAD_TYPE.key(), "GEO_SAT");
      form.put(FormField.PAYLOAD_MASS.key(), 2_000.0);
    }
    open(form, profile.missionType());
    MissionEntry entry =
        new MissionEntry(
            MissionFactory.specFromWizardValues(wizard.getAllValues(), profile.missionType()));
    entry.setScheduledDate(TimeConverter.parseUtcDate("2026-12-20 10:00:00").orElseThrow());
    assertEquals(profile, MissionProfile.of(entry.spec().orElseThrow()));
    return entry;
  }

  private void open(Map<String, Object> initialValues) {
    open(initialValues, MissionType.LEO);
  }

  private void open(Map<String, Object> initialValues, MissionType type) {
    ApplicationContext context =
        new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    context.missionContext().setSelectedMissionType(type);
    cancelled = 0;
    submitted.clear();
    screen = new Node("screen");
    wizard = new MissionWizardWidget(context, initialValues);
    wizard.setOnSubmit(submitted::add);
    wizard.setOnCancel(() -> cancelled++);
    wizard.attachTo(screen);
    frame();
  }

  /** Presses the button that is Next, and Create on the last step. */
  private void next() {
    frame();
    wizard.goNext();
    frame();
  }

  private void frame() {
    wizard.update(0.016f, new Camera(1280, 800));
    screen.updateLogicalState(0.016f);
    screen.updateGeometricState();
  }

  private void type(String current, String typed) {
    field(current).setText(typed);
  }

  private void assertMarked(String text) {
    assertEquals(FormStyles.DANGER, field(text).getColor());
  }

  /** The field on screen that holds a text. */
  private TextField field(String text) {
    return screen.descendantMatches(TextField.class).stream()
        .filter(field -> field.getText().equals(text))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no field on screen holds " + text));
  }

  private boolean shows(String text) {
    return labels().stream().anyMatch(label -> label.getText().equals(text));
  }

  private Label label(String text) {
    return labels().stream()
        .filter(label -> label.getText().equals(text))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no label on screen reads " + text));
  }

  private List<Label> labels() {
    return screen.descendantMatches(Label.class);
  }
}
