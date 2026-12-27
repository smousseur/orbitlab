package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.detector.DepletionGuard;
import com.smousseur.orbitlab.simulation.mission.detector.ReentryGuard;
import com.smousseur.orbitlab.simulation.mission.maneuver.ThrottledPropulsionModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.ActiveStageInfo;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import org.hipparchus.ode.events.Action;
import org.orekit.attitudes.AttitudeProvider;
import org.orekit.attitudes.LofOffset;
import org.orekit.forces.maneuvers.Maneuver;
import org.orekit.forces.maneuvers.trigger.DateBasedManeuverTriggers;
import org.orekit.frames.LOFType;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.events.DateDetector;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;

/**
 * A mission stage that burns the active stage along the velocity direction in the TNW
 * (Tangential-Normal-Binormal) local orbital frame. The stage terminates after the specified burn
 * duration. If the duration is set to zero, it is automatically computed from the active stage's
 * available propellant and thrust at entry time.
 *
 * <p>The thrust is constant but for what the climb makes of it: the thrust curve of solids, the
 * throttle program and the pressure of the air. They are dated from the start of this stage, which
 * opens the flight.
 */
public class ConstantThrustStage extends MissionStage {
  protected double duration;

  /**
   * Creates a constant thrust stage with the given burn duration.
   *
   * @param name the human-readable name of this stage
   * @param duration the burn duration in seconds; if zero, duration is computed from available
   *     propellant at stage entry
   */
  public ConstantThrustStage(String name, double duration) {
    super(name);
    this.duration = duration;
  }

  @Override
  public SpacecraftState enter(SpacecraftState previousState, Mission mission) {
    if (duration == 0) {
      Vehicle vehicle = mission.getVehicle();
      ActiveStageInfo activeStage = vehicle.resolveActiveStage(previousState.getMass());
      double mass = vehicle.getMass();
      this.duration = activeStage.burnDuration(0.0, mass, activeStage.remainingFuel(mass));
    }
    return previousState;
  }

  @Override
  public void configure(NumericalPropagator propagator, Mission mission) {
    SpacecraftState currentState = mission.getCurrentState();

    ActiveStageInfo activeStage = mission.getVehicle().resolveActiveStage(currentState.getMass());
    propagator.addForceModel(burn(activeStage, currentState, flightContext(currentState, mission)));
    DepletionGuard.arm(propagator, activeStage.depletionFloor(), getName());

    AbsoluteDate mecoDate = currentState.getDate().shiftedBy(this.duration);
    this.configuredEndDate = mecoDate;
    DateDetector mecoDetector =
        new DateDetector(mecoDate)
            .withHandler(
                (s, detector, increasing) -> {
                  mission.transitionToNextStage(s);
                  return Action.STOP;
                });

    propagator.addEventDetector(mecoDetector);
  }

  private Maneuver burn(ActiveStageInfo stage, SpacecraftState entry, FlightContext context) {
    return new Maneuver(
        getAttitudeProvider(entry),
        new DateBasedManeuverTriggers(entry.getDate().shiftedBy(1.0e-3), this.duration),
        new ThrottledPropulsionModel(stage, entry.getDate(), context, getName()));
  }

  protected AttitudeProvider getAttitudeProvider(SpacecraftState state) {
    return new LofOffset(state.getFrame(), LOFType.TNW);
  }

  @Override
  public SpacecraftState propagateStandalone(SpacecraftState currentState, Mission mission) {
    SpacecraftState stateAfterEnter = enter(currentState, mission);

    FlightContext context = flightContext(stateAfterEnter, mission);
    NumericalPropagator propagator =
        OrekitService.get()
            .createOptimizationPropagator(
                context, burnLimitedMaxStep(currentState, mission.getVehicle()));
    propagator.setInitialState(stateAfterEnter);

    ActiveStageInfo activeStage =
        mission.getVehicle().resolveActiveStage(stateAfterEnter.getMass());
    propagator.addForceModel(burn(activeStage, stateAfterEnter, context));
    DepletionGuard.arm(propagator, activeStage.depletionFloor(), getName());
    ReentryGuard.armQuiet(propagator, context.gravity());

    return propagator.propagate(stateAfterEnter.getDate().shiftedBy(this.duration));
  }
}
