package com.smousseur.orbitlab.ui.mission.report;

/**
 * Rewrites the words of a report for the application, whose bitmap fonts only carry the characters
 * 32 to 126: any other is left out of the text without a word.
 */
final class AsciiText {

  private AsciiText() {}

  /**
   * @param text words of the report, or {@code null}
   * @return the same in ASCII, or {@code null}
   */
  static String of(String text) {
    return text == null
        ? null
        : text.replace("\u00b0", " deg")
            .replace("\u00b1", "+/-")
            .replace("\u00d7", "x")
            .replace("\u0394", "D")
            .replace("\u2212", "-")
            .replace("\u202f", " ")
            .replace("\u2713 ", "")
            .replace("\u2717 ", "");
  }
}
