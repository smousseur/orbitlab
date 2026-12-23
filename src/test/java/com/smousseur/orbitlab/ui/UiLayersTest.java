package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The order of the layers that the free windows live between. */
class UiLayersTest {

  /** Mission management, mission panel, telemetry, mission timeline, time capsule and help. */
  private static final int FREE_WINDOWS = 6;

  /**
   * Highest local depth of a free window's own parts: the capture strip of the mission timeline's
   * track. {@code WindowHeadersTest} holds the other windows to it.
   */
  static final float WINDOW_PART_DEPTH = 9f;

  /** How far in front of the modal it belongs to a {@code PopupList} opens. */
  private static final float MODAL_LIST_DEPTH = 100f;

  @Test
  void aWindowsPartsStayUnderTheNextWindow() {
    assertTrue(WINDOW_PART_DEPTH < UiLayers.WINDOW_STEP);
  }

  @Test
  void theFrontWindowStandsBehindTheOpenMenu() {
    float frontWindow = UiLayers.WINDOW + (FREE_WINDOWS - 1) * UiLayers.WINDOW_STEP;

    assertTrue(frontWindow + WINDOW_PART_DEPTH < UiLayers.MENU_CATCHER);
  }

  /** Otherwise a click on a title would open a menu with the list still there. */
  @Test
  void theListOfTheTrackAndItsCatcherStandInFrontOfTheMenusAndBehindTheModals() {
    assertTrue(UiLayers.TRACK_LIST_CATCHER > UiLayers.MENU_DROPDOWN);
    assertTrue(UiLayers.TRACK_LIST > UiLayers.TRACK_LIST_CATCHER);
    assertTrue(UiLayers.TRACK_LIST < UiLayers.MODAL_BACKDROP);
  }

  /** Under the backdrop it could neither be read nor be clicked to come back. */
  @Test
  void behindAModalTheHelpStandsInFrontOfTheBackdrop() {
    assertTrue(UiLayers.MODAL_BACKDROP > UiLayers.TRACK_LIST + WINDOW_PART_DEPTH);
    assertTrue(UiLayers.HELP_UNDER_MODAL > UiLayers.MODAL_BACKDROP);
    assertTrue(UiLayers.HELP_UNDER_MODAL + WINDOW_PART_DEPTH < UiLayers.MODAL);
  }

  @Test
  void overAModalTheHelpStandsInFrontOfEverythingButTheDialogs() {
    assertTrue(UiLayers.HELP_OVER_MODAL > UiLayers.MODAL);
    assertTrue(UiLayers.HELP_OVER_MODAL > UiLayers.NOTICE);
    assertTrue(UiLayers.HELP_OVER_MODAL + WINDOW_PART_DEPTH < UiLayers.DIALOG_BACKDROP);
  }

  /** The lists of the wizard open {@value #MODAL_LIST_DEPTH} units in front of it. */
  @Test
  void aModalOpenedOverTheWizardStandsInFrontOfItsListsAndBehindTheHelp() {
    assertTrue(UiLayers.MODAL_OVER_MODAL_BACKDROP > UiLayers.MODAL + MODAL_LIST_DEPTH);
    assertTrue(UiLayers.MODAL_OVER_MODAL > UiLayers.MODAL_OVER_MODAL_BACKDROP);
    assertTrue(UiLayers.MODAL_OVER_MODAL + WINDOW_PART_DEPTH < UiLayers.HELP_OVER_MODAL);
  }

  /** The card of a save that failed there is to be read, and its cross clicked. */
  @Test
  void theNoticesStandInFrontOfAModalOpenedOverAnother() {
    assertTrue(UiLayers.NOTICE > UiLayers.MODAL_OVER_MODAL + WINDOW_PART_DEPTH);
    assertTrue(UiLayers.NOTICE + WINDOW_PART_DEPTH < UiLayers.HELP_OVER_MODAL);
  }

  @Test
  void aTooltipStandsInFrontOfADialog() {
    assertTrue(UiLayers.TOOLTIP > UiLayers.DIALOG);
  }
}
