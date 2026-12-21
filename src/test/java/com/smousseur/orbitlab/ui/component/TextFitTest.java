package com.smousseur.orbitlab.ui.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Test;

/** How a text is cut to its place: on one line, around a name, or over a few lines. */
class TextFitTest {

  private static final ToDoubleFunction<String> SIX_PIXELS_A_CHAR = text -> 6.0 * text.length();

  @Test
  void aLineThatFitsIsLeftAlone() {
    assertEquals("Watch", TextFit.line("Watch", 30f, SIX_PIXELS_A_CHAR));
  }

  @Test
  void aLineTooLongIsCutWithItsMarkInside() {
    String cut = TextFit.line("Geostationary relay", 60f, SIX_PIXELS_A_CHAR);

    assertEquals("Geostat...", cut);
    assertTrue(SIX_PIXELS_A_CHAR.applyAsDouble(cut) <= 60.0);
  }

  @Test
  void aTitleThatFitsIsLeftAlone() {
    assertEquals(
        "LEO-001 is ready", TextFit.around("", "LEO-001", " is ready", 250f, SIX_PIXELS_A_CHAR));
  }

  /** What the title says of the name stays whole: the name is what gives way. */
  @Test
  void aLongNameIsCutAndTheRestOfTheTitleKept() {
    String title =
        TextFit.around(
            "Could not save \"",
            "A workspace name long enough to push the quote out",
            "\"",
            150f,
            SIX_PIXELS_A_CHAR);

    assertTrue(title.startsWith("Could not save \"A"), title);
    assertTrue(title.endsWith("...\""), title);
    assertTrue(SIX_PIXELS_A_CHAR.applyAsDouble(title) <= 150.0, title);
  }

  @Test
  void aShortTextIsOneLine() {
    assertEquals(List.of("not found"), TextFit.wrap("not found", 60f, 3, SIX_PIXELS_A_CHAR));
  }

  @Test
  void aLongTextBreaksBetweenItsWords() {
    assertEquals(
        List.of("the upper", "stage runs", "dry"),
        TextFit.wrap("the upper stage runs dry", 60f, 3, SIX_PIXELS_A_CHAR));
  }

  @Test
  void aTextPastItsLastLineEndsWithTheMark() {
    List<String> lines =
        TextFit.wrap(
            "the upper stage runs dry before the target orbit is reached",
            60f,
            3,
            SIX_PIXELS_A_CHAR);

    assertEquals(3, lines.size());
    assertEquals(List.of("the upper", "stage runs"), lines.subList(0, 2));
    assertTrue(lines.getLast().endsWith("..."), lines::toString);
    lines.forEach(line -> assertTrue(SIX_PIXELS_A_CHAR.applyAsDouble(line) <= 60.0, line));
  }

  /** A path has no space to break at: it is cut where the line ends. */
  @Test
  void aWordWiderThanTheLineIsCutInTheMiddle() {
    assertEquals(
        List.of("in", "C:/Users/s", "omeone/x"),
        TextFit.wrap("in C:/Users/someone/x", 60f, 3, SIX_PIXELS_A_CHAR));
  }

  /** Each line of a list of reasons starts a line of its own. */
  @Test
  void aBreakInTheTextStartsANewLine() {
    assertEquals(
        List.of("Alpha: no", "Bravo: no"),
        TextFit.wrap("Alpha: no\nBravo: no", 60f, 3, SIX_PIXELS_A_CHAR));
  }

  @Test
  void anEmptyTextHasNoLine() {
    assertEquals(List.of(), TextFit.wrap("", 60f, 3, SIX_PIXELS_A_CHAR));
  }
}
