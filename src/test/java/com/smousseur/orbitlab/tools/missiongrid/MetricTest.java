package com.smousseur.orbitlab.tools.missiongrid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.tools.missiongrid.Metric.Range;
import org.junit.jupiter.api.Test;

class MetricTest {

  /** 2 455 m/s and 1 491 m/s are what the two burns take from a parking orbit at 200 km. */
  @Test
  void theGeostationaryRangesEndOnTheBurnsFromTheLowestParkingOrbit() {
    assertEquals(2_455.0, GeostationaryTransfer.injection().high(), 1.0);
    assertEquals(1_491.0, GeostationaryTransfer.circularization(5.236).high() / 1.02, 1.0);
  }

  @Test
  void theCircularizationCostsMoreFromAHigherLatitude() {
    assertTrue(
        GeostationaryTransfer.circularization(45.965).low()
            > GeostationaryTransfer.circularization(5.236).high());
  }

  @Test
  void aMetricIsOnlyJudgedOnTheMissionsItMeansSomethingFor() {
    assertNotNull(Metric.GTO_INJECTION.rangeFor(FlownCells.GEOSTATIONARY));
    assertNull(Metric.GTO_INJECTION.rangeFor(FlownCells.LOW_ORBIT));
    assertNotNull(Metric.LUNAR_INJECTION.rangeFor(FlownCells.FLYBY));
    assertNull(Metric.LUNAR_INSERTION.rangeFor(FlownCells.FLYBY));
  }

  /**
   * What is left at the published load could have been payload: up to a tenth of that load it is
   * the fairing and the disposal the model leaves out, beyond it the launcher is too strong.
   */
  @Test
  void thePropellantLeftIsJudgedOnlyAtAPublishedCapacity() {
    for (GridCell cell : GridCell.capacities()) {
      Range range = Metric.UPPER_LEFT_MASS.rangeFor(cell);
      assertEquals(0.0, range.low(), cell.id());
      assertEquals(cell.payloadKg() / 10.0, range.high(), 1.0e-9, cell.id());
    }
    assertNull(Metric.UPPER_LEFT_MASS.rangeFor(FlownCells.LOW_ORBIT));
  }

  /** Five percent on an instant, ten on an altitude. */
  @Test
  void aRealFlightIsJudgedOnWhatWasPublishedOfIt() {
    GridCell ariane = realFlight(RealFlight.VA267);
    assertRange(137.75, 152.25, Metric.BOOSTER_CUTOFF.rangeFor(ariane));
    assertRange(78.3, 95.7, Metric.BOOSTER_ALTITUDE.rangeFor(ariane));
    assertRange(434.15, 479.85, Metric.CORE_CUTOFF.rangeFor(ariane));
    assertRange(238.5, 291.5, Metric.CORE_ALTITUDE.rangeFor(ariane));

    GridCell falcon = realFlight(RealFlight.EUROPA_CLIPPER);
    assertRange(173.85, 192.15, Metric.BOOSTER_CUTOFF.rangeFor(falcon));
    assertRange(229.9, 254.1, Metric.CORE_CUTOFF.rangeFor(falcon));
    assertNull(Metric.BOOSTER_ALTITUDE.rangeFor(falcon));
    assertNull(Metric.CORE_ALTITUDE.rangeFor(falcon));
  }

  @Test
  void aRealFlightIsJudgedLikeTheOthersOnWhatWasNotPublishedOfIt() {
    assertEquals(
        Metric.PEAK_LOAD.rangeFor(FlownCells.cell("A64_Kourou_LEO")),
        Metric.PEAK_LOAD.rangeFor(realFlight(RealFlight.VA267)));
    assertEquals(
        Metric.PEAK_PRESSURE_TIME.rangeFor(FlownCells.LOW_ORBIT),
        Metric.PEAK_PRESSURE_TIME.rangeFor(realFlight(RealFlight.EUROPA_CLIPPER)));
  }

  /** The altitudes of one flight say nothing of a mission that goes elsewhere. */
  @Test
  void whatWasPublishedOfARealFlightJudgesThatFlightAlone() {
    for (GridCell cell : GridCell.all()) {
      if (!cell.isRealFlight()) {
        assertNull(Metric.BOOSTER_ALTITUDE.rangeFor(cell), cell.id());
        assertNull(Metric.CORE_ALTITUDE.rangeFor(cell), cell.id());
        String base = cell.launcher() + "_Kourou_LEO";
        assertEquals(
            Metric.CORE_CUTOFF.rangeFor(FlownCells.cell(base)),
            Metric.CORE_CUTOFF.rangeFor(cell),
            cell.id());
      }
    }
  }

  /** The table of losses is that of launchers whose upper stage is far stronger for its load. */
  @Test
  void theAscentLossesAreJudgedOnFalconHeavyAlone() {
    assertNotNull(Metric.ASCENT_LOSS.rangeFor(FlownCells.LOW_ORBIT));
    assertNull(Metric.ASCENT_LOSS.rangeFor(FlownCells.cell("A64_Kourou_LEO")));
  }

  @Test
  void theSoundBarrierIsShownAndNotJudged() {
    for (GridCell cell : GridCell.all()) {
      assertNull(Metric.SOUND_BARRIER.rangeFor(cell), cell.id());
    }
  }

  @Test
  void everyRangeIsOrderedAndNamesItsSource() {
    for (GridCell cell : GridCell.all()) {
      for (Metric metric : Metric.values()) {
        Range range = metric.rangeFor(cell);
        if (range != null) {
          assertTrue(range.low() < range.high(), metric + " on " + cell.id());
          assertTrue(!range.source().isBlank(), metric + " on " + cell.id());
        }
      }
    }
  }

  @Test
  void aFlightWithoutAscentReadsNoAscentFigure() {
    assertTrue(
        Double.isNaN(Metric.ASCENT_LOSS.read(new FlownCells().on(FlownCells.LOW_ORBIT).flight())));
  }

  private static GridCell realFlight(RealFlight flight) {
    return GridCell.realFlights().stream()
        .filter(cell -> cell.realFlight() == flight)
        .findFirst()
        .orElseThrow();
  }

  private static void assertRange(double low, double high, Range range) {
    assertEquals(low, range.low(), 1.0e-9);
    assertEquals(high, range.high(), 1.0e-9);
  }
}
