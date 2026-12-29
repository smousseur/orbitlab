package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.Locale;
import java.util.regex.Pattern;
import org.hipparchus.util.FastMath;

/**
 * How a report writes its figures. A browser has every character the bitmap fonts of the
 * application lack, so a minus is a minus and thousands are spaced.
 */
final class ReportText {

  /** What stands for a figure that does not apply. */
  static final String NONE = "-";

  /** The thrusts (N) from which one is written in the next unit. */
  static final double MEGANEWTON = 999_500.0;

  static final double KILONEWTON = 9_999.0;

  private static final char THIN_SPACE = '\u202f';
  private static final char MINUS = '\u2212';
  private static final Pattern NEGATIVE_ZERO = Pattern.compile("-0(\\.0+)?");

  private static final long MINUTE = 60L;
  private static final long HOUR = 3_600L;
  private static final long DAY = 86_400L;

  private ReportText() {}

  /**
   * A figure and its unit, which a tile writes apart.
   *
   * @param value the figure
   * @param unit its unit, or {@code null}
   */
  record Quantity(String value, String unit) {
    String text() {
      return unit == null ? value : value + " " + unit;
    }
  }

  static String number(double value, int decimals) {
    String text = String.format(Locale.ROOT, "%,." + decimals + "f", value);
    if (NEGATIVE_ZERO.matcher(text).matches()) {
      text = text.substring(1);
    }
    return text.replace(',', THIN_SPACE).replace('-', MINUS);
  }

  /** A number with its sign, and none in front of what rounds to nothing. */
  static String signed(double value, int decimals) {
    String text = number(value, decimals);
    boolean positive = value > 0.0 && !text.equals(number(0.0, decimals));
    return positive ? "+" + text : text;
  }

  static String duration(double seconds) {
    if (seconds <= 0.0) {
      return NONE;
    }
    if (seconds < 0.1) {
      return "< 0.1 s";
    }
    String tenths = String.format(Locale.ROOT, "%.1f", seconds);
    return Double.parseDouble(tenths) < MINUTE ? tenths + " s" : clock(seconds);
  }

  /** A date of the flight, counted from lift-off. */
  static String at(double seconds) {
    return "T+" + clock(seconds);
  }

  private static String clock(double seconds) {
    long total = FastMath.round(seconds);
    long minutes = total % HOUR / MINUTE;
    if (total >= DAY) {
      return String.format(
          Locale.ROOT, "%dd %02dh %02dm", total / DAY, total % DAY / HOUR, minutes);
    }
    return total >= HOUR
        ? String.format(Locale.ROOT, "%d:%02d:%02d", total / HOUR, minutes, total % MINUTE)
        : String.format(Locale.ROOT, "%d:%02d", minutes, total % MINUTE);
  }

  /** A velocity a burn delivers: a trim of a few centimeters per second is not nothing. */
  static Quantity deltaV(double metersPerSecond) {
    if (metersPerSecond <= 0.0) {
      return new Quantity(NONE, null);
    }
    if (metersPerSecond < 0.1) {
      return new Quantity("< 0.1", "m/s");
    }
    return new Quantity(number(metersPerSecond, metersPerSecond < 99.95 ? 1 : 0), "m/s");
  }

  static Quantity speed(double metersPerSecond) {
    return new Quantity(number(metersPerSecond, 0), "m/s");
  }

  static Quantity mass(double kilograms) {
    if (kilograms > 0.0 && kilograms < 0.5) {
      return new Quantity("< 1", "kg");
    }
    return kilograms < 999.5
        ? new Quantity(number(kilograms, 0), "kg")
        : new Quantity(number(kilograms / 1_000.0, 1), "t");
  }

  static Quantity thrust(double newtons) {
    if (newtons >= MEGANEWTON) {
      return new Quantity(number(newtons / 1e6, 1), "MN");
    }
    return newtons >= KILONEWTON
        ? new Quantity(number(newtons / 1e3, 0), "kN")
        : new Quantity(number(newtons, 0), "N");
  }

  static Quantity loadFactor(double g) {
    if (g < 0.01) {
      return new Quantity("< 0.01", "g");
    }
    return new Quantity(number(g, g < 0.1 ? 2 : 1), "g");
  }

  /** An altitude, to the hundred meters while it is one of the ascent or of a low orbit. */
  static Quantity altitude(double meters) {
    return new Quantity(number(meters / 1_000.0, FastMath.abs(meters) < 1e6 ? 1 : 0), "km");
  }

  /** The two heights of an orbit, both as fine as the highest one is written. */
  static Quantity orbit(double lowest, double highest) {
    int decimals = highest < 1e6 ? 1 : 0;
    return new Quantity(
        number(lowest / 1_000.0, decimals) + " \u00d7 " + number(highest / 1_000.0, decimals),
        "km");
  }

  /** An altitude held against another, always to the hundred meters. */
  static String kilometers(double meters) {
    return number(meters / 1_000.0, 1) + " km";
  }

  static String degrees(double degrees, int decimals) {
    return number(degrees, decimals) + "\u00b0";
  }

  static String coordinates(double latitude, double longitude) {
    return degrees(FastMath.abs(latitude), 3)
        + (latitude >= 0.0 ? " N " : " S ")
        + degrees(FastMath.abs(longitude), 3)
        + (longitude >= 0.0 ? " E" : " W");
  }

  static String burns(int count) {
    return switch (count) {
      case 0 -> "no burn";
      case 1 -> "1 burn";
      default -> count + " burns";
    };
  }

  static String stage(StageRole role) {
    return switch (role) {
      case BOOSTER -> "Boosters";
      case CORE -> "Core";
      case UPPER -> "Upper stage";
      case KICK -> "Payload";
    };
  }
}
