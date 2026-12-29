package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.ui.mission.report.FlightLegs.Kind;
import com.smousseur.orbitlab.ui.mission.report.FlightLegs.Leg;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Card;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Flight;

/** Cuts the flight into its phases, which each lead to their tab. */
final class FlightBar {

  private FlightBar() {}

  /**
   * Lays the phases of a flight side by side.
   *
   * @param flight the flight, whose ascent is known
   * @param legs its phases
   * @return the bar
   */
  static Flight of(FlightStatistics flight, FlightLegs legs) {
    double share = 100.0 * flight.ascent().endSeconds() / flight.flightSeconds();
    return new Flight(
        "Flight",
        legs.legs().stream().map(FlightBar::cardOf).toList(),
        "Widths are not to scale: the ascent is "
            + ReportText.number(share, 2)
            + " % of the flight.");
  }

  private static Card cardOf(Leg leg) {
    Kind kind = leg.kind();
    return new Card(
        kind.title(),
        ReportText.duration(leg.seconds()) + " \u00b7 " + ReportText.burns(leg.burns().size()),
        kind.colour(),
        leg.hasTab() ? kind.tab() : null);
  }
}
