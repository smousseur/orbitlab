package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The order of the layers that the free windows live between. */
class UiLayersTest {

  /** Mission management, mission panel, telemetry and mission timeline. */
  private static final int FREE_WINDOWS = 4;

  /** Highest local depth of the time capsule's own components. */
  private static final float CAPSULE_DEPTH = 5f;

  @Test
  void theTimeCapsuleStandsInFrontOfEveryFreeWindow() {
    float frontWindowRoom = UiLayers.WINDOW + FREE_WINDOWS * UiLayers.WINDOW_STEP;

    assertTrue(UiLayers.TIME_CAPSULE >= frontWindowRoom);
  }

  @Test
  void theTimeCapsuleStandsBehindTheOpenMenu() {
    assertTrue(UiLayers.TIME_CAPSULE + CAPSULE_DEPTH < UiLayers.MENU_CATCHER);
  }

  @Test
  void aTooltipStandsInFrontOfADialog() {
    assertTrue(UiLayers.TOOLTIP > UiLayers.DIALOG);
  }
}
