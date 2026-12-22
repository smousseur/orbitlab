package com.smousseur.orbitlab.ui.timeline.mission;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.ToDoubleFunction;
import org.orekit.time.AbsoluteDate;

/**
 * The linear map between a mission's time window, or the part of it the track shows ({@link
 * TimeView}), and the pixels of the timeline track, and the single owner of that projection.
 *
 * <p><b>Linear, with no deformation.</b> Propulsive phases are ~2% of a GEO's duration, so an
 * honest axis compresses the whole ascent into a handful of pixels. That cost is paid by the
 * markers, which are declustered instead ({@code PhaseMarkerCluster}); it is not paid by bending
 * the axis, because a track whose distances are not durations lies about the only thing it exists
 * to say — and it would lie exactly where {@code NAV-3} will later put a scrub whose cursor
 * position must be a date.
 *
 * <p>Free of any JME dependency on purpose: dates, doubles and pixel coordinates only, so the
 * projection can be tested without a render loop.
 */
public final class TimeAxis {

  private final AbsoluteDate start;
  private final AbsoluteDate end;
  private final double durationSeconds;
  private final TimeView view;
  private final float x0;
  private final float width;

  /**
   * Builds the axis of a mission window.
   *
   * @param start the window's first sample date
   * @param end the window's last sample date, strictly after {@code start}
   * @param x0 the x coordinate of the track's left edge, in the widget's local space
   * @param width the track width in pixels, strictly positive
   * @throws IllegalArgumentException if the window or the width is not strictly positive
   */
  public TimeAxis(AbsoluteDate start, AbsoluteDate end, float x0, float width) {
    this(start, end, null, x0, width);
  }

  private TimeAxis(AbsoluteDate start, AbsoluteDate end, TimeView view, float x0, float width) {
    this.start = Objects.requireNonNull(start, "start");
    this.end = Objects.requireNonNull(end, "end");
    this.durationSeconds = end.durationFrom(start);
    if (!(durationSeconds > 0.0)) {
      throw new IllegalArgumentException("window duration must be > 0, got " + durationSeconds);
    }
    if (!(width > 0f)) {
      throw new IllegalArgumentException("track width must be > 0, got " + width);
    }
    this.view = view == null ? TimeView.whole(durationSeconds) : view;
    this.x0 = x0;
    this.width = width;
  }

  /**
   * The same window and the same track, showing another part of the flight.
   *
   * @param shown the part to show, of a flight as long as this one
   */
  TimeAxis showing(TimeView shown) {
    return new TimeAxis(start, end, Objects.requireNonNull(shown, "shown"), x0, width);
  }

  /** The part of the flight the track shows. */
  TimeView view() {
    return view;
  }

  /** Whether a date is on the part of the flight the track shows. */
  boolean shows(AbsoluteDate date) {
    return view.contains(date.durationFrom(start));
  }

  /**
   * Reads an offset off the track.
   *
   * @param x an x in the widget's local space, clamped into the track
   * @return the seconds elapsed since {@link #start()} there
   */
  double xToOffset(float x) {
    return view.from() + view.length() * clamp01((x - x0) / (double) width);
  }

  /** The window's first date. */
  public AbsoluteDate start() {
    return start;
  }

  /** The window's last date. */
  public AbsoluteDate end() {
    return end;
  }

  /** The window's length in seconds, always strictly positive. */
  public double durationSeconds() {
    return durationSeconds;
  }

  /** The track's left edge, in the widget's local space. */
  public float x0() {
    return x0;
  }

  /** The track's width in pixels. */
  public float width() {
    return width;
  }

  /**
   * Projects a date onto the track.
   *
   * <p>The clamp is not a defensive precaution: it is the specified behaviour of the {@code now}
   * indicator, which pins itself to whichever bound it has passed. What must not gather at the
   * bounds has to ask {@link #shows} first.
   *
   * @param date the date to project
   * @return an x within {@code [x0, x0 + width]}
   */
  public float timeToX(AbsoluteDate date) {
    return offsetToX(date.durationFrom(start));
  }

  /**
   * Projects an offset from {@link #start()} onto the track.
   *
   * @param secondsFromStart seconds elapsed since the window's start, any sign
   * @return an x within {@code [x0, x0 + width]}
   */
  public float offsetToX(double secondsFromStart) {
    return x0 + width * (float) clamp01((secondsFromStart - view.from()) / view.length());
  }

  /**
   * Reads a date off the track.
   *
   * @param x an x in the widget's local space, clamped into the track
   * @return the corresponding date, within the part of the flight shown
   */
  public AbsoluteDate xToTime(float x) {
    return start.shiftedBy(xToOffset(x));
  }

  private static double clamp01(double v) {
    if (v < 0.0 || Double.isNaN(v)) {
      return 0.0;
    }
    return Math.min(v, 1.0);
  }

  /**
   * One major graduation.
   *
   * @param offsetSeconds seconds elapsed since the window's start
   * @param x the graduation's x in the widget's local space
   * @param label the {@code T+…} caption
   */
  public record Tick(double offsetSeconds, float x, String label) {}

  /**
   * Upper bound on the number of major graduations. The design target is 6 to 10; only the two gaps
   * in {@link #STEPS} (a window just over 10 min, a window of a few weeks) land under 6, and no
   * step in the table can be chosen without honouring this bound.
   */
  public static final int MAX_MAJOR_TICKS = 10;

  /**
   * The round step values a graduation may take, ascending. Deliberately not a computed "nice
   * number" ladder: a time axis reads in units a human names, and 3 h has to be available where a
   * decimal ladder would offer 2 h or 5 h.
   */
  private static final double[] STEPS = {
    1, 5, 15, 30, 60, 300, 900, 1800, 3600, 10800, 21600, 43200, 86400, 172800, 604800, 1209600,
    2592000
  };

  /**
   * The steps of a part of the flight, where the wheel goes through every length: the gaps of
   * {@link #STEPS} would leave three graduations on many of them.
   */
  private static final double[] CLOSE_STEPS = {
    5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600, 7200, 10800, 21600, 43200, 86400, 172800,
    432000, 864000, 1728000, 2592000
  };

  /**
   * The graduation step for this window: the smallest table value whose graduation count fits in
   * {@link #MAX_MAJOR_TICKS}. Windows longer than the table's reach (beyond ~10 months) keep
   * extending in whole multiples of the table's largest step ({@code STEPS[STEPS.length - 1]}, 30
   * days) — a round number of months rather than a single fixed step that would silently blow
   * through the tick budget on a multi-year mission.
   *
   * <p>The fixed count of 21 graduations that {@code ScrubberTrack} draws is deliberately not
   * reused — a count that does not depend on the window is exactly what made the existing scrubber
   * decorative.
   *
   * @return the step in seconds
   */
  public double tickStepSeconds() {
    for (double step : view.isWhole() ? STEPS : CLOSE_STEPS) {
      if (tickCount(step) <= MAX_MAJOR_TICKS) {
        return step;
      }
    }
    double base = STEPS[STEPS.length - 1];
    double step = base;
    while (tickCount(step) > MAX_MAJOR_TICKS) {
      step += base;
    }
    return step;
  }

  /**
   * The major graduations of the part of the flight shown.
   *
   * @return the graduations, in chronological order; never empty
   */
  public List<Tick> majorTicks() {
    double step = tickStepSeconds();
    // tickStepSeconds() only ever returns a step whose count already fits MAX_MAJOR_TICKS, so
    // narrowing to int here is safe — the unsafe narrowing this class used to do was inside
    // tickCount() itself, see the note there.
    int count = (int) tickCount(step);
    long first = firstMultiple(step);
    boolean whole = view.isWhole() || namesEvery(first, count, step);
    List<Tick> ticks = new ArrayList<>(count);
    for (int i = 0; i < count; i++) {
      double offset = (first + i) * step;
      String label = whole ? formatTickLabel(offset) : clockLabel(offset, step, i == 0);
      ticks.add(new Tick(offset, offsetToX(offset), label));
    }
    return List.copyOf(ticks);
  }

  /** Whether {@link #formatTickLabel} drops nothing from any graduation, and so repeats none. */
  private static boolean namesEvery(long first, int count, double step) {
    for (int i = 0; i < count; i++) {
      long s = Math.round((first + i) * step);
      long dropped = s < 3600 ? 0 : s < 86400 ? s % 60 : s % 3600;
      if (dropped != 0) {
        return false;
      }
    }
    return true;
  }

  /**
   * A graduation far into the flight and close to the next one, read as a clock: whole for the
   * first, and only what changes for the others.
   */
  private static String clockLabel(double offset, double step, boolean whole) {
    long s = Math.round(offset);
    long h = s % 86400 / 3600;
    long min = s % 3600 / 60;
    boolean seconds = step < 60;
    if (!whole) {
      return seconds
          ? String.format(Locale.ROOT, "%02d:%02d", min, s % 60)
          : String.format(Locale.ROOT, "%02d:%02d", h, min);
    }
    String day = s < 86400 ? "T+" : "T+" + s / 86400 + "d ";
    return day
        + String.format(Locale.ROOT, "%02d:%02d", h, min)
        + (seconds ? String.format(Locale.ROOT, ":%02d", s % 60) : "");
  }

  private long firstMultiple(double step) {
    return (long) Math.ceil(view.from() / step);
  }

  /**
   * The number of graduations a step produces over the part shown, computed in {@code long}.
   *
   * <p>A multi-decade mission window at the smallest table step (1 s) overflows {@code int}: the
   * true count is in the billions, so a naive {@code (int)} cast would silently saturate and then
   * wrap negative on the {@code + 1}. {@link #tickStepSeconds()} tries that 1 s step first, so an
   * overflowed count would have looked like a suspiciously good — and wrong — fit, handing {@link
   * #majorTicks()} a negative size and an {@code IllegalArgumentException} from {@code ArrayList}.
   * Staying in {@code long} until the step is already known to be small removes the overflow
   * instead of hiding it.
   */
  private long tickCount(double step) {
    return (long) Math.floor(view.to() / step) - firstMultiple(step) + 1L;
  }

  /**
   * The least space between two captions. With the 2 px a text's width already includes, it shows
   * as one character: any less and "T+40min" and "T+45min" read as a single word.
   */
  private static final float CAPTION_GAP = 4f;

  /**
   * The text written under a graduation.
   *
   * @param text the {@code T+…} text
   * @param left the x of its left end, in the widget's local space
   * @param width the width it takes, in pixels
   */
  public record Caption(String text, float left, float width) {}

  /**
   * The captions of the {@link #majorTicks()}, centred under their graduations and brought back
   * inside the track at both ends. Each starts on a whole pixel, anywhere else a bitmap font is
   * blurred.
   *
   * <p>A graduation close to the end of the track can have its caption brought back against the
   * previous one. It then goes without: its mark is still there, and the step reads off the others.
   *
   * @param widthOf the width a text takes, in pixels
   * @return the captions, left to right, at least {@link #CAPTION_GAP} apart
   */
  public List<Caption> captions(ToDoubleFunction<String> widthOf) {
    List<Caption> captions = new ArrayList<>();
    float earliestLeft = x0;
    for (Tick tick : majorTicks()) {
      float textWidth = (float) widthOf.applyAsDouble(tick.label());
      float centred = Math.round(tick.x() - textWidth / 2f);
      float left = Math.max(x0, Math.min(centred, x0 + width - textWidth));
      if (left >= earliestLeft) {
        captions.add(new Caption(tick.label(), left, textWidth));
        earliestLeft = left + textWidth + CAPTION_GAP;
      }
    }
    return captions;
  }

  /**
   * Formats a graduation caption: relative to the window's start, closed up so that ten of them
   * hold side by side on the track. After hours and after minutes, the second unit is a two-digit
   * number without its name, as a clock is read. The absolute UTC date deliberately appears only in
   * the tooltip — the capsule's own clock stays the application's absolute reference.
   *
   * @param secondsFromStart the offset to format, in seconds
   * @return {@code "T+0"}, {@code "T+45s"}, {@code "T+1min30"}, {@code "T+1h30"}, {@code
   *     "T+1d12h"}…
   */
  public static String formatTickLabel(double secondsFromStart) {
    long s = (long) Math.abs(secondsFromStart);
    if (s == 0) {
      return "T+0";
    }
    if (s < 60) {
      return "T+" + s + "s";
    }
    if (s < 3600) {
      return "T+" + s / 60 + "min" + unlessZero("%02d", s % 60);
    }
    if (s < 86400) {
      return "T+" + s / 3600 + "h" + unlessZero("%02d", s % 3600 / 60);
    }
    return "T+" + s / 86400 + "d" + unlessZero("%dh", s % 86400 / 3600);
  }

  private static String unlessZero(String format, long value) {
    return value == 0 ? "" : String.format(Locale.ROOT, format, value);
  }

  /**
   * Formats an offset from the window's start for the tooltip: at most two units, truncated
   * downward.
   *
   * @param secondsFromStart the offset to format, in seconds
   * @return {@code "T+0"}, {@code "T+45 s"}, {@code "T+12 min"}, {@code "T+2 d 12 h"}…
   */
  public static String formatOffset(double secondsFromStart) {
    double s = Math.abs(secondsFromStart);
    if (s < 1.0) {
      return "T+0";
    }
    return "T+" + twoUnits(s, false);
  }

  /**
   * Formats an offset from the window's start down to the second, for a list of transitions: the
   * two units of {@link #formatOffset} read the same for a coast and the burn that ends it, once
   * the flight is hours old.
   *
   * @param secondsFromStart the offset to format, in seconds
   * @return {@code "T+0 s"}, {@code "T+2 min 05 s"}, {@code "T+3 d 08 h 02 min 05 s"}…
   */
  public static String formatOffsetToTheSecond(double secondsFromStart) {
    long s = (long) Math.abs(secondsFromStart);
    if (s < 60) {
      return "T+" + s + " s";
    }
    if (s < 3600) {
      return String.format(Locale.ROOT, "T+%d min %02d s", s / 60, s % 60);
    }
    if (s < 86400) {
      return String.format(Locale.ROOT, "T+%d h %02d min %02d s", s / 3600, s % 3600 / 60, s % 60);
    }
    return String.format(
        Locale.ROOT,
        "T+%d d %02d h %02d min %02d s",
        s / 86400,
        s % 86400 / 3600,
        s % 3600 / 60,
        s % 60);
  }

  /**
   * Formats the gap shown beside a pinned {@code now} indicator: same truncation rule as an offset,
   * but the second unit is zero-padded and a gap under ten seconds keeps one decimal, because that
   * is the range in which a pinned indicator is about to unpin.
   *
   * @param seconds the gap, sign ignored
   * @return {@code "4.2 s"}, {@code "18 min 20 s"}, {@code "3 d 04 h"}…
   */
  public static String formatGap(double seconds) {
    double s = Math.abs(seconds);
    if (s < 10.0) {
      return String.format(Locale.ROOT, "%.1f s", s);
    }
    return twoUnits(s, true);
  }

  /**
   * Shared body of the offset and the gap: the largest unit that fits, then the remainder in the
   * next one down, both truncated toward zero.
   *
   * @param s a non-negative number of seconds
   * @param padSecondUnit whether the second unit is zero-padded to two digits
   * @return the formatted body, without any {@code T+} prefix
   */
  private static String twoUnits(double s, boolean padSecondUnit) {
    String fmt = padSecondUnit ? "%d %s %02d %s" : "%d %s %d %s";
    if (s < 60.0) {
      return (long) s + " s";
    }
    if (s < 3600.0) {
      long min = (long) (s / 60.0);
      long sec = (long) (s - min * 60.0);
      return sec == 0 && !padSecondUnit
          ? min + " min"
          : String.format(Locale.ROOT, fmt, min, "min", sec, "s");
    }
    if (s < 86400.0) {
      long h = (long) (s / 3600.0);
      long min = (long) ((s - h * 3600.0) / 60.0);
      return min == 0 && !padSecondUnit
          ? h + " h"
          : String.format(Locale.ROOT, fmt, h, "h", min, "min");
    }
    long d = (long) (s / 86400.0);
    long h = (long) ((s - d * 86400.0) / 3600.0);
    return h == 0 && !padSecondUnit ? d + " d" : String.format(Locale.ROOT, fmt, d, "d", h, "h");
  }
}
