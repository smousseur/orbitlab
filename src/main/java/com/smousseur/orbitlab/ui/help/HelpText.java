package com.smousseur.orbitlab.ui.help;

import java.util.List;
import java.util.Objects;

/**
 * One help: what a window is for in one sentence, then its gestures, one row each, under a few
 * headings. What the tooltips already say is left to them.
 *
 * @param name what is explained, as the title and the link back to it say it
 * @param purpose one sentence
 * @param sections the gestures
 */
public record HelpText(String name, String purpose, List<Section> sections) {

  /**
   * A heading and its rows.
   *
   * @param heading in capitals, like the other headings of the interface
   * @param rows top first
   */
  public record Section(String heading, List<Row> rows) {
    public Section {
      Objects.requireNonNull(heading, "heading");
      rows = List.copyOf(rows);
    }
  }

  /**
   * What the user does or sees, and what it does or means.
   *
   * @param gesture short enough for one line of its column
   * @param effect laid over as many lines as it needs
   */
  public record Row(String gesture, String effect) {
    public Row {
      Objects.requireNonNull(gesture, "gesture");
      Objects.requireNonNull(effect, "effect");
    }
  }

  public HelpText {
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(purpose, "purpose");
    sections = List.copyOf(sections);
  }
}
