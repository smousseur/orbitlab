package com.smousseur.orbitlab.simulation.mission.maneuver;

import com.smousseur.orbitlab.simulation.mission.vehicle.ActiveStageInfo;
import java.util.Objects;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.orekit.forces.maneuvers.propulsion.BasicConstantThrustPropulsionModel;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/**
 * The engine of a lower stage, following the throttle program of its launcher: thrust and flow are
 * reduced together, at an unchanged specific impulse, along the vehicle's X axis.
 *
 * <p>A stage that holds nothing back flies exactly the thrust and the flow of the constant model it
 * extends, multiplied by a fraction of one.
 *
 * <p>Only the real-valued propagation is throttled. The derivative-carrying variants Orekit offers
 * beside it keep the constant thrust; nothing in the application propagates with them.
 */
public final class ThrottledPropulsionModel extends BasicConstantThrustPropulsionModel {

  private final ActiveStageInfo stage;
  private final AbsoluteDate liftoffDate;

  /**
   * Creates the engine of one stage.
   *
   * @param stage the stage burning, holding its propulsion and its throttle program
   * @param liftoffDate the lift-off date the program is dated from
   * @param name the name of the maneuver
   */
  public ThrottledPropulsionModel(ActiveStageInfo stage, AbsoluteDate liftoffDate, String name) {
    super(stage.propulsion().thrust(), stage.propulsion().isp(), Vector3D.PLUS_I, name);
    this.stage = stage;
    this.liftoffDate = Objects.requireNonNull(liftoffDate, "liftoffDate");
  }

  @Override
  public Vector3D getThrustVector(SpacecraftState state) {
    return super.getThrustVector(state).scalarMultiply(fraction(state));
  }

  @Override
  public Vector3D getThrustVector(SpacecraftState state, double[] parameters) {
    return super.getThrustVector(state, parameters).scalarMultiply(fraction(state));
  }

  @Override
  public double getFlowRate(SpacecraftState state) {
    return super.getFlowRate(state) * fraction(state);
  }

  @Override
  public double getFlowRate(SpacecraftState state, double[] parameters) {
    return super.getFlowRate(state, parameters) * fraction(state);
  }

  private double fraction(SpacecraftState state) {
    return stage.thrustFraction(state.getDate().durationFrom(liftoffDate), state.getMass());
  }
}
