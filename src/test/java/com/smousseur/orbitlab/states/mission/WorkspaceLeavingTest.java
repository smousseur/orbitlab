package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.core.GuiControl;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.engine.SimulatedWindow;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgress;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import com.smousseur.orbitlab.ui.UiLayers;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Leaving the missions of the session, by quitting or by opening another workspace: what is asked,
 * and what each answer does.
 */
class WorkspaceLeavingTest extends WorkspaceScreen {

  // -----------------------------------------------------------------------------------------------
  // Quitting
  // -----------------------------------------------------------------------------------------------

  @Test
  void quittingNamesTheOpenWorkspaceAndWhatIsNotSaved() {
    saveAs("w1");
    create("Alpha");
    create("Bravo");

    choose("Quit");

    assertEquals(
        List.of(
            "Save \"w1\" before quitting?",
            "Not saved: Alpha, Bravo",
            "Cancel",
            "Don't save",
            "Save"),
        question());
    assertEquals(0, stops);
  }

  @Test
  void withoutAnOpenWorkspaceQuittingSpeaksOfTheMissions() {
    create("Alpha");

    quit();

    assertEquals("Save your missions before quitting?", question().getFirst());
  }

  /** Closed from the task bar, a minimized window would wait for an answer nobody sees. */
  @Test
  void theQuestionBringsTheWindowBackInFront() {
    try (SimulatedWindow window = new SimulatedWindow()) {
      shownIn = window;
      create("Alpha");
      window.minimize();
      window.putAnotherWindowInFront();

      quit();

      assertFalse(window.isMinimized());
      assertTrue(window.isInFront());
    }
  }

  @Test
  void aMissionTheSaveWouldRemoveIsNamedAsSuch() {
    create("Alpha");
    create("Bravo");
    saveAs("w1");
    context.missionContext().removeMission(entry("Alpha").id());

    quit();

    assertEquals("Not saved: Alpha (removed)", question().get(1));
  }

  @Test
  void withNothingToSaveTheApplicationClosesAtOnce() {
    quit();
    assertEquals(1, stops, "nothing at all");

    create("Alpha");
    saveAs("w1");
    quit();
    assertEquals(2, stops, "all saved");
    assertNull(modal(UiLayers.DIALOG));
  }

  @Test
  void dontSaveClosesAndWritesNothing() {
    saveAs("w1");
    create("Alpha");
    quit();

    answer("Don't save");

    assertEquals(1, stops);
    assertEquals(List.of(), missionsOf("w1"));
  }

  @Test
  void saveWritesTheOpenWorkspaceThenCloses() {
    saveAs("w1");
    create("Alpha");
    quit();

    answer("Save");

    assertEquals(1, stops);
    assertEquals(List.of("Alpha"), missionsOf("w1"));
  }

  @Test
  void cancelAndEscKeepTheApplicationOpen() {
    create("Alpha");

    quit();
    answer("Cancel");
    assertNull(modal(UiLayers.DIALOG), "Cancel");

    quit();
    escape();
    assertNull(modal(UiLayers.DIALOG), "Esc");

    assertEquals(0, stops);
    assertEquals(1, context.missionContext().getMissions().size());
  }

  // -----------------------------------------------------------------------------------------------
  // Saving on the way out, without a name yet
  // -----------------------------------------------------------------------------------------------

  @Test
  void withoutAnOpenWorkspaceSaveAsksForANameThenCloses() {
    create("Alpha");
    quit();

    answer("Save");
    assertNotNull(modal(UiLayers.MODAL));
    assertEquals(0, stops);

    name("fresh");
    assertEquals(1, stops);
    assertEquals(List.of("Alpha"), missionsOf("fresh"));
  }

  /** Otherwise the next save, minutes later, would close the application. */
  @Test
  void cancellingTheListGivesUpClosing() {
    create("Alpha");
    quit();
    answer("Save");
    press("Cancel");
    assertNull(modal(UiLayers.MODAL));

    saveAs("w1");

    assertEquals(0, stops);
    assertEquals(List.of("w1"), workspaces.list());
  }

  @Test
  void escOnTheListGivesUpClosingToo() {
    create("Alpha");
    quit();
    answer("Save");
    escape();
    assertNull(modal(UiLayers.MODAL));

    saveAs("w1");

    assertEquals(0, stops);
  }

  /** The last answer about quitting is Cancel: a name given afterwards only saves. */
  @Test
  void quittingAgainOverTheListForgetsTheFirstTime() {
    create("Alpha");
    quit();
    answer("Save");

    quit();
    answer("Cancel");
    assertNull(modal(UiLayers.MODAL));

    saveAs("w1");
    assertEquals(0, stops);
  }

  /** What failed is said on a card, and the list is still there to try another name. */
  @Test
  void aNameThatCannotBeWrittenLeavesTheListOpenToTryAnother() throws Exception {
    Files.createDirectories(
        home.resolve("workspaces").resolve("w1.json.tmp").resolve("in-the-way"));
    create("Alpha");
    quit();
    answer("Save");

    name("w1");
    assertEquals(0, stops);
    assertNotNull(modal(UiLayers.MODAL));

    name("w2");
    assertEquals(1, stops);
  }

  @Test
  void aNameAlreadyTakenIsStillAskedAboutBeforeClosing() {
    workspaces.write("w1", workspace());
    create("Alpha");
    quit();
    answer("Save");

    name("w1");
    assertEquals(0, stops);

    answer("Overwrite");
    assertEquals(1, stops);
    assertEquals(List.of("Alpha"), missionsOf("w1"));
  }

  /** The two would otherwise be drawn into each other, and Esc would close the wrong one. */
  @Test
  void theListComesInFrontOfTheWizardThatWasOpen() {
    boolean[] wizardAsked = {false};
    context
        .hudSurfaces()
        .register(
            new HudSurface(
                HudSurface.MISSION_WIZARD,
                UiLayers.MODAL,
                () -> true,
                () -> wizardAsked[0] = true));
    create("Alpha");
    quit();
    answer("Save");

    assertNotNull(modal(UiLayers.MODAL_OVER_MODAL));
    assertNotNull(modal(UiLayers.MODAL_OVER_MODAL_BACKDROP));
    escape();
    assertNull(modal(UiLayers.MODAL_OVER_MODAL));
    assertFalse(wizardAsked[0]);
  }

  // -----------------------------------------------------------------------------------------------
  // A save that does not hold everything
  // -----------------------------------------------------------------------------------------------

  @Test
  void aSaveThatFailsKeepsTheApplicationOpenAndSaysWhy() throws Exception {
    saveAs("w1");
    create("Alpha");
    Files.createDirectories(
        home.resolve("workspaces").resolve("w1.json.tmp").resolve("in-the-way"));
    quit();

    answer("Save");

    assertEquals(0, stops);
    assertEquals("w1", context.eventBus().pollNotice().name());
  }

  @Test
  void aSaveThatLeavesAMissionOutKeepsTheApplicationOpen() {
    create("Alpha");
    context
        .missionContext()
        .addMission(new MissionEntry(new MissionEntry(spec("Bravo")).mission()));
    quit();
    answer("Save");

    name("w1");

    assertEquals(0, stops);
    assertTrue(context.eventBus().pollNotice().before().startsWith("1 mission left out"));
  }

  // -----------------------------------------------------------------------------------------------
  // Computations under way
  // -----------------------------------------------------------------------------------------------

  /** The draft is in the file, but not what its computation has found so far. */
  @Test
  void aComputationUnderWayCountsEvenForAMissionAlreadySaved() {
    create("Alpha");
    create("Bravo");
    saveAs("w1");
    entry("Alpha").setProgress(new MissionProgress());

    quit();
    assertEquals("1 computation will stop", question().get(1));
    answer("Cancel");

    entry("Bravo").setProgress(new MissionProgress());
    quit();
    assertEquals("2 computations will stop", question().get(1));
  }

  @Test
  void whatIsNotSavedAndWhatWillStopAreToldTogether() {
    saveAs("w1");
    create("Alpha");
    entry("Alpha").setProgress(new MissionProgress());

    quit();

    assertEquals("Not saved: Alpha - 1 computation will stop", question().get(1));
  }

  /** Its file already holds what it is flying again. */
  @Test
  void aMissionFlownAgainFromItsWorkspaceDoesNotCount() {
    create("Alpha");
    entry("Alpha")
        .setPendingSolutions(new MissionSolutions(Map.of("ascent", new double[] {0.1}), null));
    saveAs("w1");
    entry("Alpha").setProgress(new MissionProgress());

    quit();

    assertEquals(1, stops);
  }

  /** Nobody touched it, and saving it would erase from the file what could not be flown again. */
  @Test
  void aMissionThatCouldNotBeFlownAgainIsNotToBeSaved() {
    create("Alpha");
    entry("Alpha")
        .setPendingSolutions(new MissionSolutions(Map.of("ascent", new double[] {0.1}), null));
    saveAs("w1");
    entry("Alpha").computationFailed(new IllegalStateException("the upper stage runs dry"));
    aSecondLater();
    assertEquals("OrbitLab - w1", title);

    ctrlS();
    assertNotNull(workspaces.read("w1").missions().getFirst().solution());

    quit();
    assertEquals(1, stops);
  }

  // -----------------------------------------------------------------------------------------------
  // Opening another workspace
  // -----------------------------------------------------------------------------------------------

  @Test
  void openingAnotherWorkspaceAsksTheSameQuestion() {
    workspaces.write("other", workspace());
    saveAs("w1");
    create("Alpha");

    open("other");

    assertEquals(
        List.of(
            "Save \"w1\" before opening \"other\"?",
            "Not saved: Alpha",
            "Cancel",
            "Don't save",
            "Save"),
        question());
  }

  @Test
  void saveWritesTheWorkspaceLeftThenOpensTheOther() {
    workspaces.write("other", workspace(geo("FALCON_HEAVY", null)));
    saveAs("w1");
    create("Alpha");
    open("other");

    answer("Save");
    removeTheReplacedMissions();
    aSecondLater();

    assertEquals(List.of("Alpha"), missionsOf("w1"));
    assertEquals("OrbitLab - other", title);
    assertEquals(List.of("GEO sat"), missions());
    assertNull(modal(UiLayers.MODAL));
  }

  @Test
  void dontSaveOpensTheOtherAndWritesNothing() {
    workspaces.write("other", workspace());
    saveAs("w1");
    create("Alpha");
    open("other");

    answer("Don't save");
    removeTheReplacedMissions();
    aSecondLater();

    assertEquals(List.of(), missionsOf("w1"));
    assertEquals("OrbitLab - other", title);
  }

  @Test
  void cancellingAnOpeningGoesBackToTheList() {
    workspaces.write("other", workspace());
    create("Alpha");
    open("other");

    answer("Cancel");

    assertNull(modal(UiLayers.DIALOG));
    assertNotNull(modal(UiLayers.MODAL));
    assertEquals(List.of("Alpha"), missions());
  }

  @Test
  void withNothingToSaveTheOtherOpensAtOnce() {
    workspaces.write("other", workspace());
    create("Alpha");
    saveAs("w1");

    open("other");

    assertNull(modal(UiLayers.DIALOG));
    assertEquals("OrbitLab - other", title);
  }

  @Test
  void withoutAnOpenWorkspaceSaveAsksForANameThenOpensTheOther() {
    workspaces.write("other", workspace());
    create("Alpha");
    open("other");
    assertEquals("Save your missions before opening \"other\"?", question().getFirst());

    answer("Save");
    name("fresh");
    removeTheReplacedMissions();
    aSecondLater();

    assertEquals(List.of("Alpha"), missionsOf("fresh"));
    assertEquals("OrbitLab - other", title);
    assertEquals(0, stops);
  }

  @Test
  void aSaveThatFailsOpensNothing() throws Exception {
    workspaces.write("other", workspace());
    saveAs("w1");
    create("Alpha");
    Files.createDirectories(
        home.resolve("workspaces").resolve("w1.json.tmp").resolve("in-the-way"));
    open("other");

    answer("Save");
    removeTheReplacedMissions();

    assertEquals(List.of("Alpha"), missions());
  }

  // -----------------------------------------------------------------------------------------------
  // One question at a time
  // -----------------------------------------------------------------------------------------------

  @Test
  void quittingCancelsTheQuestionAlreadyAsked() {
    workspaces.write("w1", workspace());
    create("Alpha");
    saveAs("w1");
    assertTrue(question().contains("Overwrite"));

    quit();

    assertEquals("Save your missions before quitting?", question().getFirst());
    answer("Cancel");
    assertNull(modal(UiLayers.DIALOG));
  }

  @Test
  void quittingCancelsTheQuestionOfAnotherWindow() {
    boolean[] open = {true};
    context
        .hudSurfaces()
        .register(
            new HudSurface(
                HudSurface.DISCARD_DIALOG, UiLayers.DIALOG, () -> open[0], () -> open[0] = false));
    create("Alpha");

    quit();

    assertFalse(open[0]);
    assertEquals("Save your missions before quitting?", question().getFirst());
  }

  /** The cross can be clicked again while the question is up. */
  @Test
  void quittingTwiceAsksOnce() {
    create("Alpha");

    quit();
    quit();
    answer("Cancel");

    assertNull(modal(UiLayers.DIALOG));
  }

  // -----------------------------------------------------------------------------------------------
  // What is drawn
  // -----------------------------------------------------------------------------------------------

  @Test
  void theThreeAnswersAndTheLongestNamesHoldInTheWindow() {
    String longest = "a workspace whose name goes on and on well past the edge of any window";
    workspaces.write(longest, workspace());
    saveAs(longest + " again");
    for (int i = 0; i < 12; i++) {
      create("Mission number " + i);
      entry("Mission number " + i).setProgress(new MissionProgress());
    }

    open(longest);

    Node dialog = (Node) modal(UiLayers.DIALOG);
    float width = dialog.getControl(GuiControl.class).getSize().x;
    for (Label label : dialog.descendantMatches(Label.class)) {
      float left = xIn(dialog, label);
      assertTrue(left >= 0f, label.getText());
      assertTrue(left + label.getSize().x <= width, label.getText());
      assertTrue(
          label.getFont().getLineWidth(label.getText()) <= label.getSize().x, label.getText());
    }
    assertEquals(3, dialog.descendantMatches(Button.class).size());
    assertTrue(question().getFirst().endsWith("\"?"), question().getFirst());
    assertTrue(question().get(1).endsWith("... - 12 computations will stop"), question().get(1));
  }

  private static float xIn(Node dialog, Spatial child) {
    return child.getWorldTranslation().x - dialog.getWorldTranslation().x;
  }

  // -----------------------------------------------------------------------------------------------
  // Gestures
  // -----------------------------------------------------------------------------------------------

  /** What the cross of the window asks for, as well as the menu. */
  private void quit() {
    context.eventBus().publishUiNavigation(new EventBus.UiNavigationEvent.QuitApplication());
    frame();
  }

  private void escape() {
    context.hudSurfaces().dismissTopmost();
    frame();
  }

  private void name(String name) {
    context.guiGraph().getModalNode().descendantMatches(TextField.class).getFirst().setText(name);
    frame();
    press("Save");
  }

  /** Clicks a button of the question, and not one of the list it may stand in front of. */
  private void answer(String text) {
    clickText((Node) modal(UiLayers.DIALOG), text);
    frame();
  }

  private MissionEntry entry(String name) {
    return context.missionContext().getMissions().stream()
        .filter(entry -> name.equals(entry.mission().getName()))
        .findFirst()
        .orElseThrow();
  }

  private List<String> missions() {
    return context.missionContext().getMissions().stream()
        .map(entry -> entry.mission().getName())
        .toList();
  }

  /** What the question on screen says, from its first line to its last button. */
  private List<String> question() {
    return ((Node) modal(UiLayers.DIALOG))
        .descendantMatches(Label.class).stream()
            .map(Label::getText)
            .filter(text -> !text.isBlank())
            .toList();
  }
}
