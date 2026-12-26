package com.smousseur.orbitlab.tools.missiongrid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.smousseur.orbitlab.tools.missiongrid.GridRow.Outcome;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GridRowTest {

  @Test
  void aRowReadBackEqualsTheOneWritten() {
    GridRow row =
        new GridRow(
            "FH_Kourou_LEO",
            Outcome.FLOWN,
            "",
            "2026-01-01T12:00:00.000",
            0.4,
            25.4,
            Map.of(Metric.PEAK_LOAD, "13.280", Metric.UPPER_BURN, "19.04"),
            Map.of(ExactRule.REPORT, "+1.0 m/s, -600 s"));

    assertEquals(row, GridRow.parse(row.toCsv()));
  }

  @Test
  void aReasonWithQuotesCommasAndLinesStaysOnOneLine() {
    GridRow row = GridRow.grounded("A", Outcome.FAILED, "no \"good\",\nat all", "", 0.0, 1.0);

    String line = row.toCsv();

    assertFalse(line.contains("\n"));
    assertEquals("no \"good\", at all", GridRow.parse(line).reason());
  }

  @Test
  void aRowOfAnotherGridIsTurnedDown() {
    assertThrows(IllegalArgumentException.class, () -> GridRow.parse("\"A\",\"FLOWN\""));
  }
}
