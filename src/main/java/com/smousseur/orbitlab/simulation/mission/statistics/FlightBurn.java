package com.smousseur.orbitlab.simulation.mission.statistics;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.Objects;

/**
 * One burn of a flight, with the figures a reader judges it by.
 *
 * @param phase the name of the phase it ignites in
 * @param startSeconds when it ignites, counted from lift-off (s)
 * @param seconds how long it fires (s)
 * @param stageIndex the stack index of the stage that flies it
 * @param role that stage's role, or {@code null} on a stack that declares none
 * @param deltaV the velocity it delivers (m/s)
 * @param propellant the propellant it consumes (kg)
 * @param thrust the highest thrust it reaches (N), less what the air takes on the nozzles of a
 *     stage that declares their area
 * @param peakLoadFactor the highest thrust acceleration it reaches, in units of standard gravity.
 *     Drag is not subtracted. At constant thrust it is reached at cutoff, where the mass is lowest
 * @param peakSeconds when that peak is reached, counted from lift-off (s)
 */
public record FlightBurn(
    String phase,
    double startSeconds,
    double seconds,
    int stageIndex,
    StageRole role,
    double deltaV,
    double propellant,
    double thrust,
    double peakLoadFactor,
    double peakSeconds) {

  public FlightBurn {
    Objects.requireNonNull(phase, "phase");
  }

  /**
   * When the engine cuts off, counted from lift-off (s).
   *
   * @return the end of the burn
   */
  public double endSeconds() {
    return startSeconds + seconds;
  }
}
