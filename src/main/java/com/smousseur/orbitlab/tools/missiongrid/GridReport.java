package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.tools.missiongrid.GridCell.Launcher;
import com.smousseur.orbitlab.tools.missiongrid.GridCell.Site;
import com.smousseur.orbitlab.tools.missiongrid.GridRow.Outcome;
import com.smousseur.orbitlab.tools.missiongrid.Metric.Range;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The Markdown tables of a grid. They go from the whole to the detail: the outcome of every
 * mission, what was refused or failed, the exact rules, the metrics over the grid, then each
 * mission.
 */
final class GridReport {

  /** The figures shown mission by mission; the CSV holds the others. */
  private static final List<Metric> SHOWN_PER_MISSION =
      List.of(
          Metric.LIFTOFF_MASS,
          Metric.PEAK_PRESSURE,
          Metric.PEAK_LOAD,
          Metric.UPPER_PEAK_LOAD,
          Metric.CORE_CUTOFF,
          Metric.UPPER_BURN,
          Metric.UPPER_FILL,
          Metric.UPPER_LEFT,
          Metric.ASCENT_LOSS,
          Metric.ASCENT_END,
          Metric.LOWEST_HEIGHT,
          Metric.HIGHEST_HEIGHT);

  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("dd/MM/yyyy à HH:mm", Locale.FRANCE);

  /**
   * Heights of orbits asked for at different altitudes: their extremes over the grid say nothing.
   */
  private static final Set<Metric> ONLY_PER_MISSION =
      EnumSet.of(Metric.LOWEST_HEIGHT, Metric.HIGHEST_HEIGHT);

  private final List<GridCell> cells;
  private final Map<String, GridRow> rows;
  private final Map<String, GridRow> earlier;
  private final int jobs;
  private final double minutes;
  private final List<String> lines = new ArrayList<>();

  /**
   * Prepares a report.
   *
   * @param cells the missions of the grid, in the order they are shown
   * @param rows what became of each, by id
   * @param earlier the rows of the grid to compare with, by id; empty for none
   * @param jobs how many processes flew it
   * @param minutes how long it took
   */
  GridReport(
      List<GridCell> cells,
      Map<String, GridRow> rows,
      Map<String, GridRow> earlier,
      int jobs,
      double minutes) {
    this.cells = cells;
    this.rows = rows;
    this.earlier = earlier;
    this.jobs = jobs;
    this.minutes = minutes;
  }

  String render() {
    line("# Grille de missions");
    line("");
    line(
        "Volée le %s : %d missions en %.1f min, %d processus, %d volées, %d refusées, %d en échec.",
        DAY.format(LocalDateTime.now()),
        cells.size(),
        minutes,
        jobs,
        count(Outcome.FLOWN),
        count(Outcome.REFUSED),
        count(Outcome.FAILED));
    if (!earlier.isEmpty()) {
      changes();
    }
    outcomes();
    grounded();
    rules();
    realFlights();
    metrics();
    missions();
    return String.join("\n", lines) + '\n';
  }

  private void changes() {
    section("Ce qui a changé");
    int identical = 0;
    List<String> changed = new ArrayList<>();
    for (GridCell cell : cells) {
      GridRow before = earlier.get(cell.id());
      if (before == null) {
        continue;
      }
      List<String> moves = movesOf(before, rows.get(cell.id()));
      if (moves.isEmpty()) {
        identical++;
      } else {
        changed.add("- **" + cell.id() + "** : " + String.join(" ; ", moves));
      }
    }
    line("%d missions inchangées, %d changées.", identical, changed.size());
    line("");
    changed.forEach(change -> line("%s", change));
  }

  private static List<String> movesOf(GridRow before, GridRow after) {
    List<String> moves = new ArrayList<>();
    if (before.outcome() != after.outcome() || !before.reason().equals(after.reason())) {
      moves.add(before.outcome().label() + " → " + after.outcome().label() + " " + after.reason());
    }
    if (!before.launchDate().equals(after.launchDate())) {
      moves.add("date " + before.launchDate() + " → " + after.launchDate());
    }
    for (Metric metric : Metric.values()) {
      String old = before.metrics().getOrDefault(metric, "–");
      String now = after.metrics().getOrDefault(metric, "–");
      if (!old.equals(now)) {
        moves.add(metric.label() + " " + old + " → " + now);
      }
    }
    for (ExactRule rule : ExactRule.values()) {
      String old = before.breaches().getOrDefault(rule, "respectée");
      String now = after.breaches().getOrDefault(rule, "respectée");
      if (!old.equals(now)) {
        moves.add("règle « " + rule.statement() + " » " + old + " → " + now);
      }
    }
    return moves;
  }

  /**
   * One table per launcher, sites by mission types, for the missions of the base grid; the others
   * have no place in it and are listed below.
   */
  private void outcomes() {
    section("Issues");
    line("Le nombre est celui des métriques hors de leur plage.");
    line("✗ : une règle exacte n'est pas respectée.");
    for (Launcher launcher : Launcher.values()) {
      Map<String, String> verdicts = new LinkedHashMap<>();
      for (GridCell cell : cells) {
        if (cell.launcher() == launcher) {
          verdicts.put(cell.id(), verdict(cell));
        }
      }
      if (verdicts.isEmpty()) {
        continue;
      }
      line("");
      line("### %s", launcher.name());
      line("");
      if (verdicts.keySet().stream().anyMatch(GridReport::isBase)) {
        outcomeMatrix(launcher, verdicts);
        line("");
      }
      verdicts.forEach(
          (id, verdict) -> {
            if (!isBase(id)) {
              line("- %s : %s", id, verdict);
            }
          });
    }
  }

  private static boolean isBase(String id) {
    return GridCell.base().stream().anyMatch(cell -> cell.id().equals(id));
  }

  private void outcomeMatrix(Launcher launcher, Map<String, String> verdicts) {
    List<String> titles = Arrays.stream(MissionProfile.values()).map(Enum::name).toList();
    line("| Site | %s |", String.join(" | ", titles));
    line("|---|%s", "---|".repeat(titles.size()));
    for (Site site : Site.values()) {
      String shown =
          titles.stream()
              .map(title -> launcher.name() + "_" + site.label() + "_" + title)
              .map(id -> verdicts.getOrDefault(id, ""))
              .collect(Collectors.joining(" | "));
      line("| %s | %s |", site.label(), shown);
    }
  }

  private String verdict(GridCell cell) {
    GridRow row = rows.get(cell.id());
    if (row.outcome() != Outcome.FLOWN) {
      return row.outcome().label();
    }
    long outside = Arrays.stream(Metric.values()).filter(metric -> isOutside(metric, cell)).count();
    return outside + (row.breaches().isEmpty() ? "" : " ✗");
  }

  private void grounded() {
    Map<String, List<String>> reasons = new LinkedHashMap<>();
    for (GridCell cell : cells) {
      GridRow row = rows.get(cell.id());
      if (row.outcome() != Outcome.FLOWN) {
        reasons
            .computeIfAbsent(
                "**" + row.outcome().label() + "** : " + row.reason(), key -> new ArrayList<>())
            .add(cell.id());
      }
    }
    if (reasons.isEmpty()) {
      return;
    }
    section("Refusées et en échec");
    reasons.forEach((reason, ids) -> line("- %s — %s", String.join(", ", ids), reason));
  }

  private void rules() {
    section("Règles exactes");
    line("| Règle | Tolérance | Respectée |");
    line("|---|---|---:|");
    long flown = count(Outcome.FLOWN);
    for (ExactRule rule : ExactRule.values()) {
      line(
          "| %s | %s | %d / %d |",
          rule.statement(), rule.tolerance(), flown - breaking(rule).size(), flown);
    }
    for (ExactRule rule : ExactRule.values()) {
      List<GridRow> breaking = breaking(rule);
      if (!breaking.isEmpty()) {
        line("");
        line("**%s** — non respectée :", rule.statement());
        line("");
        breaking.forEach(row -> line("- %s : %s", row.id(), row.breaches().get(rule)));
      }
    }
  }

  private List<GridRow> breaking(ExactRule rule) {
    return cells.stream()
        .map(cell -> rows.get(cell.id()))
        .filter(row -> row.breaches().containsKey(rule))
        .toList();
  }

  private void realFlights() {
    List<GridCell> flown =
        cells.stream()
            .filter(GridCell::isRealFlight)
            .filter(cell -> rows.get(cell.id()).outcome() == Outcome.FLOWN)
            .toList();
    if (flown.isEmpty()) {
      return;
    }
    section("Vols réels");
    line("| Mission | Chiffre | Publié | Plage | Volé | Source |");
    line("|---|---|---:|---|---:|---|");
    for (GridCell cell : flown) {
      for (RealFlight.Published published : cell.realFlight().figures()) {
        Metric metric = published.metric();
        Range range = metric.rangeFor(cell);
        line(
            "| %s | %s | %s | %s | %s | %s |",
            cell.id(),
            title(metric),
            number(metric, published.value()),
            rangeText(metric, range),
            figure(metric, cell, rows.get(cell.id())),
            range.source());
      }
    }
  }

  private void metrics() {
    section("Métriques");
    line("| Métrique | Lanceur | Plage | Dans la plage | Plus bas | Plus haut | Source |");
    line("|---|---|---|---:|---|---|---|");
    for (Metric metric : EnumSet.complementOf(EnumSet.copyOf(ONLY_PER_MISSION))) {
      for (Launcher launcher : Launcher.values()) {
        metricLine(metric, launcher);
      }
    }
  }

  /**
   * One metric over the missions of a launcher. A real flight judged on a figure of its own is left
   * out of it: the others do not share its range.
   */
  private void metricLine(Metric metric, Launcher launcher) {
    List<GridCell> flown =
        cells.stream()
            .filter(cell -> cell.launcher() == launcher)
            .filter(cell -> metric.publishedRange(cell) == null)
            .filter(cell -> rows.get(cell.id()).outcome() == Outcome.FLOWN)
            .toList();
    List<GridCell> judged = flown.stream().filter(cell -> metric.rangeFor(cell) != null).toList();
    // Missions of another type may fly a phase of the same name towards another orbit.
    List<GridCell> candidates = judged.isEmpty() ? flown : judged;
    List<GridCell> measured =
        candidates.stream()
            .filter(cell -> !Double.isNaN(rows.get(cell.id()).value(metric)))
            .toList();
    if (judged.isEmpty() && measured.isEmpty()) {
      return;
    }
    Comparator<GridCell> byValue =
        Comparator.comparingDouble(cell -> rows.get(cell.id()).value(metric));
    long inside = judged.stream().filter(cell -> !isOutside(metric, cell)).count();
    line(
        "| %s | %s | %s | %s | %s | %s | %s |",
        title(metric),
        launcher.name(),
        judged.isEmpty() ? "–" : rangeText(metric, judged),
        judged.isEmpty() ? "–" : inside + " / " + judged.size(),
        measured.stream().min(byValue).map(cell -> extreme(metric, cell)).orElse("absente"),
        measured.stream().max(byValue).map(cell -> extreme(metric, cell)).orElse("absente"),
        judged.isEmpty() ? "–" : metric.rangeFor(judged.getFirst()).source());
  }

  /** The range of a metric, or that it depends on the mission when they do not share one. */
  private static String rangeText(Metric metric, List<GridCell> judged) {
    List<Range> ranges = judged.stream().map(metric::rangeFor).distinct().toList();
    if (ranges.size() > 1) {
      return "selon la mission";
    }
    return rangeText(metric, ranges.getFirst());
  }

  private static String rangeText(Metric metric, Range range) {
    return number(metric, range.low()) + " à " + number(metric, range.high());
  }

  private static String title(Metric metric) {
    return metric.label() + (metric.unit().isEmpty() ? "" : " (" + metric.unit() + ")");
  }

  private String extreme(Metric metric, GridCell cell) {
    String shortId = cell.id().substring(cell.launcher().name().length() + 1);
    return number(metric, rows.get(cell.id()).value(metric)) + " (" + shortId + ")";
  }

  private void missions() {
    section("Par mission");
    line("En gras : hors plage. Les autres chiffres sont dans `grid.csv`.");
    line("");
    line(
        "| Mission | %s | Calcul (s) |",
        SHOWN_PER_MISSION.stream()
            .map(metric -> metric.label() + (metric.unit().isEmpty() ? "" : ", " + metric.unit()))
            .collect(Collectors.joining(" | ")));
    line("|---|%s---:|", "---:|".repeat(SHOWN_PER_MISSION.size()));
    for (GridCell cell : cells) {
      GridRow row = rows.get(cell.id());
      if (row.outcome() == Outcome.FLOWN) {
        line(
            "| %s | %s | %.0f |",
            cell.id(),
            SHOWN_PER_MISSION.stream()
                .map(metric -> figure(metric, cell, row))
                .collect(Collectors.joining(" | ")),
            row.searchSeconds() + row.computeSeconds());
      }
    }
  }

  private String figure(Metric metric, GridCell cell, GridRow row) {
    double value = row.value(metric);
    if (Double.isNaN(value)) {
      return metric.rangeFor(cell) == null ? "–" : "**absente**";
    }
    return isOutside(metric, cell) ? "**" + number(metric, value) + "**" : number(metric, value);
  }

  /** Whether a metric is out of its range; one that is expected and missing counts as out. */
  private boolean isOutside(Metric metric, GridCell cell) {
    double value = rows.get(cell.id()).value(metric);
    Range range = metric.rangeFor(cell);
    return range != null && !range.contains(value);
  }

  private long count(Outcome outcome) {
    return cells.stream().filter(cell -> rows.get(cell.id()).outcome() == outcome).count();
  }

  private static String number(Metric metric, double value) {
    return String.format(Locale.FRANCE, "%." + metric.decimals() + "f", value);
  }

  private void section(String title) {
    line("");
    line("## %s", title);
    line("");
  }

  private void line(String format, Object... figures) {
    lines.add(String.format(Locale.FRANCE, format, figures));
  }
}
