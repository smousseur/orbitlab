package com.smousseur.orbitlab.ui.mission.wizard.component;

import com.smousseur.orbitlab.ui.component.ValueField;
import java.util.Objects;
import java.util.Optional;
import java.util.function.DoublePredicate;

/**
 * What a field of the wizard takes: a number, in a range, and what to tell the user otherwise.
 *
 * @param accepted the numbers the field takes
 * @param refusal what stands below the field when it holds anything else
 */
public record NumberRule(DoublePredicate accepted, String refusal) {

  public NumberRule {
    Objects.requireNonNull(accepted, "accepted");
    Objects.requireNonNull(refusal, "refusal");
  }

  /** The number the text reads as, or empty when it is none or one that is not accepted. */
  public Optional<Double> read(String text) {
    return number(text).filter(accepted::test);
  }

  /**
   * Marks the field when its value is refused, and takes an earlier mark off when it is not.
   *
   * @return the refusal, or empty when the value can be used
   */
  public Optional<String> check(ValueField field) {
    if (read(field.getText()).isPresent()) {
      field.accept();
      return Optional.empty();
    }
    field.refuse(refusal);
    return Optional.of(refusal);
  }

  /** The finite number the text reads as, if any: no field of the wizard has a use for another. */
  public static Optional<Double> number(String text) {
    try {
      double value = Double.parseDouble(text.trim());
      return Double.isFinite(value) ? Optional.of(value) : Optional.empty();
    } catch (NumberFormatException e) {
      return Optional.empty();
    }
  }
}
