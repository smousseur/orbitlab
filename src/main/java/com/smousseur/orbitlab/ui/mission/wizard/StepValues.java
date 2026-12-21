package com.smousseur.orbitlab.ui.mission.wizard;

import java.util.List;
import java.util.Map;

/** Contract for wizard steps that expose their current widget values. */
@FunctionalInterface
public interface StepValues {

  /**
   * @return the values currently held by this step's widgets, keyed by {@link FormField#key()}.
   *     Values are a {@link String}, a {@link Number} ({@link Long} or {@link Double} — a slider
   *     rounds to a {@link Long}) or a {@link Boolean}.
   */
  Map<String, Object> getValues();

  /**
   * @return what is written in the fields of this step, always in the same order and whether or not
   *     it can be read: {@link #getValues()} leaves out an entry that cannot, or gives the value it
   *     falls back on
   */
  default List<String> getTexts() {
    return List.of();
  }

  /**
   * Prefills this step's widgets from values previously produced by {@link #getValues()} — the
   * wizard's edit mode reopens on the mission's own configuration. Keys this step does not own are
   * ignored, and a missing key leaves the corresponding widget at its default.
   *
   * <p>Numbers are read leniently: the map may carry them as {@link Double}, {@link Long} or even
   * their {@link String} form depending on which widget produced them.
   *
   * @param values the values to apply, keyed by {@link FormField#key()}
   */
  default void applyValues(Map<String, Object> values) {}

  /**
   * Checks the fields of this step and marks every one whose value the mission cannot use: a user
   * with two mistakes sees both at once.
   *
   * @return why they are refused, in the order of the page; empty when the step can be left
   */
  default List<String> validate() {
    return List.of();
  }

  /**
   * Typed accessor.
   *
   * @return the value for {@code field}, or {@code null} if this step does not expose it.
   */
  default <T> T getValue(FormField<T> field) {
    Object raw = getValues().get(field.key());
    return raw == null ? null : field.cast(raw);
  }
}
