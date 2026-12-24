package com.smousseur.orbitlab.ui.component;

import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;

/**
 * Writes a name the user chose, which can be of any length, on one line of a list or a header.
 *
 * <p>A label of a fixed width does not cut its text: Lemur breaks it over as many lines as it
 * takes, and they are drawn over what stands below. The name is cut here instead, and told in full
 * by a tooltip. A name that fits has none, since it would repeat what is on screen.
 */
public final class OneLineName {

  private OneLineName() {}

  /**
   * Writes a name in a label of its own, which takes the pointer when the name is cut.
   *
   * @param label where to write it, already carrying its final font
   * @param name the full name
   * @param room the width the text may take, in pixels
   */
  public static void write(Label label, String name, float room) {
    write(label, name, room, label);
  }

  /**
   * Writes a name in the label of a larger element.
   *
   * @param label where to write it, already carrying its final font
   * @param name the full name
   * @param room the width the text may take, in pixels
   * @param zone what the pointer is looked for on to tell the name in full: a row that answers the
   *     pointer would lose it on a label that listens to it too
   */
  public static void write(Label label, String name, float room, Panel zone) {
    // Lemur measures a text that ends with a space too short, and breaks it over two lines.
    String full = name.strip();
    String shown = TextFit.line(full, room, label.getFont()::getLineWidth);
    label.setText(shown);
    if (!shown.equals(full)) {
      Tooltip.on(zone, label, full);
    }
  }
}
