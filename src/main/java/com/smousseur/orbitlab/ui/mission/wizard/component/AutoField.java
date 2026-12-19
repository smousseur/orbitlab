package com.smousseur.orbitlab.ui.mission.wizard.component;

import com.smousseur.orbitlab.ui.component.ToggleSwitch;
import com.smousseur.orbitlab.ui.component.ValueField;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * A field whose value the wizard computes until the user wants their own, with the "Auto" switch
 * that says which of the two it holds.
 *
 * <p>Typing turns the switch off. Turning it off by a click keeps the value on display, which
 * becomes the user's; turning it back on brings the computed one back.
 */
public final class AutoField {

  private final ValueField field;
  private final Supplier<String> computed;
  private final ToggleSwitch auto;

  /**
   * Stands the switch beside a field and fills the field with the computed value.
   *
   * @param field the field to take over
   * @param computed the value to show while the switch is on, asked again at each {@link #update()}
   */
  public AutoField(ValueField field, Supplier<String> computed) {
    this.field = Objects.requireNonNull(field, "field");
    this.computed = Objects.requireNonNull(computed, "computed");
    auto = new ToggleSwitch("Auto", ValueField.HEIGHT, this::turned);
    field.addBeside(auto.getNode());
    restore(null);
  }

  /** Whether the field holds the computed value. */
  public boolean isAuto() {
    return auto.isOn() && !field.isEdited();
  }

  /** Keeps the field on the computed value, or leaves it to the user who has typed in it. */
  public void update() {
    if (isAuto()) {
      field.setText(computed.get());
    } else if (auto.isOn()) {
      auto.setOn(false);
    }
  }

  /**
   * Puts the field back in a recorded state.
   *
   * @param value the value the user had chosen, or {@code null} when it was the computed one
   */
  public void restore(String value) {
    field.accept();
    auto.setOn(value == null);
    field.setText(value == null ? computed.get() : value);
  }

  private void turned(boolean on) {
    if (on) {
      restore(null);
    }
  }
}
