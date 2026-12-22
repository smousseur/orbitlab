package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The order of the layers that the free windows live between. */
class UiLayersTest {

  /** Mission management, mission panel, telemetry, mission timeline and time capsule. */
  private static final int FREE_WINDOWS = 5;

  /**
   * Highest local depth of a free window's own parts: the capture strip of the mission timeline's
   * track.
   */
  private static final float WINDOW_PART_DEPTH = 9f;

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

  /** ESC sends surfaces away in the same order: a confirmation, then the help, then a modal. */
  @Test
  void theHelpStandsInFrontOfEverythingButTheDialogs() {
    assertTrue(UiLayers.HELP > UiLayers.MODAL);
    assertTrue(UiLayers.HELP > UiLayers.NOTICE);
    assertTrue(UiLayers.HELP < UiLayers.DIALOG_BACKDROP);
  }

  @Test
  void aTooltipStandsInFrontOfADialog() {
    assertTrue(UiLayers.TOOLTIP > UiLayers.DIALOG);
  }
}
