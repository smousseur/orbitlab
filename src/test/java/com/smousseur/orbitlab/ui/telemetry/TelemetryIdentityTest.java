package com.smousseur.orbitlab.ui.telemetry;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Test;

/** The mission name on the identity line, which shares its line with the closing cross. */
class TelemetryIdentityTest {

  /** A fixed-pitch font, as the one of the widget is. */
  private static final ToDoubleFunction<String> SIX_PIXELS_A_CHAR = text -> 6.0 * text.length();

  @Test
  void aNameThatFitsIsLeftAlone() {
    assertEquals(
        "Geostationary relay",
        TelemetryWidget.fitName("Geostationary relay", 114f, SIX_PIXELS_A_CHAR));
  }

  @Test
  void aNameOnePixelTooLongIsCutWithItsMarkInside() {
    assertEquals(
        "Geostationary r...",
        TelemetryWidget.fitName("Geostationary relay", 113f, SIX_PIXELS_A_CHAR));
  }

  @Test
  void aRoomTooSmallForAnythingLeavesTheMarkAlone() {
    assertEquals("...", TelemetryWidget.fitName("Geostationary relay", 4f, SIX_PIXELS_A_CHAR));
  }
}
