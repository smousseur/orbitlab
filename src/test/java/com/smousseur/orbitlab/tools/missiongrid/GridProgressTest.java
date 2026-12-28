package com.smousseur.orbitlab.tools.missiongrid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.smousseur.orbitlab.tools.missiongrid.GridRow.Outcome;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GridProgressTest {

  private static final Instant START = Instant.parse("2026-01-01T12:00:00Z");
  private static final GridCell LEO = FlownCells.cell("FH_Kourou_LEO");
  private static final GridCell OTHER_LEO = FlownCells.cell("A64_Kourou_LEO");
  private static final GridCell GEO = FlownCells.cell("FH_Kourou_GEO");
  private static final GridCell OTHER_GEO = FlownCells.cell("A64_Kourou_GEO");

  @Test
  void nothingIsEstimatedBeforeAMissionHasFlown() {
    GridProgress progress = new GridProgress(List.of(LEO, GEO), 1, Map.of(), START);
    progress.started(LEO, START);

    assertNull(progress.remaining(at(5)));
  }

  @Test
  void aMissionIsExpectedToLastAsLongAsThoseOfItsType() {
    GridProgress progress =
        new GridProgress(List.of(LEO, GEO, OTHER_LEO, OTHER_GEO), 1, Map.of(), START);
    fly(progress, LEO, 0, 10);
    fly(progress, GEO, 10, 40);

    assertEquals(Duration.ofSeconds(10 + 30), progress.remaining(at(40)));
  }

  @Test
  void aTypeNotFlownYetIsExpectedToLastTheMeanOfTheOthers() {
    GridProgress progress = new GridProgress(List.of(LEO, GEO), 1, Map.of(), START);
    fly(progress, LEO, 0, 10);

    assertEquals(Duration.ofSeconds(10), progress.remaining(at(10)));
  }

  /** One launcher takes several times longer to compute than the other on the same type. */
  @Test
  void aMissionIsExpectedToLastAsLongAsThoseOfItsLauncherWhenOneHasFlown() {
    GridCell elsewhere = FlownCells.cell("A64_Baikonur_LEO");
    GridProgress progress =
        new GridProgress(List.of(LEO, OTHER_LEO, elsewhere), 1, Map.of(), START);
    fly(progress, LEO, 0, 10);
    fly(progress, OTHER_LEO, 10, 60);

    assertEquals(Duration.ofSeconds(50), progress.remaining(at(60)));
  }

  @Test
  void anEarlierGridGivesTheEstimateBeforeTheFirstMissionLands() {
    Map<String, Duration> known =
        Map.of(LEO.id(), Duration.ofSeconds(10), GEO.id(), Duration.ofSeconds(30));
    GridProgress progress = new GridProgress(List.of(LEO, GEO), 1, known, START);
    progress.started(LEO, START);

    assertEquals(Duration.ofSeconds(5 + 30), progress.remaining(at(5)));
  }

  /** Only the launcher that got slower is expected to stay so. */
  @Test
  void theEarlierGridIsCorrectedByThePaceOfEachLauncher() {
    Map<String, Duration> known =
        Map.of(
            LEO.id(), Duration.ofSeconds(10),
            OTHER_LEO.id(), Duration.ofSeconds(50),
            GEO.id(), Duration.ofSeconds(30),
            OTHER_GEO.id(), Duration.ofSeconds(20));
    GridProgress progress =
        new GridProgress(List.of(LEO, OTHER_LEO, GEO, OTHER_GEO), 1, known, START);
    fly(progress, LEO, 0, 30);
    fly(progress, OTHER_LEO, 30, 80);

    assertEquals(Duration.ofSeconds(3 * 30 + 20), progress.remaining(at(80)));
  }

  @Test
  void aLauncherNotFlownYetIsExpectedToKeepThePaceOfTheOther() {
    Map<String, Duration> known =
        Map.of(LEO.id(), Duration.ofSeconds(10), OTHER_GEO.id(), Duration.ofSeconds(20));
    GridProgress progress = new GridProgress(List.of(LEO, OTHER_GEO), 1, known, START);
    fly(progress, LEO, 0, 20);

    assertEquals(Duration.ofSeconds(40), progress.remaining(at(20)));
  }

  /** A mission that never lands would otherwise leave the estimate as it was. */
  @Test
  void aMissionThatOverrunsDelaysTheOthersBeforeItLands() {
    Map<String, Duration> known =
        Map.of(LEO.id(), Duration.ofSeconds(10), GEO.id(), Duration.ofSeconds(30));
    GridProgress progress = new GridProgress(List.of(LEO, GEO), 1, known, START);
    progress.started(LEO, START);

    assertEquals(Duration.ofSeconds(4 * 30), progress.remaining(at(40)));
  }

  @Test
  void theWorkIsSharedBetweenTheProcessesButAMissionIsNot() {
    GridProgress progress = new GridProgress(List.of(LEO, OTHER_LEO), 2, Map.of(), START);
    fly(progress, LEO, 0, 10);
    progress.started(OTHER_LEO, at(10));

    assertEquals(Duration.ofSeconds(6), progress.remaining(at(14)));
  }

  @Test
  void aRefusalDoesNotShortenTheEstimate() {
    GridProgress progress = new GridProgress(List.of(LEO, GEO, OTHER_GEO), 1, Map.of(), START);
    fly(progress, LEO, 0, 10);
    progress.started(GEO, at(10));
    progress.finished(GEO, Outcome.REFUSED, at(10));

    assertEquals(Duration.ofSeconds(10), progress.remaining(at(10)));
  }

  @Test
  void theLineTellsWhereTheGridStandsAndWhenItEnds() {
    GridProgress progress = new GridProgress(List.of(LEO, OTHER_LEO, GEO), 1, Map.of(), START);
    fly(progress, LEO, 0, 90);
    progress.started(OTHER_LEO, at(90));

    assertEquals(
        "1/3 (33 %) | volées 1, refusées 0, échecs 0 | écoulé 1 min 30 s, "
            + "reste ~3 min 00 s, fin vers 12:04 | en cours : A64_Kourou_LEO",
        progress.line(at(90), ZoneOffset.UTC));
  }

  private static void fly(GridProgress progress, GridCell cell, int from, int to) {
    progress.started(cell, at(from));
    progress.finished(cell, Outcome.FLOWN, at(to));
  }

  private static Instant at(int seconds) {
    return START.plusSeconds(seconds);
  }
}
