package com.smousseur.orbitlab.ui.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Test;

/** How the mission windows write a duration and cut a text. */
class MissionResultTextTest {

  /** A fixed-pitch font, as the one of the mission names cut to a width is. */
  private static final ToDoubleFunction<String> SIX_PIXELS_A_CHAR = text -> 6.0 * text.length();

  @Test
  void durationsBelowAnHourAreMinutesAndSeconds() {
    assertEquals("2:31", MissionResultText.formatDuration(151.0));
    assertEquals("0:07", MissionResultText.formatDuration(7.0));
    assertEquals("0:00", MissionResultText.formatDuration(0.0));
  }

  @Test
  void durationsPastAnHourGainAnHourField() {
    assertEquals("1:02:04", MissionResultText.formatDuration(3724.0));
  }

  @Test
  void nonFiniteDurationIsADash() {
    assertEquals("-", MissionResultText.formatDuration(Double.NaN));
    assertEquals("-", MissionResultText.formatDuration(-1.0));
  }

  @Test
  void truncationMarksWhatItCutAndNeverGrowsTheText() {
    assertEquals("short", MissionResultText.truncate("short", 10));
    assertEquals("0123456...", MissionResultText.truncate("0123456789abc", 10));
    assertEquals(10, MissionResultText.truncate("0123456789abc", 10).length());
  }

  @Test
  void aTextThatFitsItsRoomIsLeftAlone() {
    assertEquals(
        "Geostationary relay",
        MissionResultText.fit("Geostationary relay", 114f, SIX_PIXELS_A_CHAR));
  }

  @Test
  void aTextOnePixelTooLongIsCutWithItsMarkInside() {
    assertEquals(
        "Geostationary r...",
        MissionResultText.fit("Geostationary relay", 113f, SIX_PIXELS_A_CHAR));
  }

  @Test
  void aRoomTooSmallForAnythingLeavesTheMarkAlone() {
    assertEquals("...", MissionResultText.fit("Geostationary relay", 4f, SIX_PIXELS_A_CHAR));
  }
}
