package com.smousseur.orbitlab.simulation.mission.maneuver;

import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.flight.StandardAtmosphere;
import com.smousseur.orbitlab.simulation.mission.vehicle.ActiveStageInfo;
import java.util.Objects;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.orekit.bodies.OneAxisEllipsoid;
import org.orekit.forces.maneuvers.propulsion.BasicConstantThrustPropulsionModel;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/**
 * The engine of a lower stage as it pushes during the climb, along the vehicle's X axis: held back
 * by the throttle program of its launcher, or bent by the thrust curve of its solids, and pushed
 * back by the air on its nozzles. The air takes thrust and no propellant.
 *
 * <p>A stage that holds nothing back, follows no curve and declares no nozzle flies exactly the
 * thrust and the flow of the constant model it extends, multiplied by a fraction of one.
 *
 * <p>Only the real-valued propagation is throttled. The derivative-carrying variants Orekit offers
 * beside it keep the constant thrust; nothing in the application propagates with them.
 */
public final class ThrottledPropulsionModel extends BasicConstantThrustPropulsionModel {

  private final ActiveStageInfo stage;
  private final AbsoluteDate liftoffDate;
  private final double pressedArea;
  private final double equatorialRadius;
  private final double polarStretch;

  /**
   * Creates the engine of one stage.
   *
   * @param stage the stage burning, holding its propulsion and its throttle program
   * @param liftoffDate the lift-off date the program and the curve are dated from
   * @param context the flight it burns in: without an atmosphere, its nozzles push as in vacuum
   * @param name the name of the maneuver
   */
  public ThrottledPropulsionModel(
      ActiveStageInfo stage, AbsoluteDate liftoffDate, FlightContext context, String name) {
    super(stage.propulsion().thrust(), stage.propulsion().isp(), Vector3D.PLUS_I, name);
    this.stage = stage;
    this.liftoffDate = Objects.requireNonNull(liftoffDate, "liftoffDate");
    this.pressedArea = context.hasDrag() ? stage.propulsion().nozzleExitArea() : 0.0;
    OneAxisEllipsoid shape = context.gravity().shape();
    this.equatorialRadius = shape.getEquatorialRadius();
    double polarOverEquatorial = 1.0 - shape.getFlattening();
    this.polarStretch = 1.0 / (polarOverEquatorial * polarOverEquatorial) - 1.0;
  }

  @Override
  public Vector3D getThrustVector(SpacecraftState state) {
    return super.getThrustVector(state).scalarMultiply(thrustFraction(state));
  }

  @Override
  public Vector3D getThrustVector(SpacecraftState state, double[] parameters) {
    return super.getThrustVector(state, parameters).scalarMultiply(thrustFraction(state));
  }

  @Override
  public double getFlowRate(SpacecraftState state) {
    return super.getFlowRate(state) * flowFraction(state);
  }

  @Override
  public double getFlowRate(SpacecraftState state, double[] parameters) {
    return super.getFlowRate(state, parameters) * flowFraction(state);
  }

  private double thrustFraction(SpacecraftState state) {
    double inVacuum =
        stage.thrustFraction(state.getDate().durationFrom(liftoffDate), state.getMass());
    if (pressedArea == 0.0) {
      return inVacuum;
    }
    double pressure = StandardAtmosphere.pressure(altitude(state.getPosition()));
    return inVacuum - pressedArea * pressure / stage.propulsion().thrust();
  }

  private double flowFraction(SpacecraftState state) {
    return stage.flowFraction(state.getDate().durationFrom(liftoffDate), state.getMass());
  }

  /**
   * The altitude above the ellipsoid, read in the inertial frame. Its pole is a seventh of a degree
   * away from the Earth's, which moves the altitude by some fifty metres at most, and spares the
   * rotation of the Earth at every evaluation.
   */
  private double altitude(Vector3D position) {
    double radius = position.getNorm();
    double sine = position.getZ() / radius;
    return radius - equatorialRadius / FastMath.sqrt(1.0 + polarStretch * sine * sine);
  }
}
