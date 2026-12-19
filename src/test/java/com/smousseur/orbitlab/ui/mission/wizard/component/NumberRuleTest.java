package com.smousseur.orbitlab.ui.mission.wizard.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** What counts as a number in the fields of the wizard. */
class NumberRuleTest {

  private static final NumberRule POSITIVE = new NumberRule(value -> value > 0, "more than 0");

  @Test
  void readsADecimalWithOrWithoutSpacesAround() {
    assertEquals(Optional.of(10.5), POSITIVE.read("10.5"));
    assertEquals(Optional.of(10.5), POSITIVE.read(" 10.5 "));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", "heavy", "10,5", "NaN", "Infinity", "1e999", "10 500"})
  void doesNotReadWhatIsNoNumber(String text) {
    assertTrue(POSITIVE.read(text).isEmpty());
  }

  @Test
  void doesNotReadANumberItRefuses() {
    assertTrue(POSITIVE.read("0").isEmpty());
    assertTrue(POSITIVE.read("-3").isEmpty());
  }
}
