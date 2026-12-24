package com.smousseur.orbitlab.ui.mission.wizard;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.function.DoubleUnaryOperator;

/**
 * How the wizard writes a number in a field.
 *
 * <p>The value of a mission is written with all its decimals: the field is what the mission is
 * built from again, so a decimal left out there is a decimal taken off the mission. Only a number
 * the wizard proposes itself is rounded, and it is then the rounded one the mission is created
 * with.
 */
public final class FormNumbers {

  private FormNumbers() {}

  /**
   * Writes a number with every decimal it has: no exponent, which the user would not have typed,
   * and no trailing zeros.
   *
   * @param value the finite number to write
   * @return a text that reads back as the same number
   */
  public static String text(double value) {
    return text(value, 0);
  }

  /**
   * Writes a number with every decimal it has, and zeros after them up to a number of decimals.
   *
   * @param value the finite number to write
   * @param minimumDecimals how many decimals to write at least
   * @return a text that reads back as the same number
   */
  public static String text(double value, int minimumDecimals) {
    BigDecimal exact = BigDecimal.valueOf(value).stripTrailingZeros();
    return exact.setScale(Math.max(exact.scale(), minimumDecimals)).toPlainString();
  }

  /**
   * Writes an angle the wizard proposes, with the three decimals it proposes angles with.
   *
   * @param degrees the angle in degrees
   * @return the rounded angle
   */
  public static String proposedDegrees(double degrees) {
    return String.format(Locale.ROOT, "%.3f", degrees);
  }

  /**
   * The number typed in a field, found again from what the mission stores in another unit.
   *
   * <p>Converting back is not enough: 15.1 degrees become radians that convert back to
   * 15.099999999999998. The number typed is the one with the fewest decimals the mission would
   * store the same way.
   *
   * @param stored the value of the mission
   * @param converted the same value, converted to the unit of the field
   * @param conversion how a number of the field becomes a value of the mission
   * @return the shortest number that gives {@code stored} back, or {@code converted} when none does
   */
  public static double typed(double stored, double converted, DoubleUnaryOperator conversion) {
    BigDecimal exact = BigDecimal.valueOf(converted);
    for (int decimals = 0; decimals < exact.scale(); decimals++) {
      double shorter = exact.setScale(decimals, RoundingMode.HALF_EVEN).doubleValue();
      if (conversion.applyAsDouble(shorter) == stored) {
        return shorter;
      }
    }
    return converted;
  }
}
