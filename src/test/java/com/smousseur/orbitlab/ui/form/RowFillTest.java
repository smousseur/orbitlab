package com.smousseur.orbitlab.ui.form;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.ui.component.Hover.State;
import org.junit.jupiter.api.Test;

/** The colour of a row, in the lists of every window. */
class RowFillTest {

  @Test
  void lightsUpUnderThePointer() {
    assertEquals(FormStyles.NO_FILL, FormStyles.rowFill(State.REST, false));
    assertEquals(FormStyles.HOVER_FILL, FormStyles.rowFill(State.HOVERED, false));
  }

  @Test
  void leavesAChosenRowAsItIsUnderThePointer() {
    assertEquals(FormStyles.CHOSEN_FILL, FormStyles.rowFill(State.REST, true));
    assertEquals(FormStyles.CHOSEN_FILL, FormStyles.rowFill(State.HOVERED, true));
  }

  @Test
  void doesNotLightADisabledRowUp() {
    assertEquals(FormStyles.NO_FILL, FormStyles.rowFill(State.DISABLED, false));
  }
}
