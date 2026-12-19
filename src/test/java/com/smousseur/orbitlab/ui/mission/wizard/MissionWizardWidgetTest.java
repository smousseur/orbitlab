package com.smousseur.orbitlab.ui.mission.wizard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Where the Next and the confirmation button lead when a value of the form cannot be used. */
class MissionWizardWidgetTest {

  private static final String SITE = "LAUNCH SITE";
  private static final String PARAMETERS = "PARAMETERS LEO";
  private static final String LAUNCHER = "LAUNCHER & PAYLOAD";

  private static HeadlessInterface app;

  private final List<Map<String, Object>> submitted = new ArrayList<>();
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

  private void open(Map<String, Object> initialValues) {
    ApplicationContext context =
        new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    screen = new Node("screen");
    wizard = new MissionWizardWidget(context, initialValues);
    wizard.setOnSubmit(submitted::add);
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
