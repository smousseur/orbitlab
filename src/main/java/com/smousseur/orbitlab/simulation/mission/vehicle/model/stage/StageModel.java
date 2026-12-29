package com.smousseur.orbitlab.simulation.mission.vehicle.model.stage;

import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AerodynamicProperties;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.BurnProfile;
import java.util.Objects;

/**
 * Static description of one stage of a launcher model (design data, not a flying instance). The
 * tank size ({@code propellantCapacity}) is fixed by design; the propellant load is chosen per
 * mission when the stage is instantiated via {@link #toVehicle(double)}.
 *
 * <p><b>Components are per exemplar, accessors are aggregated</b>. A stage flown in {@code
 * multiplicity} identical copies — four P120C boosters, two Falcon Heavy side cores — declares what
 * one of them is, which is what the sources give and what {@code PHY-5} needs to propagate a single
 * jettisoned booster. Everything downstream keeps reading {@link #dryMass()}, {@link
 * #propellantCapacity()}, {@link #propulsion()} and {@link #aerodynamics()}, which now return the
 * block as it flies. No accessor with a total's name returns a per-exemplar value: the factor is
 * impossible to pick up by mistake, which is the same defect-prevention rule {@link
 * AerodynamicProperties} states for the order of its own two components.
 *
 * @param name the stage name, for diagnostics and logs (e.g. "S1 (3 cores aggregated)")
 * @param unitDryMass the structural mass without propellant of <b>one</b> exemplar (kg)
 * @param unitPropellantCapacity the maximum propellant mass <b>one</b> tank can hold (kg)
 * @param unitUnburntPropellant what <b>one</b> exemplar still holds at its cut-off and is dropped
 *     with (kg), part of its capacity. The tank stays at its published size: only the flying
 *     instance counts this share as weight, and no longer as propellant
 * @param unitPropulsion the propulsion system of <b>one</b> exemplar
 * @param capabilities the physical capabilities of the stage
 * @param unitAerodynamics the frontal area and drag coefficient of <b>one</b> exemplar, or {@code
 *     null} when the model declares none — the stage then flies its phase without drag
 * @param multiplicity how many identical exemplars fly as this one stack entry (at least 1)
 */
public record StageModel(
    String name,
    double unitDryMass,
    double unitPropellantCapacity,
    double unitUnburntPropellant,
    PropulsionSystem unitPropulsion,
    StageCapabilities capabilities,
    AerodynamicProperties unitAerodynamics,
    int multiplicity) {

  /** A stage model that burns all it holds, as every stage does whose residual is not known. */
  public StageModel(
      String name,
      double unitDryMass,
      double unitPropellantCapacity,
      PropulsionSystem unitPropulsion,
      StageCapabilities capabilities,
      AerodynamicProperties unitAerodynamics,
      int multiplicity) {
    this(
        name,
        unitDryMass,
        unitPropellantCapacity,
        0.0,
        unitPropulsion,
        capabilities,
        unitAerodynamics,
        multiplicity);
  }

  /** A single-exemplar stage model, as every catalog entry but a booster block declares one. */
  public StageModel(
      String name,
      double unitDryMass,
      double unitPropellantCapacity,
      PropulsionSystem unitPropulsion,
      StageCapabilities capabilities,
      AerodynamicProperties unitAerodynamics) {
    this(
        name,
        unitDryMass,
        unitPropellantCapacity,
        unitPropulsion,
        capabilities,
        unitAerodynamics,
        1);
  }

  /** A stage model that declares no aerodynamics, as every fixture assembling one by hand does. */
  public StageModel(
      String name,
      double unitDryMass,
      double unitPropellantCapacity,
      PropulsionSystem unitPropulsion,
      StageCapabilities capabilities) {
    this(name, unitDryMass, unitPropellantCapacity, unitPropulsion, capabilities, null, 1);
  }

  /** How far off its curve a solid may burn out, in seconds: the rounding of its mean thrust. */
  private static final double BURNOUT_TOLERANCE = 1.0e-6;

  public StageModel {
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(unitPropulsion, "unitPropulsion");
    Objects.requireNonNull(capabilities, "capabilities");
    if (unitDryMass <= 0) {
      throw new IllegalArgumentException("dryMass must be positive");
    }
    if (Double.isNaN(unitPropellantCapacity) || unitPropellantCapacity < 0) {
      throw new IllegalArgumentException("propellantCapacity cannot be negative");
    }
    if (!(unitUnburntPropellant >= 0 && unitUnburntPropellant <= unitPropellantCapacity)) {
      throw new IllegalArgumentException(
          "the unburnt propellant must fit the tank: " + unitUnburntPropellant);
    }
    BurnProfile profile = unitPropulsion.profile();
    if (!profile.isSteady()
        && Math.abs(
                (unitPropellantCapacity - unitUnburntPropellant) / unitPropulsion.massFlow()
                    - profile.curve().burnSeconds())
            > BURNOUT_TOLERANCE) {
      throw new IllegalArgumentException(
          "the thrust curve does not burn the "
              + (unitPropellantCapacity - unitUnburntPropellant)
              + " kg of the stage");
    }
    if (multiplicity < 1) {
      throw new IllegalArgumentException("multiplicity must be at least 1: " + multiplicity);
    }
  }

  /** The structural mass of the whole stack entry, all exemplars together (kg). */
  public double dryMass() {
    return multiplicity * unitDryMass;
  }

  /** The tank size of the whole stack entry, all exemplars together (kg). */
  public double propellantCapacity() {
    return multiplicity * unitPropellantCapacity;
  }

  /**
   * The part of a load the engines get to burn: what is left of it once every exemplar has kept its
   * unburnt propellant.
   *
   * @param propellantLoad the propellant loaded into the whole entry (kg)
   * @return the propellant that will burn (kg), zero when the load does not cover what is kept
   */
  public double burnable(double propellantLoad) {
    return Math.max(0.0, propellantLoad - multiplicity * unitUnburntPropellant);
  }

  /**
   * The propulsion of the whole stack entry: thrusts and nozzle areas summed, specific impulse and
   * thrust curve untouched. Identical exemplars share one exhaust velocity, so the aggregate of
   * {@code N} of them is exactly {@code (N·F, Isp)} — no averaging, no loss.
   */
  public PropulsionSystem propulsion() {
    return multiplicity == 1
        ? unitPropulsion
        : new PropulsionSystem(
            unitPropulsion.isp(),
            multiplicity * unitPropulsion.thrust(),
            multiplicity * unitPropulsion.nozzleExitArea(),
            unitPropulsion.profile());
  }

  /**
   * The aerodynamics of the whole stack entry: cross sections summed, drag coefficient untouched —
   * it is referred to that same area and is intensive.
   */
  public AerodynamicProperties aerodynamics() {
    if (unitAerodynamics == null || multiplicity == 1) {
      return unitAerodynamics;
    }
    return new AerodynamicProperties(
        multiplicity * unitAerodynamics.crossSection(), unitAerodynamics.dragCoefficient());
  }

  /**
   * Instantiates this stage with a mission-specific propellant load. What the stage never burns is
   * part of the dry mass of the instance: it flies, it is dropped with the stage, and no burn can
   * count on it.
   *
   * @param propellantLoad the propellant mass to load into the whole entry (kg), within [0,
   *     capacity]; solid stages must be loaded at full capacity
   * @return the flying instance of this stage
   */
  public LaunchVehicle toVehicle(double propellantLoad) {
    double capacity = propellantCapacity();
    if (!(propellantLoad >= 0 && propellantLoad <= capacity)) {
      throw new IllegalArgumentException(
          "propellantLoad must be within [0, " + capacity + "]: " + propellantLoad);
    }
    if (!capabilities.variableLoad() && propellantLoad != capacity) {
      throw new IllegalArgumentException("solid stage flies full: load must equal capacity");
    }
    double burnable = burnable(propellantLoad);
    return new LaunchVehicle(
        dryMass() + (propellantLoad - burnable),
        burnable(capacity),
        burnable,
        propulsion(),
        aerodynamics());
  }

  /** Instantiates this stage loaded at full capacity. */
  public LaunchVehicle toVehicleFullyLoaded() {
    return toVehicle(propellantCapacity());
  }
}
