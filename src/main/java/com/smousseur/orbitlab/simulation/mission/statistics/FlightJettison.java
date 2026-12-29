package com.smousseur.orbitlab.simulation.mission.statistics;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;

/**
 * One jettison of a flight: a drop of mass at a single date.
 *
 * @param seconds when it happens, counted from lift-off (s)
 * @param stageIndex the stack index of the stage that was active, hence the one dropped
 * @param role that stage's role, or {@code null} on a stack that declares none
 * @param mass the mass that left (kg)
 * @param dryMass the dry mass of that stage, with the fairing that leaves with it and the
 *     propellant it never burns (kg)
 * @param propellantLeft the propellant still in its tanks (kg)
 * @param altitude the altitude at that date, above the body flown around (m)
 * @param speed the inertial speed at that date, about that body (m/s)
 */
public record FlightJettison(
    double seconds,
    int stageIndex,
    StageRole role,
    double mass,
    double dryMass,
    double propellantLeft,
    double altitude,
    double speed) {

  /**
   * The mass that left beyond the stage and what its tanks still held: zero on a sound trajectory.
   *
   * @return the unaccounted mass, positive when too much left (kg)
   */
  public double unaccounted() {
    return mass - dryMass - propellantLeft;
  }
}
