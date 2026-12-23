package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The workspace browser's rules, exercised without Lemur or JME the way {@link AppMenuModelTest}
 * does for the menu. Everything the window draws about selection, validity and overwriting is
 * decided here, which is why none of it needs a render loop to be checked.
 */
class WorkspaceBrowserModelTest {

  private static final WorkspaceBrowserModel.Entry ALPHA =
      new WorkspaceBrowserModel.Entry("alpha", "2026-08-21T14:32:10Z", 3);
  private static final WorkspaceBrowserModel.Entry BRAVO =
      new WorkspaceBrowserModel.Entry("bravo", "2026-08-20T09:00:00Z", 1);

  private static WorkspaceBrowserModel model(WorkspaceBrowserMode mode) {
    return new WorkspaceBrowserModel(mode, List.of(ALPHA, BRAVO));
  }

  // --- selection -----------------------------------------------------------

  @Test
  void selectingARowHighlightsIt() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.OPEN);

    model.select("bravo");

    assertEquals("bravo", model.selectedName().orElseThrow());
  }

  @Test
  void selectingTheSameRowTwiceClearsTheSelection() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.OPEN);

    model.select("alpha");
    model.select("alpha");

    assertTrue(model.selectedName().isEmpty());
  }

  /** A row that is not listed cannot be selected: the window would have nothing to highlight. */
  @Test
  void selectingAnUnlistedRowChangesNothing() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.OPEN);
    model.select("alpha");

    model.select("charlie");

    assertEquals("alpha", model.selectedName().orElseThrow());
  }

  // --- open mode -----------------------------------------------------------

  @Test
  void openModeNeedsASelection() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.OPEN);

    assertFalse(model.isConfirmEnabled(), "nothing selected, nothing to open");
    model.select("alpha");
    assertTrue(model.isConfirmEnabled());
    assertEquals("alpha", model.targetName().orElseThrow());
  }

  /** Opening never overwrites anything, whatever is selected. */
  @Test
  void openModeNeverOverwrites() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.OPEN);
    model.select("alpha");

    assertFalse(model.wouldOverwrite());
  }

  /** In open mode a click is a selection and nothing else — there is no field to fill. */
  @Test
  void openModeLeavesTheNameAlone() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.OPEN);

    model.select("alpha");

    assertEquals("", model.typedName());
  }

  // --- save mode -----------------------------------------------------------

  @Test
  void saveModeNeedsAName() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.SAVE);

    assertFalse(model.isConfirmEnabled(), "an empty name saves nothing");
    model.setTypedName("charlie");
    assertTrue(model.isConfirmEnabled());
    assertEquals("charlie", model.targetName().orElseThrow());
  }

  /**
   * The predicate is the store's own. A button offering what the store then refuses is worse than a
   * greyed-out one.
   */
  @Test
  void saveModeRefusesANameTheStoreWouldRefuse() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.SAVE);

    for (String name : List.of("../escape", "with/slash", "dots.in.name", "  ", "")) {
      model.setTypedName(name);
      assertFalse(model.isConfirmEnabled(), "name: " + name);
      assertTrue(model.targetName().isEmpty(), "name: " + name);
    }

    model.setTypedName("LEO 400 - run_2");
    assertTrue(model.isConfirmEnabled(), "letters, digits, spaces, dash and underscore are fine");
  }

  @Test
  void saveModeReportsAnOverwrite() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.SAVE);

    model.setTypedName("charlie");
    assertFalse(model.wouldOverwrite(), "a fresh name overwrites nothing");

    model.setTypedName("alpha");
    assertTrue(model.wouldOverwrite());
  }

  /** Windows and macOS keep one file for both names: the second would replace the first. */
  @Test
  void aNameThatOnlyDiffersByItsCaseIsTheOneListed() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.SAVE);

    model.setTypedName("ALPHA");

    assertTrue(model.wouldOverwrite());
    assertEquals("alpha", model.targetName().orElseThrow());
  }

  /** Linux keeps both: the name as it is typed comes first. */
  @Test
  void amongTwoNamesThatOnlyDifferByTheirCaseTheOneTypedIsTaken() {
    WorkspaceBrowserModel model =
        new WorkspaceBrowserModel(
            WorkspaceBrowserMode.SAVE,
            List.of(
                new WorkspaceBrowserModel.Entry("Alpha", null, 0),
                new WorkspaceBrowserModel.Entry("alpha", null, 0)));

    model.setTypedName("alpha");

    assertEquals("alpha", model.targetName().orElseThrow());
  }

  /** Clicking a row is how overwriting is made one gesture rather than a re-typing exercise. */
  @Test
  void saveModeFillsTheNameFromTheClickedRow() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.SAVE);

    model.select("bravo");

    assertEquals("bravo", model.typedName());
    assertEquals("bravo", model.targetName().orElseThrow());
    assertTrue(model.wouldOverwrite());
  }

  /** The highlighted row must never contradict the field above it. */
  @Test
  void typingAwayFromTheSelectedRowDropsTheSelection() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.SAVE);
    model.select("alpha");

    model.setTypedName("alpha 2");

    assertTrue(model.selectedName().isEmpty());
    assertEquals("alpha 2", model.typedName());
    assertFalse(model.wouldOverwrite());
  }

  @Test
  void aNullNameReadsAsEmptyRatherThanAsAbsent() {
    WorkspaceBrowserModel model = model(WorkspaceBrowserMode.SAVE);

    model.setTypedName(null);

    assertEquals("", model.typedName());
    assertFalse(model.isConfirmEnabled());
  }

  // --- listing -------------------------------------------------------------

  @Test
  void anEmptyFolderHasNothingToConfirm() {
    WorkspaceBrowserModel open = new WorkspaceBrowserModel(WorkspaceBrowserMode.OPEN, List.of());

    assertTrue(open.isEmpty());
    assertFalse(open.isConfirmEnabled());

    WorkspaceBrowserModel save = new WorkspaceBrowserModel(WorkspaceBrowserMode.SAVE, List.of());
    save.setTypedName("first");

    assertTrue(save.isEmpty());
    assertTrue(save.isConfirmEnabled(), "the first save has no list to pick from");
    assertFalse(save.wouldOverwrite());
  }

  /** The list then says why it is empty, instead of claiming there is nothing saved. */
  @Test
  void anUnreadableFolderKeepsItsReason() {
    WorkspaceBrowserModel open =
        WorkspaceBrowserModel.unreadable(
            WorkspaceBrowserMode.OPEN, "Cannot list workspaces in C:/x: access denied");

    assertTrue(open.isEmpty());
    assertEquals("Cannot list workspaces in C:/x: access denied", open.folderError().orElseThrow());
    assertTrue(model(WorkspaceBrowserMode.OPEN).folderError().isEmpty());
  }
}
