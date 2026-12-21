package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.ui.menu.AppMenuItem;
import com.smousseur.orbitlab.ui.menu.AppMenuSpec;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the pure logic of the menu bar. No Lemur, no JME: the model is exercised directly,
 * the way {@link MissionDisplayPanelRulesTest} does for the display panel.
 */
class AppMenuModelTest {

  private static final String ORBITLAB = "orbitlab";
  private static final String WINDOWS = "windows";
  private static final String SHOW = "show";

  private static final String NEW = "newMission";
  private static final String OPEN_WORKSPACE = "openWorkspace";
  private static final String SAVE_WORKSPACE = "saveWorkspace";
  private static final String QUIT = "quit";
  private static final String PANEL = "missionPanel";
  private static final String MANAGE = "manageMissions";
  private static final String TRAJECTORIES = "showTrajectories";
  private static final String DEBRIS = "showDebris";

  /** An id the bar will never carry, for the cases that exercise an unknown entry or menu. */
  private static final String UNKNOWN = "noSuchEntry";

  private static List<AppMenuSpec> menus() {
    return List.of(
        AppMenuSpec.of(
                ORBITLAB,
                "ORBITLAB",
                List.of(
                    AppMenuItem.action(NEW, "New mission...", "wizard/icon-plus"),
                    AppMenuItem.action(OPEN_WORKSPACE, "Open workspace...", "workspace/icon-open"),
                    AppMenuItem.action(SAVE_WORKSPACE, "Save workspace...", "workspace/icon-save"),
                    AppMenuItem.action(QUIT, "Quit", "common/icon-close").withSeparatorBefore()))
            .withIcon("wizard/icon-brand-globe"),
        AppMenuSpec.of(
            WINDOWS,
            "WINDOWS",
            List.of(
                AppMenuItem.toggle(PANEL, "Missions", "missions/icon-action-view"),
                AppMenuItem.toggle(MANAGE, "Mission management", "missions/icon-action-manage"))),
        AppMenuSpec.of(
                SHOW,
                "SHOW",
                List.of(
                    AppMenuItem.toggle(TRAJECTORIES, "Trajectories"),
                    AppMenuItem.toggle(DEBRIS, "Debris")))
            .staysOpenAfterAChoice());
  }

  private static AppMenuModel newModel() {
    return new AppMenuModel(menus());
  }

  // ---------------------------------------------------------------------------
  // Opening and closing
  // ---------------------------------------------------------------------------

  @Test
  void everyMenuStartsClosed() {
    AppMenuModel model = newModel();

    assertFalse(model.isOpen());
    assertEquals(Optional.empty(), model.openMenu());
  }

  @Test
  void clickingATitleOpensItsMenuAndClickingItAgainClosesIt() {
    AppMenuModel model = newModel();

    model.clickTitle(WINDOWS);
    assertEquals(Optional.of(WINDOWS), model.openMenu());

    model.clickTitle(WINDOWS);
    assertFalse(model.isOpen());
  }

  @Test
  void onlyOneMenuIsOpenAtATime() {
    AppMenuModel model = newModel();

    model.clickTitle(ORBITLAB);
    model.clickTitle(WINDOWS);

    assertEquals(Optional.of(WINDOWS), model.openMenu());
    assertFalse(model.isOpen(ORBITLAB));
    assertTrue(model.isOpen(WINDOWS));
  }

  @Test
  void passingOverAnotherTitleSwitchesTheOpenMenu() {
    AppMenuModel model = newModel();
    model.clickTitle(ORBITLAB);

    model.hoverTitle(SHOW);

    assertEquals(Optional.of(SHOW), model.openMenu());
  }

  @Test
  void passingOverATitleOpensNothingWhileEveryMenuIsClosed() {
    AppMenuModel model = newModel();

    model.hoverTitle(SHOW);

    assertFalse(model.isOpen());
  }

  @Test
  void passingOverTheOpenTitleLeavesItOpen() {
    AppMenuModel model = newModel();
    model.clickTitle(WINDOWS);

    model.hoverTitle(WINDOWS);

    assertEquals(Optional.of(WINDOWS), model.openMenu());
  }

  @Test
  void closeShutsWhicheverMenuIsOpenAndIsANoOpOtherwise() {
    AppMenuModel model = newModel();

    model.close();
    assertFalse(model.isOpen());

    model.clickTitle(SHOW);
    model.close();
    model.close();
    assertFalse(model.isOpen());
  }

  @Test
  void anUnknownTitleIsRejected() {
    AppMenuModel model = newModel();

    assertThrows(IllegalArgumentException.class, () -> model.clickTitle(UNKNOWN));
    assertThrows(IllegalArgumentException.class, () -> model.hoverTitle(UNKNOWN));
  }

  // ---------------------------------------------------------------------------
  // Choosing an entry
  // ---------------------------------------------------------------------------

  @Test
  void aChoiceInOrbitlabClosesTheMenuAndReturnsItsId() {
    AppMenuModel model = newModel();
    model.clickTitle(ORBITLAB);

    assertEquals(Optional.of(QUIT), model.select(QUIT));
    assertFalse(model.isOpen());
  }

  @Test
  void aChoiceInWindowsClosesTheMenuAndReturnsItsId() {
    AppMenuModel model = newModel();
    model.clickTitle(WINDOWS);

    assertEquals(Optional.of(MANAGE), model.select(MANAGE));
    assertFalse(model.isOpen());
  }

  @Test
  void aChoiceInShowLeavesTheMenuOpenForTheNextBox() {
    AppMenuModel model = newModel();
    model.clickTitle(SHOW);

    assertEquals(Optional.of(TRAJECTORIES), model.select(TRAJECTORIES));
    assertEquals(Optional.of(SHOW), model.openMenu());
    assertEquals(Optional.of(DEBRIS), model.select(DEBRIS));
    assertEquals(Optional.of(SHOW), model.openMenu());
  }

  @Test
  void selectingADisabledEntryReturnsNothingAndLeavesTheMenuOpen() {
    AppMenuModel model = newModel();
    model.setEnabled(NEW, false);
    model.clickTitle(ORBITLAB);

    assertEquals(Optional.empty(), model.select(NEW));
    assertEquals(Optional.of(ORBITLAB), model.openMenu());
  }

  @Test
  void selectingAnUnknownEntryReturnsNothingAndLeavesTheMenuOpen() {
    AppMenuModel model = newModel();
    model.clickTitle(ORBITLAB);

    assertEquals(Optional.empty(), model.select(UNKNOWN));
    assertEquals(Optional.of(ORBITLAB), model.openMenu());
  }

  // ---------------------------------------------------------------------------
  // Availability and check marks
  // ---------------------------------------------------------------------------

  @Test
  void everyEntryIsEnabledUntilDisabled() {
    AppMenuModel model = newModel();

    assertTrue(model.isEnabled(PANEL));
    assertTrue(model.isEnabled(TRAJECTORIES));
    assertTrue(model.isEnabled(NEW));
    assertFalse(model.isEnabled(UNKNOWN));

    model.setEnabled(NEW, false);
    assertFalse(model.isEnabled(NEW));
    model.setEnabled(NEW, true);
    assertTrue(model.isEnabled(NEW));
  }

  @Test
  void aCheckFollowsTheStatePushedIn() {
    AppMenuModel model = newModel();

    assertFalse(model.isChecked(DEBRIS));
    model.setChecked(DEBRIS, true);
    assertTrue(model.isChecked(DEBRIS));
    model.setChecked(DEBRIS, false);
    assertFalse(model.isChecked(DEBRIS));
  }

  @Test
  void everyToggleCarriesItsOwnCheck() {
    AppMenuModel model = newModel();

    model.setChecked(PANEL, true);
    model.setChecked(TRAJECTORIES, true);
    model.setChecked(PANEL, false);

    assertFalse(model.isChecked(PANEL));
    assertTrue(model.isChecked(TRAJECTORIES));
  }

  @Test
  void onlyToggleEntriesCarryACheck() {
    AppMenuModel model = newModel();

    assertThrows(IllegalArgumentException.class, () -> model.setChecked(NEW, true));
    assertThrows(IllegalArgumentException.class, () -> model.setChecked(QUIT, true));
    assertThrows(IllegalArgumentException.class, () -> model.setChecked(UNKNOWN, true));
    assertFalse(model.isChecked(NEW));
  }

  // ---------------------------------------------------------------------------
  // Structure
  // ---------------------------------------------------------------------------

  @Test
  void menusAndEntriesKeepTheirDeclarationOrder() {
    AppMenuModel model = newModel();

    assertEquals(
        List.of(ORBITLAB, WINDOWS, SHOW), model.menus().stream().map(AppMenuSpec::id).toList());
    assertEquals(
        List.of(NEW, OPEN_WORKSPACE, SAVE_WORKSPACE, QUIT, PANEL, MANAGE, TRAJECTORIES, DEBRIS),
        model.items().stream().map(AppMenuItem::id).toList());
  }

  @Test
  void duplicateEntryIdsAreRejectedEvenAcrossMenus() {
    List<AppMenuSpec> duplicated =
        List.of(
            AppMenuSpec.of(
                WINDOWS,
                "WINDOWS",
                List.of(AppMenuItem.toggle(MANAGE, "Mission management", "missions/icon-x"))),
            AppMenuSpec.of(SHOW, "SHOW", List.of(AppMenuItem.toggle(MANAGE, "Debris"))));

    assertThrows(IllegalArgumentException.class, () -> new AppMenuModel(duplicated));
  }

  @Test
  void duplicateMenuIdsAreRejected() {
    List<AppMenuSpec> duplicated =
        List.of(
            AppMenuSpec.of(SHOW, "SHOW", List.of(AppMenuItem.toggle(DEBRIS, "Debris"))),
            AppMenuSpec.of(
                SHOW, "SHOW", List.of(AppMenuItem.toggle(TRAJECTORIES, "Trajectories"))));

    assertThrows(IllegalArgumentException.class, () -> new AppMenuModel(duplicated));
  }
}
