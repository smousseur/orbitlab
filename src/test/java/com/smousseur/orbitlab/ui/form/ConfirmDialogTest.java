package com.smousseur.orbitlab.ui.form;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Test;

/** A question that names what it destroys, when the name is longer than the dialog is wide. */
class ConfirmDialogTest {

  private static final ToDoubleFunction<String> SIX_PIXELS_A_CHAR = text -> 6.0 * text.length();

  @Test
  void namesWhatItDestroys() {
    assertEquals(
        "Delete \"Coastal imager\"?",
        ConfirmDialog.question("Delete", "Coastal imager", 332f, SIX_PIXELS_A_CHAR));
  }

  @Test
  void leavesAQuestionThatJustFitsAlone() {
    assertEquals(
        "Delete \"Coastal imager\"?",
        ConfirmDialog.question("Delete", "Coastal imager", 144f, SIX_PIXELS_A_CHAR));
  }

  @Test
  void cutsTheNameAndKeepsTheEndOfTheQuestion() {
    assertEquals(
        "Delete \"Coastal im...\"?",
        ConfirmDialog.question("Delete", "Coastal imager", 143f, SIX_PIXELS_A_CHAR));
  }
}
