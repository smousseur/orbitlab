package com.smousseur.orbitlab.ui.mission.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Cell;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import com.smousseur.orbitlab.ui.mission.report.ReportPage.Tone;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** What the application says of a computed mission: the words of its report, in its own fonts. */
class MissionOutcomeTest {

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  @Test
  void theAnswerComesWithWhatWasReached() {
    assertEquals(
        List.of(
            "OBJECTIVE REACHED   399.7 x 400.3 km",
            "OBJECTIVE REACHED   35 784.8 x 35 789.4 km",
            "OBJECTIVE REACHED   perilune 100.9 km",
            "OBJECTIVE REACHED   99.7 x 100.0 km"),
        Stream.of(
                MadeUpMissions.lowOrbit(),
                MadeUpMissions.geostationary(),
                MadeUpMissions.flyby(),
                MadeUpMissions.lunarOrbit())
            .map(entry -> outcomeOf(entry).summary())
            .toList());
  }

  @Test
  void theAnswerStandsAloneWhenNothingWasMeasured() {
    assertEquals("NOT JUDGED", outcomeOf(MadeUpMissions.cutTooSoon()).summary());
    assertEquals("OBJECTIVE MISSED", outcomeOf(MadeUpMissions.lostFlyby()).summary());
  }

  @Test
  void eachCriterionIsHeldAgainstItsTarget() {
    MissionOutcome outcome = outcomeOf(MadeUpMissions.wrongInEveryWay());

    assertEquals(
        List.of("Criterion", "Flown", "Target", "Deviation", "Allowed", ""), outcome.columns());
    assertEquals(
        List.of(
            List.of("Trajectory", "stopped", "complete", "", "", "Missed"),
            List.of(
                "Lowest altitude",
                "-35 416.3 km",
                "400.0 km",
                "-35 816.3 km",
                "+/-7.5 km",
                "Missed"),
            List.of(
                "Highest altitude",
                "35 416.3 km",
                "400.0 km",
                "+35 016.3 km",
                "+/-7.5 km",
                "Missed"),
            List.of(
                "Inclination", "128.123 deg", "51.600 deg", "+76.523 deg", "+/-0.12 deg", "Missed"),
            List.of("RAAN", "359.99 deg", "120.00 deg", "-120.01 deg", "", "Shown only"),
            List.of("End altitude", "35 416.3 km", "< 100.0 km", "", "", "Missed")),
        outcome.criteria().stream()
            .map(row -> row.cells().stream().map(Cell::text).toList())
            .toList());
    assertEquals(Tone.BAD, outcome.criteria().getFirst().cells().getLast().tone());
  }

  @Test
  void theMainFiguresAreThoseOfTheReport() {
    assertEquals(
        List.of(
            new Tile("TOTAL DV", "10 095", "m/s", null),
            new Tile("ORBIT REACHED", "T+1d 09h 20m", null, null),
            new Tile("UPPER STAGE LEFT", "10.0", "t", "9.3 % of its load"),
            new Tile("PAYLOAD LEFT", "56", "kg", "of 1.3 t")),
        outcomeOf(MadeUpMissions.geostationary()).figures());
  }

  /** A flyby reaches a height at one instant: both are given, as in the report. */
  @Test
  void aFlybyGivesItsPeriluneAndItsDate() {
    assertEquals(
        new Tile("PERILUNE", "100.9", "km", "at T+3d 22h 03m"),
        outcomeOf(MadeUpMissions.flyby()).figures().get(1));
  }

  static List<MissionEntry> everyMission() {
    return List.of(
        MadeUpMissions.lowOrbit(),
        MadeUpMissions.geostationary(),
        MadeUpMissions.flyby(),
        MadeUpMissions.lunarOrbit(),
        MadeUpMissions.cutTooSoon(),
        MadeUpMissions.lostFlyby(),
        MadeUpMissions.wrongInEveryWay());
  }

  /** A character the bitmap fonts lack is left out of the text without a word. */
  @ParameterizedTest
  @MethodSource("everyMission")
  void everyCharacterIsOneTheFontsHave(MissionEntry entry) {
    MissionOutcome outcome = outcomeOf(entry);
    Stream<String> texts =
        Stream.of(
                Stream.of(outcome.summary(), outcome.verdict().text()),
                outcome.verdict().reasons().stream(),
                outcome.columns().stream(),
                outcome.criteria().stream().flatMap(row -> row.cells().stream().map(Cell::text)),
                outcome.figures().stream()
                    .flatMap(
                        tile ->
                            Stream.of(tile.label(), tile.value(), tile.unit(), tile.note())
                                .filter(Objects::nonNull)))
            .flatMap(text -> text);

    texts.forEach(
        text -> assertTrue(text.chars().allMatch(c -> c >= ' ' && c <= '~'), "not drawn: " + text));
  }

  @Test
  void thereIsNothingToSayWithoutAFlightToJudge() {
    assertTrue(MissionOutcome.of(MadeUpMissions.unreadable()).isEmpty());

    MissionEntry computedAgain = MadeUpMissions.lowOrbit();
    computedAgain.mission().setStatus(MissionStatus.COMPUTING);
    assertTrue(MissionOutcome.of(computedAgain).isEmpty());
  }

  private static MissionOutcome outcomeOf(MissionEntry entry) {
    return MissionOutcome.of(entry).orElseThrow();
  }
}
