package com.smousseur.orbitlab.simulation;

import com.smousseur.orbitlab.simulation.LocalStepIntegrator.BurnWindow;
import java.util.ArrayList;
import java.util.List;
import org.orekit.forces.ForceModel;
import org.orekit.forces.maneuvers.ConstantThrustManeuver;
import org.orekit.forces.maneuvers.Maneuver;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;

/**
 * A propagator that coasts at the step of a coast and burns at the step of a burn.
 *
 * <p><b>It reads its burns off its own force models</b>, at the start of every propagation, rather
 * than being told of them. A burn left out would ignite inside a coast-sized step and drive the
 * mass negative, so there is nothing here for a caller to forget.
 *
 * <p>Only a {@link ConstantThrustManeuver} says when it fires. Any other {@link Maneuver} may
 * ignite at any time, and holds the whole propagation to the step of a burn.
 */
final class BurnAwarePropagator extends NumericalPropagator {

  private final LocalStepIntegrator integrator;
  private final double burnMaxStep;

  /**
   * @param integrator the integrator this propagator owns and hands its burns to
   * @param burnMaxStep the integrator max step while an engine fires (s)
   */
  BurnAwarePropagator(LocalStepIntegrator integrator, double burnMaxStep) {
    super(integrator);
    this.integrator = integrator;
    this.burnMaxStep = burnMaxStep;
  }

  @Override
  protected void beforeIntegration(SpacecraftState initialState, AbsoluteDate tEnd) {
    super.beforeIntegration(initialState, tEnd);
    integrator.expectBurns(burnWindows(initialState.getDate()), burnMaxStep);
  }

  /**
   * The burns to come, in the integrator's time, which counts from the start of the propagation.
   */
  private List<BurnWindow> burnWindows(AbsoluteDate start) {
    List<BurnWindow> windows = new ArrayList<>();
    for (ForceModel force : getAllForceModels()) {
      if (force instanceof ConstantThrustManeuver burn) {
        windows.add(
            new BurnWindow(
                burn.getStartDate().durationFrom(start), burn.getEndDate().durationFrom(start)));
      } else if (force instanceof Maneuver) {
        windows.add(BurnWindow.AT_ANY_TIME);
      }
    }
    return windows;
  }
}
