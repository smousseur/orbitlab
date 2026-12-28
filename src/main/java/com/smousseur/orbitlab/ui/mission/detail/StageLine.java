package com.smousseur.orbitlab.ui.mission.detail;

import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPhase;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * One line of the stage table: a phase as it was flown, or the whole disposal.
 *
 * <p><b>Why the disposal is one line.</b> It is flown as a coast and a burn per pass at the apogee,
 * so its length follows the payload and the altitude: three passes from 550 km, eight from 1 800
 * km, which makes 17 to 27 phases where the window holds 14. The fall to the ground keeps a line of
 * its own.
 *
 * <p>Nothing is lost in the folding: the lines add up to the flight, in time, in velocity and in
 * propellant.
 *
 * @param name what the line is about
 * @param seconds how long it lasts (s)
 * @param deltaV the velocity its burns deliver (m/s)
 * @param propellant the propellant its burns consume (kg)
 */
public record StageLine(String name, double seconds, double deltaV, double propellant) {

  public StageLine {
    Objects.requireNonNull(name, "name");
  }

  /**
   * The lines a flight is shown in.
   *
   * @param flight the flight
   * @return its lines, in flight order
   */
  public static List<StageLine> of(FlightStatistics flight) {
    List<StageLine> lines = new ArrayList<>();
    List<FlightPhase> disposal = new ArrayList<>();
    for (FlightPhase phase : flight.phases()) {
      if (isDisposal(phase)) {
        disposal.add(phase);
      } else {
        fold(disposal, lines);
        lines.add(sum(phase.name(), List.of(phase)));
      }
    }
    fold(disposal, lines);
    return List.copyOf(lines);
  }

  private static boolean isDisposal(FlightPhase phase) {
    return StageNames.DEORBIT_COAST.equals(phase.name())
        || StageNames.DEORBIT_BURN.equals(phase.name());
  }

  private static void fold(List<FlightPhase> disposal, List<StageLine> lines) {
    if (disposal.isEmpty()) {
      return;
    }
    long burns =
        disposal.stream().filter(phase -> StageNames.DEORBIT_BURN.equals(phase.name())).count();
    lines.add(sum("Deorbit (" + burns + (burns == 1 ? " burn)" : " burns)"), disposal));
    disposal.clear();
  }

  private static StageLine sum(String name, List<FlightPhase> phases) {
    return new StageLine(
        name,
        phases.stream().mapToDouble(FlightPhase::seconds).sum(),
        phases.stream().mapToDouble(FlightPhase::deltaV).sum(),
        phases.stream().mapToDouble(FlightPhase::propellant).sum());
  }
}
