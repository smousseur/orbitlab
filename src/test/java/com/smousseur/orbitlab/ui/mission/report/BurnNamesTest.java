package com.smousseur.orbitlab.ui.mission.report;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The name of a burn: its stage during the ascent, then its phase, numbered when it comes back. */
class BurnNamesTest {

  private final MadeUpFlight flight = new MadeUpFlight();

  @Test
  void theAscentNamesTheStageAndTheRestThePhase() {
    assertEquals(
        List.of(
            "Boosters and core",
            "Core",
            "Upper stage",
            "Parking 1",
            "Parking 2",
            "GTO injection",
            "Trim"),
        BurnNames.of(flight.statistics()));
  }

  @Test
  void aBurnThatStartsAtTheEndOfTheAscentIsNoLongerOfIt() {
    flight.burns.set(
        3, MadeUpFlight.burn("Parking", 301.0, 12.0, StageRole.UPPER, 60.0, 934_000.0, 1.1));

    assertEquals("Parking 1", BurnNames.of(flight.statistics()).get(3));
  }

  @Test
  void aFlightWithoutAnAscentNamesEveryBurnAfterItsPhase() {
    flight.ascent = null;

    assertEquals("Vertical Ascent", BurnNames.of(flight.statistics()).getFirst());
  }
}
