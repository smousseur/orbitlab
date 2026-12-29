package com.smousseur.orbitlab.ui.mission;

import com.smousseur.orbitlab.ui.component.TextFit;
import java.util.Locale;
import java.util.function.ToDoubleFunction;
import org.hipparchus.util.FastMath;

/**
 * How the mission windows write a duration, and how they cut a text too long for its place.
 *
 * <p><b>ASCII only.</b> The bundled bitmap fonts carry glyphs 32-127: {@code ...} not the ellipsis
 * character.
 */
public final class MissionResultText {

  /** What a value that does not apply looks like. */
  public static final String NOT_APPLICABLE = "-";

  private static final long SECONDS_PER_MINUTE = 60L;
  private static final long SECONDS_PER_HOUR = 3600L;

  private MissionResultText() {}

  /**
   * A duration as {@code M:SS}, gaining an hour field past 3600 s.
   *
   * @param seconds the duration in seconds
   * @return the formatted duration, or {@code "-"} when the value is not a usable duration
   */
  public static String formatDuration(double seconds) {
    if (!Double.isFinite(seconds) || seconds < 0.0) {
      return NOT_APPLICABLE;
    }
    long total = FastMath.round(seconds);
    long hours = total / SECONDS_PER_HOUR;
    long minutes = (total % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE;
    long secs = total % SECONDS_PER_MINUTE;
    return hours > 0
        ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, secs)
        : String.format(Locale.ROOT, "%d:%02d", minutes, secs);
  }

  /**
   * Clips a text to {@code maxChars} <em>including</em> the trailing marker, so the result never
   * exceeds the width the caller budgeted for it.
   *
   * @param text the text to clip
   * @param maxChars the maximum length of the result, marker included
   * @return the text, clipped and marked when it did not fit
   */
  public static String truncate(String text, int maxChars) {
    if (text.length() <= maxChars) {
      return text;
    }
    return text.substring(0, Math.max(0, maxChars - 3)) + "...";
  }

  /**
   * Cuts a text until it fits its place on screen.
   *
   * @param text the full text
   * @param room the width available, in pixels
   * @param width the width a candidate takes, in pixels
   * @return the text, or its longest beginning that fits with the mark of a cut text
   */
  public static String fit(String text, float room, ToDoubleFunction<String> width) {
    return TextFit.line(text, room, width);
  }
}
