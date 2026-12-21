package com.smousseur.orbitlab.ui.mission.wizard.step;

import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.simulation.mission.window.LaunchWindow;
import com.smousseur.orbitlab.ui.EphemerisWindow;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningState;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import org.orekit.time.AbsoluteDate;

/**
 * What stands below the launch date and in the list beside it: when the mission leaves, given what
 * it waits for, or why the date cannot be used.
 *
 * <p>The date is a floor and not always the departure. A mission that waits for a launch window
 * leaves at the first one after it, and the user who typed the date is told when that is.
 *
 * <p><b>ASCII only</b>, like every line of the wizard: the bundled {@code ibmPlexMono} stops at
 * glyph 127, and a missing glyph draws nothing and reports nothing.
 */
final class LaunchDateHelp {

  private static final String AT_THIS_DATE = "the mission leaves at this date";
  private static final String SEARCHING = "searching the launch windows...";
  private static final String FAILED = "launch window search failed";

  private static final String EXPECTED_FORMAT = "expected: yyyy-MM-dd HH:mm:ss";
  private static final String NOT_COVERED = "outside ephemeris coverage: ";

  /** Day, abbreviated month and UTC time: the full date stays in the field above. */
  private static final DateTimeFormatter WHEN =
      DateTimeFormatter.ofPattern("dd MMM HH:mm 'UTC'", Locale.ENGLISH);

  private LaunchDateHelp() {}

  /**
   * @param state what the launch window search says, {@link PlanningState.Idle} when the mission
   *     waits for no window
   * @param estimate whether the window found is only screened, and confirmed by flying it at
   *     creation, which may move it: the lunar cards
   * @return the sentence that says when the mission leaves, or why that cannot be said
   */
  static String sentence(PlanningState state, boolean estimate) {
    return switch (state) {
      case PlanningState.Idle ignored -> AT_THIS_DATE;
      case PlanningState.Searching ignored -> SEARCHING;
      case PlanningState.Unavailable unavailable -> unavailable.reason();
      case PlanningState.Failed ignored -> FAILED;
      case PlanningState.Windows windows -> departure(windows.windows().getFirst(), estimate);
    };
  }

  private static String departure(LaunchWindow window, boolean estimate) {
    return estimate
        ? "Next window " + when(window.date()) + " - confirmed at creation"
        : "Leaves " + when(window.date()) + " - " + openFor(window.duration());
  }

  /**
   * @param window an opportunity of the list
   * @param departure whether it is the one the mission leaves at
   * @return its line in the list
   */
  static String listEntry(LaunchWindow window, boolean departure) {
    return (departure ? "(o) " : "( ) ") + when(window.date());
  }

  private static String when(AbsoluteDate date) {
    return WHEN.format(TimeConverter.toUtcLocalDateTime(date));
  }

  /**
   * Rounded to the minute, which is enough for a slot of a few minutes. A slot that rounds to none
   * is still open, so it is not called closed.
   */
  private static String openFor(Duration duration) {
    long minutes = Math.round(duration.toMillis() / 60_000.0);
    return minutes < 1 ? "window open < 1 min" : "window open " + minutes + " min";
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
