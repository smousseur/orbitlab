package com.smousseur.orbitlab.simulation.mission.statistics;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;

/**
 * The propellant of one stack entry over a flight (kg).
 *
 * <p>The entries of a parallel block burn together, and share the consumption in the proportion of
 * their mass flows. Whatever a burn consumes beyond what the tanks held is charged to the stage
 * that flew it, so a tank burnt past empty reads more burnt than loaded instead of hiding it.
 *
 * @param stageIndex the stack index (0 = bottom stage, the payload last)
 * @param role the stage's role, or {@code null} on a stack that declares none
 * @param capacity what its tanks can hold, the disposal reserve of a payload included
 * @param loaded what they held at lift-off, that reserve included
 * @param burnt what its engines consumed
 */
public record StageTank(
    int stageIndex, StageRole role, double capacity, double loaded, double burnt) {

  /**
   * What the engines did not consume, negative when they consumed more than was loaded.
   *
   * @return the propellant left, at jettison or at the end of the flight (kg)
   */
  public double left() {
    return loaded - burnt;
  }

  /**
   * How full the tanks were at lift-off.
   *
   * @return the loaded fraction of the capacity, 0 for a stage without tanks
   */
  public double fillRatio() {
    return capacity > 0.0 ? loaded / capacity : 0.0;
  }
}
