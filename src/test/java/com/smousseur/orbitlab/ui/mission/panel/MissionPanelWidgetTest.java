package com.smousseur.orbitlab.ui.mission.panel;

import static com.smousseur.orbitlab.simulation.mission.OptimizationType.BALANCED;
import static com.smousseur.orbitlab.simulation.mission.OptimizationType.FAST;
import static com.smousseur.orbitlab.simulation.mission.OptimizationType.PRECISE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/**
 * What is asked before a trajectory is lost and what is not, and which mission the window has
 * selected and shows.
 */
class MissionPanelWidgetTest {

  /** The width the dialog leaves its question. */
  private static final float QUESTION_ROOM = 332f;

  private static HeadlessInterface app;

  private ApplicationContext context;
  private Node screen;
  private MissionPanelWidget window;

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
  void openTheWindow() {
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    screen = new Node("screen");
    window = new MissionPanelWidget(context);
    window.attachTo(screen);
  }

  @Test
  void choosingAModeAsksNothingAndLosesNothing() {
    MissionEntry computed = computed("Coastal imager");

    choose("precise");

    assertFalse(asking());
    assertEquals(PRECISE, computed.getChosenOptimizationType());
    assertKeptAsItWas(computed);
    assertNothingIsComputed();
    click("Coastal imager");
    assertTrue(footer().contains("Result computed in Fast"), () -> "shown: " + footer());
  }

  @Test
  void theFooterFollowsTheChosenModeOfTheSelectedMission() {
    MissionEntry computed = computed("Coastal imager");
    click("Coastal imager");

    computed.chooseOptimizationType(BALANCED);
    frame();
    assertTrue(footer().contains("Result computed in Fast"), () -> "shown: " + footer());

    computed.chooseOptimizationType(FAST);
    frame();
    assertFalse(footer().contains("Result computed in Fast"), () -> "shown: " + footer());
  }

  @Test
  void aMissionWithoutATrajectoryIsComputedAtOnce() {
    MissionEntry draft = mission("Coastal imager");

    compute();

    assertFalse(asking());
    assertComputed(draft);
  }

  @Test
  void aTrajectoryIsNotLostBeforeTheQuestionIsAnswered() {
    MissionEntry computed = computed("Coastal imager");

    compute();

    assertNothingIsComputed();
    assertEquals("Discard the trajectory of \"Coastal imager\"?", question().getText());
    assertEquals(
        FormStyles.DESTRUCTIVE,
        ((TbtQuadBackgroundComponent) button("Discard").getBorder()).getColor());
    assertKeptAsItWas(computed);
  }

  @Test
  void cancelKeepsTheTrajectory() {
    MissionEntry computed = computed("Coastal imager");
    compute();

    press("Cancel");

    assertFalse(asking());
    assertKeptAsItWas(computed);
    assertNothingIsComputed();
  }

  @Test
  void escapeKeepsTheTrajectory() {
    MissionEntry computed = computed("Coastal imager");
    compute();

    context.hudSurfaces().dismissTopmost();

    assertFalse(asking());
    assertKeptAsItWas(computed);
    assertNothingIsComputed();
  }

  @Test
  void discardComputesTheMissionOnce() {
    MissionEntry computed = computed("Coastal imager");
    compute();

    press("Discard");

    assertFalse(asking());
    assertComputed(computed);
  }

  @Test
  void asksOneQuestionAtATime() {
    computed("Coastal imager");
    SimulatedPointer.click(drawing("icon-action-delete-white"));
    int asked = dialogs().getQuantity();

    compute();

    assertEquals(asked, dialogs().getQuantity());
    assertEquals("Delete \"Coastal imager\"?", question().getText());
  }

  @Test
  void cutsALongNameAndKeepsTheEndOfTheQuestion() {
    computed("Sun-synchronous observation demonstrator of the northern coasts");

    compute();

    String asked = question().getText();
    assertTrue(asked.startsWith("Discard the trajectory of \"Sun-"), asked);
    assertTrue(asked.endsWith("...\"?"), asked);
    assertTrue(question().getFont().getLineWidth(asked) <= QUESTION_ROOM, asked);
  }

  @Test
  void aDeletionIsStillAskedInItsOwnWords() {
    mission("Coastal imager");

    SimulatedPointer.click(drawing("icon-action-delete-white"));

    assertEquals("Delete \"Coastal imager\"?", question().getText());
    press("Delete");
    assertEquals(List.of(), context.missionContext().getMissions());
  }

  @Test
  void aComputationIsNotStoppedBeforeTheQuestionIsAnswered() {
    MissionEntry computing = computing("Coastal imager");

    SimulatedPointer.click(drawing("icon-action-stop-white"));
    frame();

    assertEquals("Stop computing \"Coastal imager\"?", question().getText());
    assertEquals(
        FormStyles.DESTRUCTIVE,
        ((TbtQuadBackgroundComponent) button("Stop").getBorder()).getColor());
    assertNull(context.eventBus().pollMissionAction());

    press("Stop");

    assertFalse(asking());
    EventBus.MissionActionRequest request = context.eventBus().pollMissionAction();
    assertEquals(computing.id(), request.missionId());
    assertEquals(EventBus.MissionAction.STOP, request.action());
    assertNull(context.eventBus().pollMissionAction());
  }

  @Test
  void cancelLetsTheComputationGoOn() {
    computing("Coastal imager");
    SimulatedPointer.click(drawing("icon-action-stop-white"));

    press("Cancel");

    assertFalse(asking());
    assertNull(context.eventBus().pollMissionAction());
  }

  @Test
  void theQuestionGoesAwayWithTheComputationItIsAbout() {
    MissionEntry computing = computing("Coastal imager");
    computing("Polar survey");
    for (MissionStatus end : List.of(MissionStatus.READY, MissionStatus.FAILED)) {
      computing.mission().setStatus(MissionStatus.COMPUTING);
      frame();
      SimulatedPointer.click(drawing("icon-action-stop-white"));
      frame();
      assertTrue(asking(), end::name);

      computing.mission().setStatus(end);
      frame();

      assertFalse(asking(), end::name);
    }
    assertNull(context.eventBus().pollMissionAction());
  }

  @Test
  void theQuestionGoesAwayWithItsMission() {
    MissionEntry computing = computing("Coastal imager");
    SimulatedPointer.click(drawing("icon-action-stop-white"));

    context.missionContext().removeMission(computing.id());
    frame();

    assertFalse(asking());
  }

  /** Only the question about a computation ends with one. */
  @Test
  void theOtherQuestionsWaitForTheirAnswer() {
    computed("Coastal imager");
    compute();

    frame();

    assertTrue(asking());
  }

  @Test
  void aClickOnARowSelectsTheMissionForTheWholeSession() {
    MissionEntry imager = mission("Coastal imager");

    click("Coastal imager");
    assertEquals(imager.id(), context.missionContext().getSelectedMissionId());

    click("Coastal imager");
    assertNull(context.missionContext().getSelectedMissionId());
  }

  @Test
  void theSelectionOutlivesTheWindow() {
    mission("Coastal imager");
    mission("Polar survey");
    click("Polar survey");

    reopen();

    assertTrue(footer().contains("Polar survey"), () -> "shown: " + footer());
  }

  @Test
  void deletingTheSelectedMissionSelectsNothing() {
    mission("Coastal imager");
    click("Coastal imager");

    SimulatedPointer.click(drawing("icon-action-delete-white"));
    press("Delete");

    assertNull(context.missionContext().getSelectedMissionId());
  }

  @Test
  void theListGoesToTheMissionSelectedElsewhere() {
    List<MissionEntry> eight = eightMissions();

    select(eight.get(7));
    assertEquals(List.of("Mission 8"), page());

    select(eight.get(0));
    assertEquals(7, page().size());
  }

  @Test
  void theListOpensOnThePageOfTheSelectedMission() {
    select(eightMissions().get(7));

    reopen();

    assertEquals(List.of("Mission 8"), page());
  }

  @Test
  void theArrowsTurnThePageAndLeaveTheSelection() {
    MissionEntry first = eightMissions().getFirst();
    select(first);

    SimulatedPointer.click(drawing("icon-pager-next"));
    first.setScheduledDate(AbsoluteDate.J2000_EPOCH);
    frame();

    assertEquals(List.of("Mission 8"), page());
    assertEquals(first.id(), context.missionContext().getSelectedMissionId());
    assertTrue(footer().contains("Mission 1"), () -> "shown: " + footer());
  }

  @Test
  void theDetailsGiveWayToAMissionSelectedElsewhere() {
    MissionEntry failed = mission("Heavy demonstrator");
    failed.mission().setStatus(MissionStatus.FAILED);
    failed.setLastError("The upper stage runs dry");
    select(failed);
    SimulatedPointer.click(buttonOf(screen, "Details >"));
    assertEquals(List.of(), page(), "the details are shown");

    MissionEntry created = mission("Coastal imager");
    assertEquals(List.of(), page(), "another mission does not close the details by itself");
    select(created);

    assertEquals(List.of("Heavy demonstrator", "Coastal imager"), page());
  }

  @Test
  void aMissionWhoseWindowIsSearchedCanBeDeleted() {
    MissionEntry searched = mission("Moon probe");
    searched.mission().setStatus(MissionStatus.CREATING);
    frame();

    SimulatedPointer.click(drawing("icon-action-delete-white"));
    assertEquals("Delete \"Moon probe\"?", question().getText());
    press("Delete");

    assertEquals(List.of(), context.missionContext().getMissions());
  }

  @Test
  void watchAsksForTheSelectedMissionToBeWatched() {
    MissionEntry computed = computed("Coastal imager");
    click("Coastal imager");

    SimulatedPointer.click(buttonOf(root(), "Watch"));
    frame();

    EventBus.UiNavigationEvent.WatchMission request = context.eventBus().pollWatchMission();
    assertEquals(computed.id(), request.missionId());
    assertNothingIsComputed();
  }

  @Test
  void computeFromTheFooterAsksBeforeATrajectoryIsLost() {
    MissionEntry computed = computed("Coastal imager");
    computed.chooseOptimizationType(PRECISE);
    click("Coastal imager");

    SimulatedPointer.click(buttonOf(root(), "Compute"));
    frame();

    assertEquals("Discard the trajectory of \"Coastal imager\"?", question().getText());
    assertNothingIsComputed();
  }

  @Test
  void watchTakesThePlaceOfComputeWhenTheComputationEnds() {
    MissionEntry underWay = mission("Coastal imager");
    underWay.mission().setStatus(MissionStatus.COMPUTING);
    click("Coastal imager");
    assertFalse(buttonOf(root(), "Compute").isEnabled());

    underWay.setEphemeris(SyntheticFlight.overOneMinute());
    underWay.mission().setStatus(MissionStatus.READY);
    frame();

    assertTrue(buttonOf(root(), "Watch").isEnabled());
  }

  @Test
  void aWindowWithoutAMissionLeavesItsFooterEmpty() {
    frame();
    assertEquals(List.of(), footer());

    mission("Coastal imager");
    assertEquals(List.of("Select a mission to see details"), footer());
  }

  private List<MissionEntry> eightMissions() {
    return IntStream.rangeClosed(1, 8).mapToObj(index -> mission("Mission " + index)).toList();
  }

  private void select(MissionEntry entry) {
    context.missionContext().setSelectedMissionId(entry.id());
    frame();
  }

  private void click(String mission) {
    SimulatedPointer.click(row(mission));
    frame();
  }

  private void reopen() {
    window.close();
    window = new MissionPanelWidget(context);
    window.attachTo(screen);
    frame();
  }

  /** The names of the missions on the page shown, none when the list is not. */
  private List<String> page() {
    List<String> shown = texts(listed());
    return context.missionContext().getMissions().stream()
        .map(entry -> entry.mission().getName())
        .filter(shown::contains)
        .toList();
  }

  /** What the bottom of the window says. */
  private List<String> footer() {
    return texts(root().getChild(root().getQuantity() - 1));
  }

  /** The list, or an empty node when the details are shown in its place. */
  private Spatial listed() {
    Spatial content = root().getChild(1);
    boolean list = texts(content).contains("+ New mission");
    return list ? content : new Node("no list");
  }

  private Node root() {
    return (Node) screen.getChild(0);
  }

  private Spatial row(String mission) {
    Spatial element =
        screen.descendantMatches(Label.class).stream()
            .filter(label -> mission.equals(label.getText()))
            .findFirst()
            .orElseThrow(() -> new AssertionError(mission + " is not on the page"));
    while (element.getControl(MouseEventControl.class) == null) {
      element = element.getParent();
    }
    return element;
  }

  private static List<String> texts(Spatial surface) {
    return ((Node) surface).descendantMatches(Label.class).stream().map(Label::getText).toList();
  }

  private MissionEntry mission(String name) {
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
    MissionEntry entry =
        new MissionEntry(MissionFactory.specFromWizardValues(form, MissionType.LEO));
    context.missionContext().addMission(entry);
    frame();
    return entry;
  }

  private MissionEntry computed(String name) {
    MissionEntry entry = mission(name);
    entry.setEphemeris(SyntheticFlight.overOneMinute());
    entry.mission().setStatus(MissionStatus.READY);
    frame();
    return entry;
  }

  private MissionEntry computing(String name) {
    MissionEntry entry = mission(name);
    entry.mission().setStatus(MissionStatus.COMPUTING);
    frame();
    return entry;
  }

  /** Asks for the only mission to be computed. */
  private void compute() {
    SimulatedPointer.click(drawing("icon-action-compute-white"));
    frame();
  }

  private void assertComputed(MissionEntry entry) {
    EventBus.MissionActionRequest request = context.eventBus().pollMissionAction();
    assertEquals(entry.id(), request.missionId());
    assertEquals(EventBus.MissionAction.OPTIMIZE, request.action());
    assertNothingIsComputed();
  }

  private void assertNothingIsComputed() {
    assertNull(context.eventBus().pollMissionAction());
  }

  private static void assertKeptAsItWas(MissionEntry entry) {
    assertEquals(FAST, entry.getOptimizationType());
    assertTrue(entry.getEphemeris().isPresent());
  }

  /** Opens the only mission's modes and clicks one of them. */
  private void choose(String mode) {
    SimulatedPointer.enter(drawing("mode-fast-white").getParent());
    SimulatedPointer.click(drawing("mode-" + mode + "-white").getParent());
    frame();
  }

  private void press(String verb) {
    SimulatedPointer.click(button(verb));
    frame();
  }

  private Button button(String verb) {
    return buttonOf(dialogs(), verb);
  }

  private static Button buttonOf(Node surface, String verb) {
    return surface.descendantMatches(Button.class).stream()
        .filter(candidate -> verb.equals(candidate.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no button reads " + verb));
  }

  private void frame() {
    window.update(0.016f, new Camera(1280, 800));
  }

  private boolean asking() {
    return dialogs().getQuantity() > 0;
  }

  private Label question() {
    return dialogs().descendantMatches(Label.class).stream()
        .filter(label -> !(label instanceof Button))
        .findFirst()
        .orElseThrow(() -> new AssertionError("nothing is asked"));
  }

  private Node dialogs() {
    return context.guiGraph().getModalNode();
  }

  private Spatial drawing(String name) {
    return screen.descendantMatches(Panel.class).stream()
        .filter(
            panel ->
                panel.getBackground() instanceof QuadBackgroundComponent skin
                    && skin.getTexture() != null
                    && name.equals(HeadlessInterface.drawing(skin.getTexture())))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no element is drawn with " + name));
  }
}
