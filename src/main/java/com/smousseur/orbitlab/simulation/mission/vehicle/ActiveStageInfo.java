package com.smousseur.orbitlab.simulation.mission.vehicle;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.AerodynamicProperties;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import org.orekit.utils.Constants;

/**
 * Snapshot of the active vehicle resolved from the current spacecraft mass. Provides all the
 * information needed by maneuvers and mission stages without explicit vehicle-index lookups.
 *
 * @param stageIndex zero-based index of the active vehicle in the vehicle stack
 * @param vehicle the reference Vehicle representing the active vehicle
 * @param massAbove total reference mass (dry + propellant) of all stages above the active one
 * @param dryMassAbove total dry mass of all stages above the active one
 * @param role the role this stage plays in the flight profile, or {@code null} on a stack that
 *     declares none; a parallel block reports the role of its bottom entry, {@link
 *     StageRole#BOOSTER}
 * @param throttle how this stage reduces its thrust while the launcher climbs
 */
public record ActiveStageInfo(
    int stageIndex,
    Vehicle vehicle,
    double massAbove,
    double dryMassAbove,
    StageRole role,
    ThrottleProgram throttle) {

  /** Snapshot of a vehicle whose role is unknown, and which burns at full thrust. */
  public ActiveStageInfo(int stageIndex, Vehicle vehicle, double massAbove, double dryMassAbove) {
    this(stageIndex, vehicle, massAbove, dryMassAbove, null, ThrottleProgram.FULL_THRUST);
  }

  /** Returns the propulsion system of the active vehicle. */
  public PropulsionSystem propulsion() {
    return vehicle.propulsion();
  }

  /**
   * Returns the fraction of its mean thrust the active vehicle applies at an instant, the air left
   * aside.
   *
   * @param secondsSinceLiftoff the time since lift-off (s)
   * @param mass the spacecraft mass at that instant (kg)
   * @return the fraction, within (0, 1] unless the engine follows a thrust curve
   */
  public double thrustFraction(double secondsSinceLiftoff, double mass) {
    return throttle.fraction(secondsSinceLiftoff, mass, propulsion().thrust())
        * propulsion().profile().thrustLevel(secondsSinceLiftoff);
  }

  /**
   * Returns the fraction of its mean flow the active vehicle burns at an instant. It is the
   * fraction of its thrust, but for solids burning beside a core at another specific impulse.
   *
   * @param secondsSinceLiftoff the time since lift-off (s)
   * @param mass the spacecraft mass at that instant (kg)
   * @return the fraction, within (0, 1] unless the engine follows a thrust curve
   */
  public double flowFraction(double secondsSinceLiftoff, double mass) {
    return throttle.fraction(secondsSinceLiftoff, mass, propulsion().thrust())
        * propulsion().profile().flowLevel(secondsSinceLiftoff);
  }

  /**
   * Returns the speed the active vehicle throws its propellant at, at an instant.
   *
   * @param secondsSinceLiftoff the time since lift-off (s)
   * @return the exhaust velocity in vacuum (m/s)
   */
  public double exhaustVelocity(double secondsSinceLiftoff) {
    PropulsionSystem propulsion = propulsion();
    return propulsion.isp()
        * Constants.G0_STANDARD_GRAVITY
        * propulsion.profile().thrustLevel(secondsSinceLiftoff)
        / propulsion.profile().flowLevel(secondsSinceLiftoff);
  }

  /**
   * Returns how long the active vehicle takes to burn a given propellant, at the thrust its
   * launcher holds it at and along its thrust curve.
   *
   * @param secondsSinceLiftoff the time of ignition since lift-off (s)
   * @param mass the spacecraft mass at ignition (kg)
   * @param propellant the propellant to burn (kg)
   * @return the duration (s)
   */
  public double burnDuration(double secondsSinceLiftoff, double mass, double propellant) {
    PropulsionSystem propulsion = propulsion();
    return propulsion.profile().isSteady()
        ? throttle.burnDuration(secondsSinceLiftoff, mass, propellant, propulsion)
        : propulsion.profile().burnDuration(secondsSinceLiftoff, propellant, propulsion.massFlow());
  }

  /**
   * Returns the aerodynamics of the active vehicle, or {@code null} when it declares none.
   *
   * <p>This is the only place drag is resolved from: aerodynamics lives on the hardware, and the
   * hardware in the flow is whichever stage the current mass says is still attached. It changes at
   * a jettison, and only there — a first stage's continuum-flow section gives way to an upper
   * stage's free-molecular one at the separation, not gradually.
   */
  public AerodynamicProperties aerodynamics() {
    return vehicle.aerodynamics();
  }

  /** Returns the dry mass of the active vehicle. */
  public double dryMass() {
    return vehicle.dryMass();
  }

  /** Returns the propellant capacity of the active vehicle. */
  public double propellantCapacity() {
    return vehicle.propellantCapacity();
  }

  /** Returns the total reference mass (dry + propellant) of the active vehicle. */
  public double stageMass() {
    return vehicle.getMass();
  }

  /**
   * Returns the mass the spacecraft should have immediately after jettisoning the active vehicle.
   * This equals the total reference mass of all stages above.
   */
  public double massAfterJettison() {
    return massAbove;
  }

  /**
   * Returns the remaining fuel in the active vehicle given the current spacecraft mass.
   *
   * @param currentMass the current total spacecraft mass from SpacecraftState
   * @return the remaining propellant mass in the active vehicle
   */
  public double remainingFuel(double currentMass) {
    return currentMass - vehicle.dryMass() - massAbove;
  }

  /**
   * Returns the total dry mass from this vehicle upward (active vehicle dry mass + dry mass of all
   * stages above). This is the minimum possible mass after all propellant in and above this vehicle
   * is exhausted.
   */
  public double remainingDryMass() {
    return vehicle.dryMass() + dryMassAbove;
  }

  /**
   * Returns the mass floor at which the active vehicle's propellant is fully consumed (its dry mass
   * plus the reference mass of everything above). Below this mass, a burn is consuming propellant
   * that does not exist.
   */
  public double depletionFloor() {
    return vehicle.dryMass() + massAbove;
  }
}
