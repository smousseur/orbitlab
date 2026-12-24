package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.font.BitmapText;
import com.jme3.scene.Node;
import com.simsilica.lemur.Label;
import com.smousseur.orbitlab.ui.component.TextFit;
import java.util.List;

/** Reads how a surface writes a name it has no room for. */
public final class CutName {

  /** A name no list has room for: 546 pixels wide in the font of the rows. */
  public static final String LONG =
      "Sun-synchronous observation demonstrator of the northern coasts and polar seas";

  private CutName() {}

  /**
   * The label a name was cut in. Fails unless there is one, on one line, that ends with the mark of
   * a cut text.
   *
   * @param surface where to look, already laid out
   * @param name the full name
   */
  public static Label in(Node surface, String name) {
    String start = name.substring(0, 3);
    List<Label> labels =
        surface.descendantMatches(Label.class).stream()
            .filter(label -> label.getText().startsWith(start))
            .toList();
    assertEquals(1, labels.size(), () -> "labels that start with " + start);
    Label label = labels.getFirst();
    String text = label.getText();
    assertTrue(text.endsWith(TextFit.MARK), () -> "not cut: " + text);
    assertTrue(name.startsWith(text.substring(0, text.length() - TextFit.MARK.length())), text);
    assertEquals(1, linesOf(label), () -> "lines of " + text);
    return label;
  }

  /** How many lines a label is drawn over, once laid out. */
  public static int linesOf(Label label) {
    return label.descendantMatches(BitmapText.class).getFirst().getLineCount();
  }

  /** Where the text of a left-aligned label ends on screen. */
  public static float rightOf(Label label) {
    return label.getWorldTranslation().x + label.getFont().getLineWidth(label.getText());
  }
}
