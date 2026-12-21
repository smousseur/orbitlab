package com.smousseur.orbitlab.ui.component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Cuts a text to the place it has on screen: on one line, around the name a title carries, or over
 * a few lines.
 *
 * <p>The width of a text is handed in, usually a font's {@code getLineWidth}, so that the rules are
 * tested without a font and are the same whatever font draws them. A cut text always ends with
 * {@link #MARK}, inside the room it was given.
 */
public final class TextFit {

  /** What a cut text ends with. */
  public static final String MARK = "...";

  private TextFit() {}

  /**
   * Cuts a text until it fits its place on screen.
   *
   * @param text the full text
   * @param room the width available, in pixels
   * @param width the width a candidate takes, in pixels
   * @return the text, or its longest beginning that fits with the mark of a cut text
   */
  public static String line(String text, float room, ToDoubleFunction<String> width) {
    String fitted = text;
    for (int length = text.length() - 1;
        length >= MARK.length() && width.applyAsDouble(fitted) > room;
        length--) {
      fitted = text.substring(0, length - MARK.length()) + MARK;
    }
    return fitted;
  }

  /**
   * Cuts the name a title carries, and only the name, until the whole title fits.
   *
   * @param before what the title says before the name
   * @param name the name, which gives way
   * @param after what the title says after the name
   * @param room the width available, in pixels
   * @param width the width a candidate takes, in pixels
   * @return the title, its name cut if it had to be
   */
  public static String around(
      String before, String name, String after, float room, ToDoubleFunction<String> width) {
    return before + line(name, room, cut -> width.applyAsDouble(before + cut + after)) + after;
  }

  /**
   * Lays a text over lines no wider than the room, breaking between words, and a word wider than a
   * whole line where the line ends. A line break in the text starts a new line. Past the last line
   * allowed, the text is cut and the last line ends with the mark.
   *
   * @param text the full text
   * @param room the width of a line, in pixels
   * @param maxLines how many lines the text may take
   * @param width the width a candidate takes, in pixels
   * @return the lines, top first; none for an empty text
   */
  public static List<String> wrap(
      String text, float room, int maxLines, ToDoubleFunction<String> width) {
    List<String> lines = new ArrayList<>();
    for (String paragraph : text.split("\n", -1)) {
      lines.addAll(wrapParagraph(paragraph, room, width));
    }
    lines.removeIf(String::isEmpty);
    if (lines.size() <= maxLines) {
      return lines;
    }
    List<String> kept = new ArrayList<>(lines.subList(0, maxLines));
    String last = kept.getLast();
    while (!last.isEmpty() && width.applyAsDouble(last + MARK) > room) {
      last = last.substring(0, last.length() - 1);
    }
    kept.set(maxLines - 1, last + MARK);
    return kept;
  }

  private static List<String> wrapParagraph(
      String paragraph, float room, ToDoubleFunction<String> width) {
    List<String> lines = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    for (String word : paragraph.split(" ")) {
      if (word.isEmpty()) {
        continue;
      }
      String candidate = current.isEmpty() ? word : current + " " + word;
      if (width.applyAsDouble(candidate) <= room) {
        current.setLength(0);
        current.append(candidate);
        continue;
      }
      if (!current.isEmpty()) {
        lines.add(current.toString());
        current.setLength(0);
      }
      String rest = word;
      while (width.applyAsDouble(rest) > room) {
        int length = rest.length();
        while (length > 1 && width.applyAsDouble(rest.substring(0, length)) > room) {
          length--;
        }
        lines.add(rest.substring(0, length));
        rest = rest.substring(length);
      }
      current.append(rest);
    }
    lines.add(current.toString());
    return lines;
  }
}
