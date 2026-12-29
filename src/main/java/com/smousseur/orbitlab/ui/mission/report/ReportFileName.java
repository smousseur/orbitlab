package com.smousseur.orbitlab.ui.mission.report;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

/**
 * Names the file of a report after its mission and the end of its computation.
 *
 * <p>A mission is named freely, where a file is not. What a file name cannot hold on one of the
 * systems the application runs on becomes a dash, and so does what is not plain ASCII: the name
 * then goes unchanged through every file system, archive and address.
 */
final class ReportFileName {

  private static final int LONGEST_NAME = 60;
  private static final Pattern REFUSED = Pattern.compile("[^\\x20-\\x7e]|[\\\\/:*?\"<>|]");
  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

  private ReportFileName() {}

  /**
   * @param mission the name of the mission
   * @param computed when its computation ended, on the clock of the user
   * @return the name of the file
   */
  static String of(String mission, LocalDateTime computed) {
    String name = REFUSED.matcher(mission.strip()).replaceAll("-");
    if (name.isEmpty()) {
      name = "mission";
    }
    return name.substring(0, Math.min(name.length(), LONGEST_NAME))
        + "_"
        + DATE.format(computed)
        + ".html";
  }
}
