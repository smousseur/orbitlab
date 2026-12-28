package com.smousseur.orbitlab.simulation.mission.vehicle;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.BurnProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrustCurve;
import java.util.Objects;
import org.orekit.utils.Constants;

/**
 * Defines the propulsion characteristics of a vehicle stage, including specific impulse and thrust.
 * Provides utility methods for computing propellant consumption and factory methods for standard
 * propulsion configurations.
 *
 * @param isp the specific impulse in seconds, the mean one over the burn for engines that differ
 * @param thrust the engine thrust in Newtons, in vacuum when a nozzle exit area is given, the mean
 *     one over the burn for an engine that does not hold it
 * @param nozzleExitArea the area the ambient pressure pushes back on (m²), zero for an engine whose
 *     thrust is given as it flies
 * @param profile how the engine departs from its mean thrust and flow over the burn
 */
public record PropulsionSystem(
    double isp, double thrust, double nozzleExitArea, BurnProfile profile) {

  public PropulsionSystem {
    Objects.requireNonNull(profile, "profile");
    if (!(nozzleExitArea >= 0.0)) {
      throw new IllegalArgumentException("nozzleExitArea cannot be negative: " + nozzleExitArea);
    }
  }

  /** An engine holding its thrust, which the air takes nothing from. */
  public PropulsionSystem(double isp, double thrust) {
    this(isp, thrust, 0.0);
  }

  /** An engine holding its thrust, given in vacuum. */
  public PropulsionSystem(double isp, double thrust, double nozzleExitArea) {
    this(isp, thrust, nozzleExitArea, BurnProfile.STEADY);
  }

  /**
   * A solid motor. Its thrust is not given: the propellant, the specific impulse and the duration
   * of the curve leave only one mean.
   *
   * @param isp the specific impulse in vacuum (s)
   * @param propellant the propellant of the motor (kg)
   * @param nozzleExitArea the exit area of its nozzle (m²)
   * @param curve its thrust over time
   * @return the propulsion of one motor
   */
  public static PropulsionSystem solid(
      double isp, double propellant, double nozzleExitArea, ThrustCurve curve) {
    double thrust = propellant * isp * Constants.G0_STANDARD_GRAVITY / curve.burnSeconds();
    return new PropulsionSystem(isp, thrust, nozzleExitArea, BurnProfile.of(curve));
  }

  /**
   * The mean propellant flow over the burn.
   *
   * @return the mass flow (kg/s)
   */
  public double massFlow() {
    return thrust / (isp * Constants.G0_STANDARD_GRAVITY);
  }

  /**
   * Computes the propellant mass consumed over a given burn duration using the rocket equation mass
   * flow rate.
   *
   * @param duration the burn duration in seconds
   * @return the mass of propellant consumed in kilograms
   */
  public double massBurnt(double duration) {
    return massFlow() * duration;
  }

  /**
   * Creates a standard first-stage propulsion system with high thrust for atmospheric ascent.
   *
   * @return a first-stage propulsion system
   */
  public static PropulsionSystem getLauncherStage1Propulsion() {
    return new PropulsionSystem(300, 8_400_000);
  }

  /**
   * Creates a standard second-stage propulsion system with higher specific impulse for vacuum
   * operation.
   *
   * @return a second-stage propulsion system
   */
  public static PropulsionSystem getLauncherStage2Propulsion() {
    return new PropulsionSystem(348, 1_250_000);
  }

  /**
   * Creates a standard spacecraft propulsion system for on-orbit maneuvering.
   *
   * @return a spacecraft propulsion system
   */
  public static PropulsionSystem getSpacecraftPropulsion() {
    return new PropulsionSystem(300, 3000);
  }
}
