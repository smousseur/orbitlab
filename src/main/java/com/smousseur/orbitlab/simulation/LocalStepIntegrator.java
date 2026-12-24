package com.smousseur.orbitlab.simulation;

import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.ode.ODEState;
import org.hipparchus.ode.nonstiff.DormandPrince853Integrator;
import org.hipparchus.ode.nonstiff.StepsizeHelper;
import org.hipparchus.util.FastMath;

/**
 * A Dormand-Prince 8(5,3) integrator whose max step is settled at the start of every step from the
 * distance to the central body, instead of once for the whole propagation.
 *
 * <p><b>For a burn-free propagation only.</b> The step it allows is the one of a coast ({@link
 * OrekitService#coastMaxStep}), and an engine igniting inside such a step can drive the mass
 * negative during the trial evaluation, before any detector reacts.
 *
 * <p><b>It reads the first three components of the state as a position</b> relative to the central
 * body, so the propagator must integrate Cartesian coordinates in a frame centred on that body.
 *
 * <p>The error control is untouched: this only moves the ceiling the adaptive step may grow to.
 * Wherever that ceiling is {@link OrekitService#COAST_MAX_STEP}, the integration ends on the same
 * bits as one built with it as a fixed max step.
 */
final class LocalStepIntegrator extends DormandPrince853Integrator {

  private final double mu;
  private final LocalStepsizeHelper stepsizeHelper;

  /**
   * @param minStep the smallest step the error control may ask for (s)
   * @param absTol the absolute tolerance applied to every state component
   * @param relTol the relative tolerance applied to every state component
   * @param mu the gravitational parameter of the body coasted around (m³/s²)
   */
  LocalStepIntegrator(double minStep, double absTol, double relTol, double mu) {
    super(minStep, OrekitService.COAST_STEP_CEILING, absTol, relTol);
    this.mu = mu;
    this.stepsizeHelper = new LocalStepsizeHelper(minStep, absTol, relTol);
  }

  /**
   * {@inheritDoc}
   *
   * <p>The value for the step about to be taken, and the ceiling of every coast before the first
   * one.
   */
  @Override
  public double getMaxStep() {
    if (getStepStart() == null) {
      return OrekitService.COAST_STEP_CEILING;
    }
    double[] state = getStepStart().getPrimaryState();
    double radius = new Vector3D(state[0], state[1], state[2]).getNorm();
    return OrekitService.coastMaxStep(radius, mu);
  }

  @Override
  protected StepsizeHelper getStepSizeHelper() {
    return stepsizeHelper;
  }

  @Override
  protected void sanityChecks(ODEState initialState, double finalTime) {
    super.sanityChecks(initialState, finalTime);
    // The parent sizes its own private helper here, not the one getStepSizeHelper() returns.
    stepsizeHelper.setMainSetDimension(initialState.getPrimaryStateDimension());
  }

  /** The parent's step-size control, capped by {@link #getMaxStep()} instead of a constant. */
  private final class LocalStepsizeHelper extends StepsizeHelper {

    LocalStepsizeHelper(double minStep, double absTol, double relTol) {
      super(minStep, OrekitService.COAST_STEP_CEILING, absTol, relTol);
    }

    @Override
    protected void setMainSetDimension(int dimension) {
      super.setMainSetDimension(dimension);
    }

    @Override
    public double filterStep(double step, boolean forward, boolean acceptSmall) {
      double maxStep = LocalStepIntegrator.this.getMaxStep();
      double capped = FastMath.abs(step) > maxStep ? FastMath.copySign(maxStep, step) : step;
      return super.filterStep(capped, forward, acceptSmall);
    }
  }
}
