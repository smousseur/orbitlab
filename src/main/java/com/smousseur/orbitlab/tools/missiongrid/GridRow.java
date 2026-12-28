package com.smousseur.orbitlab.tools.missiongrid;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * What became of one mission of the grid, as one line of its CSV.
 *
 * <p>The values are kept as the text they are written with, so that a grid read back from its file
 * equals the one just flown, and two grids compare without a rounding of their own.
 *
 * @param id the id of the mission
 * @param outcome how it ended
 * @param reason why it was refused or failed, empty when it flew
 * @param launchDate the launch date, empty when none was found
 * @param searchSeconds how long the launch window took to find (s)
 * @param computeSeconds how long the computation took (s)
 * @param metrics the figures read on the flight; a metric the flight does not have is absent
 * @param breaches the rules the flight breaks, and how
 */
public record GridRow(
    String id,
    Outcome outcome,
    String reason,
    String launchDate,
    double searchSeconds,
    double computeSeconds,
    Map<Metric, String> metrics,
    Map<ExactRule, String> breaches) {

  private static final int LEADING_COLUMNS = 6;

  /** How a mission of the grid ended. */
  public enum Outcome {
    /** It flew; its figures say how well. */
    FLOWN("volée"),
    /** It was turned down before the computation, with a reason. */
    REFUSED("refusée"),
    /** It was accepted, and its computation broke. */
    FAILED("échec");

    private final String label;

    Outcome(String label) {
      this.label = label;
    }

    String label() {
      return label;
    }
  }

  public GridRow {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(outcome, "outcome");
    Objects.requireNonNull(reason, "reason");
    Objects.requireNonNull(launchDate, "launchDate");
    metrics = Map.copyOf(metrics);
    breaches = Map.copyOf(breaches);
  }

  /** A mission that did not fly. */
  static GridRow grounded(
      String id,
      Outcome outcome,
      String reason,
      String launchDate,
      double searchSeconds,
      double computeSeconds) {
    return new GridRow(
        id, outcome, reason, launchDate, searchSeconds, computeSeconds, Map.of(), Map.of());
  }

  /** The value of a metric, or {@code NaN} when the flight has none. */
  double value(Metric metric) {
    String written = metrics.get(metric);
    return written == null ? Double.NaN : Double.parseDouble(written);
  }

  /** The header of the CSV. */
  static String header() {
    List<String> fields =
        new ArrayList<>(List.of("id", "outcome", "reason", "launch_date", "search_s", "compute_s"));
    for (Metric metric : Metric.values()) {
      fields.add(metric.name());
    }
    for (ExactRule rule : ExactRule.values()) {
      fields.add("RULE_" + rule.name());
    }
    return Csv.line(fields);
  }

  String toCsv() {
    List<String> fields =
        new ArrayList<>(
            List.of(
                id,
                outcome.name(),
                reason,
                launchDate,
                String.format(Locale.ROOT, "%.1f", searchSeconds),
                String.format(Locale.ROOT, "%.1f", computeSeconds)));
    for (Metric metric : Metric.values()) {
      fields.add(metrics.getOrDefault(metric, ""));
    }
    for (ExactRule rule : ExactRule.values()) {
      fields.add(breaches.getOrDefault(rule, ""));
    }
    return Csv.line(fields);
  }

  /**
   * Reads a line back.
   *
   * @param line a line {@link #toCsv} wrote
   * @return the row
   * @throws IllegalArgumentException if the line was written with other metrics or rules
   */
  static GridRow parse(String line) {
    List<String> fields = Csv.fields(line);
    int expected = LEADING_COLUMNS + Metric.values().length + ExactRule.values().length;
    if (fields.size() != expected) {
      throw new IllegalArgumentException(
          "a grid row has " + expected + " fields, this line has " + fields.size() + ": " + line);
    }
    int column = LEADING_COLUMNS;
    Map<Metric, String> metrics = new EnumMap<>(Metric.class);
    for (Metric metric : Metric.values()) {
      putUnlessEmpty(metrics, metric, fields.get(column++));
    }
    Map<ExactRule, String> breaches = new EnumMap<>(ExactRule.class);
    for (ExactRule rule : ExactRule.values()) {
      putUnlessEmpty(breaches, rule, fields.get(column++));
    }
    return new GridRow(
        fields.get(0),
        Outcome.valueOf(fields.get(1)),
        fields.get(2),
        fields.get(3),
        Double.parseDouble(fields.get(4)),
        Double.parseDouble(fields.get(5)),
        metrics,
        breaches);
  }

  private static <K> void putUnlessEmpty(Map<K, String> map, K key, String value) {
    if (!value.isEmpty()) {
      map.put(key, value);
    }
  }
}
