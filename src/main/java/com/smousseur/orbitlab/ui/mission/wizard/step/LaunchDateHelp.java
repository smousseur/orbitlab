package com.smousseur.orbitlab.ui.mission.wizard.step;

import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.ui.EphemerisWindow;
import java.util.Optional;
import org.orekit.time.AbsoluteDate;

/**
 * What stands below the launch date: when the mission leaves, given what it waits for, or why the
 * date cannot be used.
 *
 * <p>The date is a floor and not always the departure. A mission that waits for a launch window
 * leaves at the first one after it, and the user who typed the date has to be told so.
 */
final class LaunchDateHelp {

  private static final String AT_THIS_DATE = "the mission leaves at this date";
  private static final String NEXT_WINDOW = "earliest date - leaves at the next launch window";
  private static final String CHOSEN_WINDOW = "best instant of the chosen launch window";

  private static final String EXPECTED_FORMAT = "expected: yyyy-MM-dd HH:mm:ss";
  private static final String NOT_COVERED = "outside ephemeris coverage: ";

  private LaunchDateHelp() {}

  /**
   * @param chosen whether the date is the one of an opportunity the user picked, and still is
   * @param waitsForWindow whether the mission leaves at a launch window rather than at its date
   * @return the sentence that says when the mission leaves
   */
  static String sentence(boolean chosen, boolean waitsForWindow) {
    if (chosen) {
      return CHOSEN_WINDOW;
    }
    return waitsForWindow ? NEXT_WINDOW : AT_THIS_DATE;
  }

  /**
   * @param text the date as typed
   * @return why the mission cannot use it, or empty when it can
   */
  static Optional<String> refusal(String text) {
    Optional<AbsoluteDate> date = TimeConverter.parseUtcDate(text);
    if (date.isEmpty()) {
      return Optional.of(EXPECTED_FORMAT);
    }
    return EphemerisWindow.covers(date.get())
        ? Optional.empty()
        : Optional.of(NOT_COVERED + EphemerisWindow.rangeLabel().orElse(""));
  }
}
