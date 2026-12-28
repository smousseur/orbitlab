package com.smousseur.orbitlab.ui.mission.detail;

import static com.smousseur.orbitlab.simulation.mission.statistics.MadeUpStatistics.phase;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPhase;
import com.smousseur.orbitlab.simulation.mission.statistics.MadeUpStatistics;
import java.util.List;
import org.junit.jupiter.api.Test;

/** How a flight is laid out in lines: the disposal on one of them, and nothing lost on the way. */
class StageLineTest {

  private static final FlightPhase INSERTION = phase("Insertion", 500.0, 7_600.0, 90_000.0);
  private static final FlightPhase COAST = phase(StageNames.TERMINAL_COAST, 9_000.0, 0.0, 0.0);
  private static final FlightPhase DEORBIT_COAST = phase(StageNames.DEORBIT_COAST, 3_500.0, 0, 0);
  private static final FlightPhase DEORBIT_BURN =
      phase(StageNames.DEORBIT_BURN, 1_400.0, 54.0, 260.0);
  private static final FlightPhase REENTRY = phase(StageNames.REENTRY, 2_000.0, 0.0, 0.0);

  @Test
  void aFlightWithoutADisposalKeepsALinePerPhase() {
    assertEquals(
        List.of(
            new StageLine("Insertion", 500.0, 7_600.0, 90_000.0),
            new StageLine("Coasting", 9_000.0, 0.0, 0.0)),
        lines(INSERTION, COAST));
  }

  @Test
  void theWholeDisposalTakesOneLineAndTheFallKeepsItsOwn() {
    assertEquals(
        List.of(
            new StageLine("Insertion", 500.0, 7_600.0, 90_000.0),
            new StageLine("Coasting", 9_000.0, 0.0, 0.0),
            new StageLine("Deorbit (2 burns)", 9_800.0, 108.0, 520.0),
            new StageLine("Reentry", 2_000.0, 0.0, 0.0)),
        lines(INSERTION, COAST, DEORBIT_COAST, DEORBIT_BURN, DEORBIT_COAST, DEORBIT_BURN, REENTRY));
  }

  /** The payload can be left aloft: nothing then follows the disposal to close its line. */
  @Test
  void aDisposalThatEndsTheFlightIsShownToo() {
    assertEquals(
        List.of(
            new StageLine("Coasting", 9_000.0, 0.0, 0.0),
            new StageLine("Deorbit (1 burn)", 4_900.0, 54.0, 260.0)),
        lines(COAST, DEORBIT_COAST, DEORBIT_BURN));
  }

  private static List<StageLine> lines(FlightPhase... phases) {
    return StageLine.of(MadeUpStatistics.of(List.of(phases), 0.0, 0.0));
  }
}
