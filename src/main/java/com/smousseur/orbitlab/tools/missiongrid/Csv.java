package com.smousseur.orbitlab.tools.missiongrid;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** The CSV the grid is written in: every field quoted, one row per line whatever a field holds. */
final class Csv {

  private Csv() {}

  static String line(List<String> fields) {
    return fields.stream().map(Csv::quoted).collect(Collectors.joining(","));
  }

  private static String quoted(String field) {
    return '"' + field.replaceAll("\\s+", " ").replace("\"", "\"\"") + '"';
  }

  /**
   * Splits a line {@link #line} wrote.
   *
   * @param line the line
   * @return its fields
   */
  static List<String> fields(String line) {
    List<String> fields = new ArrayList<>();
    StringBuilder field = new StringBuilder();
    boolean inside = false;
    int i = 0;
    while (i < line.length()) {
      char c = line.charAt(i++);
      if (c == '"' && inside && i < line.length() && line.charAt(i) == '"') {
        field.append(c);
        i++;
      } else if (c == '"') {
        inside = !inside;
      } else if (c == ',' && !inside) {
        fields.add(field.toString());
        field.setLength(0);
      } else {
        field.append(c);
      }
    }
    fields.add(field.toString());
    return fields;
  }
}
