package com.smousseur.orbitlab.tools.missiongrid;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.tools.missiongrid.GridRow.Outcome;
import com.smousseur.orbitlab.tools.missiongrid.Metric.Range;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GridReportTest {

  private static final GridCell LEO = FlownCells.LOW_ORBIT;
  private static final GridCell GEO = FlownCells.GEOSTATIONARY;
  private static final GridCell A64 = FlownCells.cell("A64_Kourou_LEO");
  private static final GridCell VA267 =
      GridCell.realFlights().stream()
          .filter(cell -> cell.realFlight() == RealFlight.VA267)
          .findFirst()
          .orElseThrow();
  private static final GridCell CAPACITY =
      GridCell.capacities().stream()
          .filter(cell -> cell.id().startsWith("FH_"))
          .findFirst()
          .orElseThrow();

  @Test
  void aFigureOutOfItsRangeIsCountedAndShownInBold() {
    String report = render(Map.of(), flown(LEO, "13.280", Map.of()));

    assertTrue(report.contains("| Kourou | 1 |"), report);
    assertTrue(report.contains("**13,3**"), report);
    assertTrue(report.contains("| Accélération max (g) | FH | 1,0 à 6,0 | 0 / 1 |"), report);
  }

  /** Without it, a disposal that was asked for and never flown would go unnoticed. */
  @Test
  void aMetricThatIsExpectedAndMissingCountsAsOutOfItsRange() {
    GridRow whole = flown(LEO, "5.0", Map.of());
    Map<Metric, String> metrics = new EnumMap<>(whole.metrics());
    metrics.remove(Metric.LIFTOFF_MASS);

    String report = render(Map.of(), row(LEO, metrics, Map.of()));

    assertTrue(report.contains("| Kourou | 1 |"), report);
    assertTrue(report.contains("| 1349 à 1491 | 0 / 1 | absente | absente |"), report);
    assertTrue(report.contains("| FH_Kourou_LEO | **absente** |"), report);
  }

  /**
   * The base missions keep their table, which a mission without a place in it would have undone.
   */
  @Test
  void aPublishedCapacityIsListedUnderTheTableOfItsLauncher() {
    String report =
        render(Map.of(), flown(LEO, "5.0", Map.of()), flown(CAPACITY, "13.280", Map.of()));

    assertTrue(report.contains("| Kourou | 0 |"), report);
    assertTrue(report.contains("- FH_Canaveral_LEO_200km_63.8t : 1"), report);
  }

  @Test
  void aRealFlightIsSetAgainstWhatWasPublishedOfIt() {
    GridRow within = flown(VA267, "4.0", Map.of());
    Map<Metric, String> metrics = new EnumMap<>(within.metrics());
    metrics.put(Metric.CORE_ALTITUDE, "359.800");

    String report = render(Map.of(), row(VA267, metrics, Map.of()));

    assertTrue(report.contains("- A64_Kourou_LEO_VA267 : 1"), report);
    assertTrue(
        report.contains(
            "| A64_Kourou_LEO_VA267 | Altitude au largage du cœur (km) | 265 | 239 à 292"
                + " | **360** |"),
        report);
    assertTrue(
        report.contains("| A64_Kourou_LEO_VA267 | Fin des boosters (s) | 145 | 138 à 152 | 145 |"),
        report);
  }

  /** The launcher keeps the range all its missions share, and they stay counted against it. */
  @Test
  void theFiguresOfARealFlightStayOutOfThoseOfItsLauncher() {
    String report = render(Map.of(), flown(A64, "4.0", Map.of()), flown(VA267, "4.0", Map.of()));

    assertTrue(report.contains("| Fin du cœur (s) | A64 | 445 à 491 | 1 / 1 |"), report);
    assertTrue(report.contains("| Accélération max (g) | A64 | 1,0 à 4,6 | 2 / 2 |"), report);
    assertFalse(report.contains("| Altitude au largage du cœur (km) | A64 | 239"), report);
  }

  @Test
  void aGridWithoutARealFlightDoesNotSpeakOfThem() {
    assertFalse(render(Map.of(), flown(LEO, "5.0", Map.of())).contains("Vols réels"));
  }

  @Test
  void aBrokenRuleMarksTheMission() {
    assertFalse(render(Map.of(), flown(LEO, "5.0", Map.of())).contains("0 ✗ |"));
    assertTrue(
        render(Map.of(), flown(LEO, "5.0", Map.of(ExactRule.TARGET, "vole trop bas")))
            .contains("0 ✗ |"));
    assertTrue(
        render(Map.of(), flown(LEO, "5.0", Map.of(ExactRule.REPORT, "-600 s"))).contains("0 ✗ |"));
  }

  @Test
  void aRefusedMissionIsListedWithItsReason() {
    String report =
        render(Map.of(), GridRow.grounded(GEO.id(), Outcome.REFUSED, "trop lourd", "", 0.0, 0.0));

    assertTrue(report.contains("- FH_Kourou_GEO — **refusée** : trop lourd"), report);
  }

  @Test
  void theComparisonNamesWhatChangedAndCountsWhatDidNot() {
    GridRow before = flown(LEO, "13.280", Map.of());
    GridRow same = flown(GEO, "5.000", Map.of());

    String report =
        render(Map.of(before.id(), before, same.id(), same), flown(LEO, "5.900", Map.of()), same);

    assertTrue(report.contains("1 missions inchangées, 1 changées."), report);
    assertTrue(report.contains("- **FH_Kourou_LEO** : Accélération max 13.280 → 5.900"), report);
  }

  /** A flight whose every judged figure is in the middle of its range, but for its peak load. */
  private static GridRow flown(GridCell cell, String peakLoad, Map<ExactRule, String> breaches) {
    Map<Metric, String> metrics = new EnumMap<>(Metric.class);
    for (Metric metric : Metric.values()) {
      Range range = metric.rangeFor(cell);
      if (range != null) {
        metrics.put(metric, String.valueOf((range.low() + range.high()) / 2.0));
      }
    }
    metrics.put(Metric.PEAK_LOAD, peakLoad);
    return row(cell, metrics, breaches);
  }

  private static GridRow row(
      GridCell cell, Map<Metric, String> metrics, Map<ExactRule, String> breaches) {
    return new GridRow(
        cell.id(), Outcome.FLOWN, "", "2026-01-01T12:00:00.000", 0.0, 10.0, metrics, breaches);
  }

  private static String render(Map<String, GridRow> earlier, GridRow... rows) {
    Map<String, GridRow> byId = new HashMap<>();
    for (GridRow row : rows) {
      byId.put(row.id(), row);
    }
    List<GridCell> cells =
        GridCell.all().stream().filter(cell -> byId.containsKey(cell.id())).toList();
    return new GridReport(cells, byId, earlier, 1, 0.5).render();
  }
}
