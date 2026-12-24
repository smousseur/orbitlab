package com.smousseur.orbitlab.ui.mission.wizard;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Random;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** How a number is written in a field, and how the one the user typed is found again. */
class FormNumbersTest {

  @ParameterizedTest
  @CsvSource({
    "1500.5, 1500.5",
    "8000.0, 8000",
    "0.0009, 0.0009",
    "-52.7690001234, -52.7690001234",
    "12345678.0, 12345678",
    "0.0, 0",
  })
  void writesEveryDecimalAndNoExponent(double value, String text) {
    assertEquals(text, FormNumbers.text(value));
    assertEquals(value, Double.parseDouble(FormNumbers.text(value)));
  }

  @ParameterizedTest
  @CsvSource({"51.6, 51.600", "90.0, 90.000", "51.6416, 51.6416"})
  void writesAtLeastTheDecimalsAskedFor(double value, String text) {
    assertEquals(text, FormNumbers.text(value, 3));
  }

  @Test
  void findsTheDegreesTypedBehindTheRadiansStored() {
    Random random = new Random(42);
    for (int i = 0; i < 10_000; i++) {
      double typed =
          BigDecimal.valueOf(random.nextDouble() * 180.0)
              .setScale(random.nextInt(7), RoundingMode.HALF_EVEN)
              .doubleValue();
      double stored = FastMath.toRadians(typed);

      assertEquals(
          typed,
          FormNumbers.typed(stored, FastMath.toDegrees(stored), FastMath::toRadians),
          "typed " + typed);
    }
  }

  /** A value that comes from a computation was never typed: there is nothing shorter to find. */
  @Test
  void keepsTheConvertedNumberWhenNoneShorterGivesTheValueBack() {
    double converted = Math.PI;

    assertEquals(converted, FormNumbers.typed(converted * 2.0, converted, number -> number * 2.0));
  }
}
