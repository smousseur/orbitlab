package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.ui.mission.report.ReportPage.Tab;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Composes the page of a flight: its header, then the tabs it has something to say in. */
final class FlightReport {

  private static final DateTimeFormatter LOCAL_DATE =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  private FlightReport() {}

  /**
   * Composes a page, dated on the clock of the computer.
   *
   * @param figures what the report says
   * @return its page
   */
  static ReportPage of(ReportFigures figures) {
    return of(figures, ZoneId.systemDefault());
  }

  static ReportPage of(ReportFigures figures, ZoneId zone) {
    MissionSpec spec = figures.spec();
    List<Tab> tabs = new ArrayList<>();
    FlightLegs legs = FlightLegs.of(figures);
    tabs.add(OverviewTab.of(figures, legs));
    legs.legs().stream()
        .filter(FlightLegs.Leg::hasTab)
        .map(leg -> tabOf(new Phase(figures, legs, leg)))
        .forEach(tabs::add);
    tabs.add(FiguresTab.of(figures));
    return new ReportPage(
        spec.name(),
        MissionProfile.of(spec).iconPath(),
        spec.configuration().launcher().displayName()
            + " from "
            + (spec.hasSiteName() ? spec.siteName() : coordinatesOf(spec))
            + ", lift-off "
            + liftoffOf(figures),
        "Computed " + LOCAL_DATE.format(figures.computedAt().atZone(zone)),
        VerdictText.of(figures.verdict(), spec.type()),
        tabs);
  }

  private static Tab tabOf(Phase phase) {
    return switch (phase.leg().kind()) {
      case ASCENT -> AscentTab.of(phase);
      case TRANSFER -> TransferTab.of(phase);
      case PARKING -> ParkingTab.of(phase);
      case CIRCULARIZATION -> CircularizationTab.of(phase);
      case MOON -> MoonTab.of(phase);
      case DEORBIT -> DeorbitTab.of(phase);
      case ON_ORBIT, TOWARDS_THE_MOON, COASTING ->
          throw new IllegalArgumentException(phase.leg().kind() + " has no tab");
    };
  }

  static String coordinatesOf(MissionSpec spec) {
    return ReportText.coordinates(spec.latitude(), spec.longitude());
  }

  static String liftoffOf(ReportFigures figures) {
    return TimeConverter.formatDate(figures.liftoff()) + " UTC";
  }
}
