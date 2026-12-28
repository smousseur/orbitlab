package com.smousseur.orbitlab.simulation.mission.statistics;

/**
 * Where the mass of a flight went, from lift-off to its last sample (kg).
 *
 * @param liftoff the mass on the pad
 * @param burnt the propellant lost while an engine was firing
 * @param dropped the mass that left at the jettisons
 * @param remaining the mass still flying at the last sample
 */
public record MassBalance(double liftoff, double burnt, double dropped, double remaining) {

  /**
   * The mass no burn and no jettison accounts for: zero on a sound trajectory. A non-zero value
   * means the mass changed while nothing fired, or that it grew.
   *
   * @return the unaccounted mass, positive when mass went missing (kg)
   */
  public double unaccounted() {
    return liftoff - burnt - dropped - remaining;
  }
}
