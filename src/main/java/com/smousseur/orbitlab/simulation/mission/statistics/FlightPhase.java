package com.smousseur.orbitlab.simulation.mission.statistics;

import java.util.Objects;

/**
 * One phase of a flight as it was flown: a run of consecutive samples that carry the same stage
 * name, the disposal at the end of the mission included.
 *
 * <p>Its duration is measured between its own first and last samples. The phases of a sound
 * trajectory follow each other at the same date, so their durations add up to the flight's; a hole
 * between two phases belongs to neither and shows as a missing duration.
 *
 * @param name the name of the mission stage that flew it
 * @param startSeconds when it starts, counted from lift-off (s)
 * @param seconds how long it lasts (s)
 * @param deltaV the velocity its burns deliver (m/s)
 * @param propellant the propellant its burns consume (kg)
 * @param endAltitude the altitude at its last sample, above the body it is flown around (m)
 * @param endSpeed the inertial speed at its last sample, about that body (m/s)
 */
public record FlightPhase(
    String name,
    double startSeconds,
    double seconds,
    double deltaV,
    double propellant,
    double endAltitude,
    double endSpeed) {

  public FlightPhase {
    Objects.requireNonNull(name, "name");
  }
}
