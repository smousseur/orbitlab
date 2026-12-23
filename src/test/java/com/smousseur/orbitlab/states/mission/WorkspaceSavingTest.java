package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.app.settings.SavedDisplay;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceSolution;
import com.smousseur.orbitlab.ui.UiLayers;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Saving the open workspace again, by the menu or by Ctrl+S, and what the window says of it: played
 * on the real menu and the real browser.
 */
class WorkspaceSavingTest extends WorkspaceScreen {

  // -----------------------------------------------------------------------------------------------
  // Saving again
  // -----------------------------------------------------------------------------------------------

  @Test
  void ctrlSWritesTheOpenWorkspaceWithoutAWindow() {
    saveAs("w1");
    create("Alpha");

    ctrlS();

    assertEquals(List.of("Alpha"), missionsOf("w1"));
    assertNull(modal(UiLayers.MODAL));
    assertNull(modal(UiLayers.DIALOG));
  }

  @Test
  void theMenuWritesTheOpenWorkspaceWithoutAWindow() {
    saveAs("w1");
    create("Alpha");

    choose("Save workspace");

    assertEquals(List.of("Alpha"), missionsOf("w1"));
    assertNull(modal(UiLayers.MODAL));
    assertNull(modal(UiLayers.DIALOG));
  }

  /** The clock and what is shown may have changed, and nothing tells the user they did not. */
  @Test
  void theOpenWorkspaceIsWrittenEvenWhenItsMissionsAreTheSame() {
    saveAs("w1");
    context.displaySettings().setDebrisVisible(true);

    ctrlS();

    assertEquals(SavedDisplay.of(context.displaySettings()), workspaces.read("w1").display());
  }

  @Test
  void withoutAnOpenWorkspaceSavingAsksForAName() {
    create("Alpha");

    ctrlS();

    assertNotNull(modal(UiLayers.MODAL));
    assertEquals(List.of(), workspaces.list());
  }

  @Test
  void anOpenedWorkspaceIsTheOneSavedAgain() {
    workspaces.write("w1", workspace());
    open("w1");
    create("Alpha");

    ctrlS();

    assertEquals(List.of("Alpha"), missionsOf("w1"));
  }

  @Test
  void theSaveKeyAloneWritesNothing() {
    saveAs("w1");
    ctrlS();
    create("Alpha");

    keyboard.type(KeyInput.KEY_S);
    keyboard.typeHolding(KeyInput.KEY_LSHIFT, KeyInput.KEY_S);
    frame();

    assertEquals(List.of(), missionsOf("w1"));
  }

  @Test
  void eitherCtrlKeySaves() {
    saveAs("w1");
    create("Alpha");

    keyboard.typeHolding(KeyInput.KEY_RCONTROL, KeyInput.KEY_S);
    frame();

    assertEquals(List.of("Alpha"), missionsOf("w1"));
  }

  @Test
  void ctrlSIsMutedInAFieldAndBehindAModal() {
    saveAs("w1");
    create("Alpha");

    TextField field = new TextField("");
    gui.attachChild(field);
    GuiGlobals.getInstance().requestFocus(field);
    ctrlS();
    assertEquals(List.of(), missionsOf("w1"), "typed in a field");

    GuiGlobals.getInstance().requestFocus(null);
    choose("Save workspace as...");
    ctrlS();
    assertEquals(List.of(), missionsOf("w1"), "behind a modal");
  }

  // -----------------------------------------------------------------------------------------------
  // Saving under a name
  // -----------------------------------------------------------------------------------------------

  @Test
  void theNameSavedUnderBecomesTheOpenWorkspace() {
    saveAs("w1");
    saveAs("w2");
    create("Alpha");

    ctrlS();

    assertEquals(List.of(), missionsOf("w1"));
    assertEquals(List.of("Alpha"), missionsOf("w2"));
  }

  @Test
  void onlyAnotherWorkspaceIsAskedAboutBeforeItIsReplaced() {
    workspaces.write("w1", workspace());
    saveAs("w2");
    create("Alpha");

    saveAs("w2");
    assertNull(modal(UiLayers.DIALOG));
    assertEquals(List.of("Alpha"), missionsOf("w2"));

    saveAs("w1");
    assertNotNull(modal(UiLayers.DIALOG));
    assertEquals(List.of(), missionsOf("w1"));
  }

  @Test
  void aNameInAnotherCaseIsAskedAboutAndKeepsTheOneOnDisk() {
    workspaces.write("w1", workspace());
    create("Alpha");

    saveAs("W1");
    assertNotNull(modal(UiLayers.DIALOG));
    press("Overwrite");

    assertEquals(List.of("w1"), workspaces.list());
    assertEquals(List.of("Alpha"), missionsOf("w1"));
  }

  // -----------------------------------------------------------------------------------------------
  // What could be lost
  // -----------------------------------------------------------------------------------------------

  @Test
  void aWorkspaceRestoredInPartIsNotWrittenBySavingAgain() {
    workspaces.write("mixed", workspace(geo("LEFT_THE_CATALOG", null)));
    open("mixed");

    ctrlS();

    assertNotNull(modal(UiLayers.MODAL));
    assertEquals(List.of("GEO sat"), missionsOf("mixed"));
  }

  /** The mission comes back, but the hours its trajectory took are only in the file. */
  @Test
  void aTrajectoryThatNoLongerFitsItsMissionIsNotErasedBySavingAgain() {
    WorkspaceSolution old = new WorkspaceSolution(Map.of("a stage gone", new double[] {1.0}), null);
    workspaces.write("old", workspace(geo("FALCON_HEAVY", old)));
    open("old");
    assertEquals(1, context.missionContext().getMissions().size());

    ctrlS();

    assertNotNull(modal(UiLayers.MODAL));
    assertNotNull(workspaces.read("old").missions().getFirst().solution());
  }

  @Test
  void aSaveThatFailsKeepsTheWorkspaceToBeSaved() throws Exception {
    saveAs("w1");
    assertNotNull(context.eventBus().pollWorkspaceSaved());
    create("Alpha");
    Files.createDirectories(
        home.resolve("workspaces").resolve("w1.json.tmp").resolve("in-the-way"));

    ctrlS();
    aSecondLater();

    assertEquals("OrbitLab - w1 *", title);
    assertNull(context.eventBus().pollWorkspaceSaved());
    assertEquals("w1", context.eventBus().pollNotice().name());
  }

  // -----------------------------------------------------------------------------------------------
  // What the window says
  // -----------------------------------------------------------------------------------------------

  @Test
  void theTitleFollowsTheWorkspaceAndItsMissions() {
    aSecondLater();
    assertEquals("OrbitLab", title);

    create("Alpha");
    aSecondLater();
    assertEquals("OrbitLab *", title);

    saveAs("w1");
    assertEquals("OrbitLab - w1", title, "at once");

    create("Bravo");
    aSecondLater();
    assertEquals("OrbitLab - w1 *", title);

    ctrlS();
    assertEquals("OrbitLab - w1", title, "at once");
  }

  /** The missions it replaces are still there for a frame, and are not to be saved. */
  @Test
  void theTitleOfAnOpenedWorkspaceHasNoStarFromTheStart() {
    create("Alpha");
    workspaces.write("w1", workspace());

    open("w1");
    press("Don't save");
    assertEquals("OrbitLab - w1", title, "at once");

    removeTheReplacedMissions();
    aSecondLater();
    assertEquals("OrbitLab - w1", title, "once they are gone");
  }

  @Test
  void theTitleIsAskedForOnlyWhenItChanges() {
    saveAs("w1");
    int asked = titlesAsked;

    aSecondLater();
    aSecondLater();

    assertEquals(asked, titlesAsked);
  }

  @Test
  void everySaveThatSucceedsIsTold() {
    saveAs("w1");
    assertEquals("w1", context.eventBus().pollWorkspaceSaved().name());

    ctrlS();
    assertEquals("w1", context.eventBus().pollWorkspaceSaved().name());
    assertNull(context.eventBus().pollWorkspaceSaved());
  }

  /** The card that names them speaks for this save: "saved" beside it would deny it. */
  @Test
  void aSaveThatLeavesAMissionOutIsNotToldAsASuccess() {
    context
        .missionContext()
        .addMission(new MissionEntry(new MissionEntry(spec("Alpha")).mission()));

    saveAs("w1");

    assertTrue(context.eventBus().pollNotice().before().startsWith("1 mission left out"));
    assertNull(context.eventBus().pollWorkspaceSaved());
  }
}
