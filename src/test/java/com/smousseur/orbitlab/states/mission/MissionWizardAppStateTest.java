package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What leaving the wizard costs the mission it was opened on, and what is asked before. */
class MissionWizardAppStateTest {

  private static final String LOSS = "Discard the trajectory of \"Coastal imager\"?";

  private static HeadlessInterface app;

  private Node gui;
  private ApplicationContext context;
  private MissionWizardAppState state;
  private MissionEntry mission;
  private Mission composed;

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
  void addAMission() {
    gui = new Node("gui");
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), gui);
    state = new MissionWizardAppState(context);
    state.initialize(app.getStateManager(), app);
    Map<String, Object> form =
        Map.of(
            "MISSION_NAME", "Coastal imager",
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
    mission.setScheduledDate(TimeConverter.parseUtcDate("2026-12-20 10:00:00").orElseThrow());
    composed = mission.mission();
    context.missionContext().addMission(mission);
  }

  @AfterEach
  void cleanUp() {
    state.cleanup();
  }

  @Test
  void anUnchangedUpdateClosesTheWizardAndTouchesNothing() {
    fly();
    edit();

    update();

    assertFalse(state.isWizardVisible());
    assertFalse(asking());
    assertKeptAsItWas();
  }

  @Test
  void anUnchangedUpdateDoesNotComposeADraftAgainEither() {
    edit();

    update();

    assertFalse(state.isWizardVisible());
    assertSame(composed, mission.mission());
  }

  @Test
  void aChangedMissionWithoutATrajectoryIsUpdatedAtOnce() {
    edit();
    type("Coastal imager", "Renamed");

    update();

    assertFalse(asking());
    assertFalse(state.isWizardVisible());
    assertEquals("Renamed", mission.mission().getName());
  }

  @Test
  void aChangedMissionAsksBeforeItsTrajectoryIsLostUnderTheNameOfTheList() {
    fly();
    edit();
    type("Coastal imager", "Renamed");

    update();

    assertEquals(LOSS, question());
    assertTrue(state.isWizardVisible());
    assertKeptAsItWas();
  }

  @Test
  void sayingNoGoesBackToTheFormAsItWasTyped() {
    fly();
    edit();
    type("Coastal imager", "Renamed");
    for (Runnable no : List.<Runnable>of(() -> press("Cancel"), this::escape)) {
      update();
      no.run();

      assertFalse(asking());
      assertTrue(state.isWizardVisible());
      assertKeptAsItWas();
      press("PARAMETERS");
      assertEquals("Renamed", field("Renamed").getText());
    }
  }

  @Test
  void sayingYesUpdatesTheMissionInTheChosenMode() {
    fly();
    mission.chooseOptimizationType(OptimizationType.BALANCED);
    edit();
    type("Coastal imager", "Renamed");
    update();

    press("Discard");

    assertFalse(asking());
    assertFalse(state.isWizardVisible());
    assertEquals("Renamed", mission.mission().getName());
    assertEquals(OptimizationType.BALANCED, mission.getOptimizationType());
    assertTrue(mission.getEphemeris().isEmpty());
  }

  @Test
  void aValueThatCannotBeUsedIsShownBeforeAnythingIsAsked() {
    fly();
    edit();
    type("2026-12-20 10:00:00", "tomorrow");

    update();

    assertFalse(asking());
    assertTrue(state.isWizardVisible());
    assertEquals("tomorrow", field("tomorrow").getText());
  }

  @Test
  void leavingAnUnchangedMissionAsksNothing() {
    for (Runnable leave : List.<Runnable>of(this::escape, this::clickTheCross)) {
      edit();

      leave.run();

      assertFalse(asking());
      assertFalse(state.isWizardVisible());
    }
  }

  @Test
  void leavingAChangedMissionAsks() {
    for (Runnable leave : List.<Runnable>of(this::escape, this::clickTheCross)) {
      edit();
      type("Coastal imager", "Renamed");

      leave.run();

      assertEquals("Discard changes?", question());
      press("Discard");
      assertFalse(state.isWizardVisible());
      assertEquals("Coastal imager", mission.mission().getName());
    }
  }

  @Test
  void leavingANewMissionAlwaysAsks() {
    for (Runnable leave : List.<Runnable>of(this::escape, this::clickTheCross)) {
      open(null);

      leave.run();

      assertEquals("Discard this mission?", question());
      press("Discard");
      assertFalse(state.isWizardVisible());
    }
  }

  private void fly() {
    mission.setEphemeris(SyntheticFlight.overOneMinute());
    mission.mission().setStatus(MissionStatus.READY);
  }

  private void assertKeptAsItWas() {
    assertSame(composed, mission.mission());
    assertTrue(mission.getEphemeris().isPresent());
    assertEquals(MissionStatus.READY, mission.mission().getStatus());
  }

  private void open(MissionEntry edited) {
    context
        .eventBus()
        .publishUiNavigation(
            new EventBus.UiNavigationEvent.OpenMissionWizard(edited == null ? null : edited.id()));
    frame();
  }

  /** Opens the wizard on the mission, on the step of its name and of its date. */
  private void edit() {
    open(mission);
    press("PARAMETERS");
  }

  /** Goes to the last step and confirms. */
  private void update() {
    press("LAUNCHER");
    press("Update");
  }

  private void escape() {
    context.hudSurfaces().dismissTopmost();
    frame();
  }

  private void clickTheCross() {
    Spatial cross =
        modal().descendantMatches(Panel.class).stream()
            .filter(
                panel ->
                    panel.getBackground() instanceof QuadBackgroundComponent skin
                        && skin.getTexture() != null
                        && "icon-close".equals(HeadlessInterface.drawing(skin.getTexture())))
            .findFirst()
            .orElseThrow();
    SimulatedPointer.click(listening(cross));
    frame();
  }

  /**
   * Clicks what carries a text, a button or a step of the wizard, on the question when there is
   * one: it is drawn last.
   */
  private void press(String text) {
    Label label =
        modal().descendantMatches(Label.class).stream()
            .filter(candidate -> text.equals(candidate.getText()))
            .reduce((below, above) -> above)
            .orElseThrow(() -> new AssertionError("nothing reads " + text));
    if (label instanceof Button button) {
      button.click();
    } else {
      SimulatedPointer.click(listening(label));
    }
    frame();
  }

  private static Spatial listening(Spatial element) {
    Spatial target = element;
    while (target.getControl(MouseEventControl.class) == null) {
      target = target.getParent();
    }
    return target;
  }

  private void type(String current, String typed) {
    field(current).setText(typed);
    frame();
  }

  private TextField field(String text) {
    return modal().descendantMatches(TextField.class).stream()
        .filter(field -> text.equals(field.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no field holds " + text));
  }

  private boolean asking() {
    return !questions().isEmpty();
  }

  private String question() {
    List<String> questions = questions();
    assertEquals(1, questions.size(), questions::toString);
    return questions.getFirst();
  }

  private List<String> questions() {
    return modal().descendantMatches(Label.class).stream()
        .map(Label::getText)
        .filter(text -> text.startsWith("Discard") && text.endsWith("?"))
        .toList();
  }

  /** Two of them: what is clicked is sent as an event, and read by the next one. */
  private void frame() {
    for (int i = 0; i < 2; i++) {
      state.update(0.016f);
      gui.updateLogicalState(0.016f);
      gui.updateGeometricState();
    }
  }

  private Node modal() {
    return context.guiGraph().getModalNode();
  }
}
