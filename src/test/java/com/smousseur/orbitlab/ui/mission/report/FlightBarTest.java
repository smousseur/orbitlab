package com.smousseur.orbitlab.ui.mission.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Card;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Colour;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Flight;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The bar that cuts the flight into its phases, on the overview. */
class FlightBarTest {

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  @Test
  void eachPhaseHasItsCardWhichOpensItsTab() {
    Flight bar = barOf(new MadeUpFlight(), MadeUpFlight.geostationary("GEO-001"));

    assertEquals(
        List.of(
            new Card("Ascent", "5:01 \u00b7 3 burns", Colour.WHITE, "ascent"),
            new Card("Parking & injection", "2:26:39 \u00b7 3 burns", Colour.AMBER, "parking"),
            new Card("Circularization", "1d 06h 48m \u00b7 1 burn", Colour.PINK, "circularization"),
            new Card("On orbit", "2d 23h 49m \u00b7 no burn", Colour.BLUE, null)),
        bar.cards());
    assertEquals("Widths are not to scale: the ascent is 0.08 % of the flight.", bar.note());
  }

  @Test
  void aFlightThatStopsBeforeTheMoonOpensNoTabForIt() {
    MadeUpFlight flight = MadeUpFlight.flybyFlight();
    flight.flightSeconds = 172_800.0;
    flight.nearTheMoon = null;
    flight.approach = null;

    assertEquals(
        new Card("Towards the Moon", "1d 22h 48m \u00b7 no burn", Colour.BLUE, null),
        barOf(flight, MadeUpFlight.flyby()).cards().getLast());
  }

  /** A single card would tell nothing that the page does not say already. */
  @Test
  void aFlightThatNeverLeavesItsAscentHasNoBar() {
    MadeUpFlight flight = new MadeUpFlight();
    flight.ascent = null;

    ReportPage page = flight.page();

    assertFalse(
        page.tabs().getFirst().rows().stream()
            .flatMap(List::stream)
            .anyMatch(Flight.class::isInstance));
  }

  private static Flight barOf(MadeUpFlight flight, MissionSpec spec) {
    return flight.page(spec).tabs().getFirst().rows().stream()
        .flatMap(List::stream)
        .filter(Flight.class::isInstance)
        .map(Flight.class::cast)
        .findFirst()
        .orElseThrow();
  }
}
