package com.smousseur.orbitlab.simulation.mission.statistics;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.List;

/**
 * Statistics made up from their phases, for the tests that show a flight and do not read one. They
 * are consistent: the burns, the masses and the duration are those of the phases.
 */
public final class MadeUpStatistics {

  private static final double DRY_STAGE = 5_000.0;
  private static final double PAYLOAD = 10_000.0;

  private MadeUpStatistics() {}

  public static FlightPhase phase(String name, double seconds, double deltaV, double propellant) {
    return new FlightPhase(name, 0.0, seconds, deltaV, propellant, 400_000.0, 7_600.0);
  }

  /**
   * A flight of one launcher stage and a payload.
   *
   * @param phases its phases
   * @param dropped the propellant that leaves with the launcher stage (kg)
   * @param aboard the propellant the payload keeps (kg)
   */
  public static FlightStatistics of(List<FlightPhase> phases, double dropped, double aboard) {
    double burnt = phases.stream().mapToDouble(FlightPhase::propellant).sum();
    double seconds = phases.stream().mapToDouble(FlightPhase::seconds).sum();
    double remaining = PAYLOAD + aboard;
    double jettisoned = DRY_STAGE + dropped;
    return new FlightStatistics(
        seconds,
        true,
        new MassBalance(burnt + jettisoned + remaining, burnt, jettisoned, remaining),
        phases,
        phases.stream().filter(phase -> phase.deltaV() > 0.0).map(MadeUpStatistics::burn).toList(),
        List.of(
            new FlightJettison(
                0.0, 0, StageRole.CORE, jettisoned, DRY_STAGE, dropped, 100_000.0, 7_000.0)),
        List.of(
            new StageTank(0, StageRole.CORE, burnt + dropped, burnt + dropped, burnt),
            new StageTank(1, StageRole.KICK, aboard, aboard, 0.0)),
        null,
        null,
        null,
        null);
  }

  private static FlightBurn burn(FlightPhase phase) {
    return new FlightBurn(
        phase.name(),
        phase.startSeconds(),
        phase.seconds(),
        0,
        StageRole.CORE,
        phase.deltaV(),
        phase.propellant(),
        1.0e6,
        1.0,
        phase.startSeconds());
  }
}
