package com.smousseur.orbitlab.simulation.mission;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.flight.DragContext;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.vehicle.ActiveStageInfo;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AerodynamicProperties;
import java.util.Set;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;

/**
 * Abstract base class for a single phase of a {@link Mission}. Each stage has a name, an optional
 * entry action, and a configuration step that sets up the propagator with force models, attitude
 * providers, and event detectors specific to that phase.
 *
 * <p>Stages are executed sequentially by the mission. The {@link #enter} method is called when the
 * stage becomes active, and {@link #configure} sets up the numerical propagator for the stage's
 * duration.
 */
public abstract class MissionStage {

  /**
   * Ephemeris sampling step for a propulsive phase (s). One second: this is where the dynamics are
   * fast and where the recorded trajectory has to be faithful.
   */
  protected static final double BURN_SAMPLE_STEP = 1.0;

  /**
   * Ephemeris sampling step for a burn-free phase (s). Sixty seconds gives ~96 points per LEO
   * revolution — under 4° of arc per segment, indistinguishable from a smooth ellipse on screen —
   * while cutting the point count of a multi-day coast by 60x. That factor is what makes any
   * realistic mission horizon affordable in memory.
   */
  protected static final double COAST_SAMPLE_STEP = 60.0;

  protected final String name;
  protected AbsoluteDate configuredEndDate;

  /**
   * Creates a new mission stage with the given name.
   *
   * @param name the human-readable name of this stage
   */
  public MissionStage(String name) {
    this.name = name;
  }

  /**
   * Called when this stage becomes the active stage of the mission. Subclasses may override this to
   * perform entry actions such as applying a pitch kick or jettisoning a stage. The default
   * implementation returns the previous state unchanged.
   *
   * @param previousState the spacecraft state at the end of the previous stage
   * @param mission the parent mission
   * @return the spacecraft state to use as the initial state for this stage
   */
  public SpacecraftState enter(SpacecraftState previousState, Mission mission) {
    return previousState;
  }

  /**
   * Configures the given numerical propagator with the force models, attitude providers, and event
   * detectors required by this stage. Called after {@link #enter} when the stage becomes active.
   *
   * @param propagator the numerical propagator to configure
   * @param mission the parent mission
   */
  public abstract void configure(NumericalPropagator propagator, Mission mission);

  /**
   * Propagates this stage in standalone mode (no side-effects on Mission's stage index). Used by
   * the optimizer to advance the mission state through non-optimizable stages.
   *
   * <p>Default implementation calls {@link #enter} then returns the updated state. Stages with a
   * duration (e.g. thrust stages) should override this to actually propagate.
   */
  public SpacecraftState propagateStandalone(SpacecraftState currentState, Mission mission) {
    return enter(currentState, mission);
  }

  /**
   * Returns whether this stage burns propellant. Non-propulsive stages (coasts, separations) drop
   * mass only by jettison: the performance report must not account their mass delta as consumed
   * propellant nor derive a ΔV from it.
   */
  public boolean isPropulsive() {
    return true;
  }

  /**
   * Returns the integrator max step to use when propagating this stage, sized to keep the
   * late-ignition invariant. The default steps at {@link OrekitService#COAST_MAX_STEP} for a
   * non-propulsive (burn-free) stage and at the conservative {@link OrekitService#SAFE_MAX_STEP}
   * for a propulsive one. Stages whose upper-stage burn can grow light under a varying I7 load
   * override this to size the step from their actual burns, so the proven Falcon Heavy stepping is
   * preserved while a lighter load auto-tightens.
   *
   * @param entryState the spacecraft state at the start of this stage
   * @param mission the parent mission
   * @return the integrator max step in seconds
   */
  public double maxStepSeconds(SpacecraftState entryState, Mission mission) {
    return isPropulsive() ? OrekitService.SAFE_MAX_STEP : OrekitService.COAST_MAX_STEP;
  }

  /**
   * Whether {@link #maxStepSeconds} is the step of this stage's burns only, its coasts being flown
   * at the step of a coast. False by default: the stage keeps that one step from end to end.
   *
   * <p>Worth declaring for a stage that waits before it burns. Reaching the apogee of a transfer
   * orbit takes hours, and flying them at the step of the burn that follows is most of what such a
   * stage costs.
   *
   * <p><b>A stage returning {@code true} must fly itself the same way</b>, by creating every
   * propagator that hosts one of its burns with {@link OrekitService#createBurnAwarePropagator}.
   * Otherwise its plan and its replay are flown with different steps, and drift apart.
   *
   * @return whether the step follows the burns
   */
  public boolean stepFollowsBurns() {
    return false;
  }

  /**
   * The gravitational context this stage propagates in. Inherits the mission's by default.
   *
   * <p>Deliberately shaped like {@link #maxStepSeconds}: a phase is the unit that knows what it
   * flies around, so it is the unit that declares it. Nothing overrides this in L1 — the lot is a
   * pure refactor. L4 is where a stage first declares another body, and this is the seam it will
   * use.
   *
   * @param mission the parent mission
   * @return the central body context for this stage
   */
  public GravitationalContext gravitationalContext(Mission mission) {
    return mission.gravitationalContext();
  }

  /**
   * The complete environment this stage propagates in: its gravitational context, plus the drag
   * context resolved from the mission's atmosphere choice and the hardware actually in the flow.
   *
   * <p><b>Two independent yes are needed for there to be drag</b>:
   *
   * <ul>
   *   <li>the mission's {@link Mission#getAtmosphere() atmosphere} is not {@link
   *       AtmosphereModel#NONE} — the switch, user intent, written in exactly one place;
   *   <li>the vehicle stage active at {@code entryState} declares aerodynamics — physical
   *       existence, carried by the catalog. A stage declaring none does not drag, which is what
   *       makes a partially populated catalog predictable instead of dangerous.
   * </ul>
   *
   * <p>The active stage is resolved from the <b>entry</b> state rather than the current one, for
   * the reason {@code VehicleStack} states: the active stage changes only by an explicit jettison,
   * so any state within the phase resolves the same hardware. Same shape and same justification as
   * {@link #maxStepSeconds} — a phase is the unit that knows what it flies, so it is the unit that
   * declares it.
   *
   * @param entryState the spacecraft state at the start of this stage
   * @param mission the parent mission
   * @return the flight context for this stage
   */
  public FlightContext flightContext(SpacecraftState entryState, Mission mission) {
    GravitationalContext gravity = gravitationalContext(mission);
    AtmosphereModel model = mission.getAtmosphere();
    if (model == AtmosphereModel.NONE) {
      return new FlightContext(gravity);
    }
    AerodynamicProperties aero =
        mission.getVehicle().resolveActiveStage(entryState.getMass()).aerodynamics();
    return new FlightContext(gravity, aero == null ? null : new DragContext(aero, model));
  }

  /**
   * The bodies whose sphere of influence this stage watches, and across which it is allowed to
   * change central body mid-flight. Empty by default: nothing in production declares one, which is
   * what keeps the L1 and L3 gates green by construction.
   *
   * <p>Third declaration of the shape {@link #maxStepSeconds} and {@link #gravitationalContext}
   * already have: a phase is the unit that knows what it flies around, so it is the unit that says
   * where that may change.
   *
   * <p><b>A propulsive stage may not declare one</b>, and that is a decision rather than an
   * oversight: a burn is rebuilt from the stage entry date with its full duration and its attitude
   * is bound to the frame, so re-configuring it on the far side of a boundary would fly it again,
   * re-oriented. A lunar transfer crosses ballistically, so nothing is lost.
   *
   * @param mission the parent mission
   * @return the bodies whose SOI boundary may cut this stage, possibly empty
   */
  public Set<SolarSystemBody> soiTransitions(Mission mission) {
    return Set.of();
  }

  /**
   * Whether a declared sphere-of-influence crossing <b>ends</b> this stage, rather than merely
   * cutting it into legs. False by default, which is what leaves MIS-4 and every other profile
   * unchanged by construction rather than by measurement.
   *
   * <p>Fourth declaration of the shape {@link #maxStepSeconds}, {@link #gravitationalContext} and
   * {@link #soiTransitions} already have: a phase is the unit that knows what it flies around, so
   * it is the unit that says what a change of central body does to it.
   *
   * <p><b>A stage returning {@code true} owes two things, and both are refused rather than
   * assumed:</b> at least one declared transition, without which the declaration can never be
   * honoured ({@code StageLegRunner}); and an end date of its own, without which it would be
   * bounded by {@code StageChainRunner}'s 7200 s safety net — three days short of a lunar sphere,
   * and reporting itself complete.
   *
   * @param mission the parent mission
   * @return whether a declared crossing terminates this stage
   */
  public boolean soiCrossingEndsStage(Mission mission) {
    return false;
  }

  /**
   * Returns the step at which the ephemeris samples this stage, in seconds. Deliberately shaped
   * like {@link #maxStepSeconds}: a phase is the unit that knows how fast its own dynamics are, so
   * it is the unit that decides how finely it must be recorded.
   *
   * <p>The default splits on {@link #isPropulsive()} — {@link #BURN_SAMPLE_STEP} for a burn, {@link
   * #COAST_SAMPLE_STEP} for a coast. That single distinction covers the trailing coast without a
   * special case, because the last stage of every mission is a non-propulsive {@code
   * CoastingStage}. A stage with unusual dynamics for its class may override this.
   *
   * <p>Returning {@code 0} disables sampling for the stage.
   *
   * @param entryState the spacecraft state at the start of this stage
   * @param mission the parent mission
   * @return the sampling step in seconds
   */
  public double sampleStepSeconds(SpacecraftState entryState, Mission mission) {
    return isPropulsive() ? BURN_SAMPLE_STEP : COAST_SAMPLE_STEP;
  }

  /**
   * Sizes the integrator max step from the burns of the vehicle stage active at {@code entryState},
   * taking that stage's {@link ActiveStageInfo#depletionFloor() depletion floor} as the worst-case
   * (smallest) ignition mass — the tightest bound that keeps the late-ignition invariant for every
   * burn the stage can fire. {@link OrekitService#burnLimitedMaxStep} caps at {@link
   * OrekitService#SAFE_MAX_STEP}, so a heavy load (Falcon Heavy) keeps its 30 s stepping unchanged
   * and only a lighter I7 load auto-tightens.
   *
   * <p>Stages that host a burn override {@link #maxStepSeconds} with this, or with {@link
   * #burnAwareMaxStep} when their step follows their burns, <em>and</em> pass the SAME value to
   * every {@code create*Propagator(...)} that hosts one of their burns — their {@code
   * propagateStandalone} and Newton/secant plan propagators, not only {@code maxStepSeconds}.
   * Otherwise the optimizer/plan crashes on a light load while only the ephemeris is protected.
   *
   * @param entryState the spacecraft state at the start of the burn-hosting propagation
   * @param vehicle the mission vehicle stack
   * @return the largest integrator max step in seconds that keeps the invariant for the active
   *     stage
   */
  protected static double burnLimitedMaxStep(SpacecraftState entryState, Vehicle vehicle) {
    return OrekitService.burnLimitedMaxStep(lightestBurn(entryState, vehicle));
  }

  /**
   * Sizes the burn step of a stage whose step follows its burns ({@link #stepFollowsBurns}), from
   * the same burn as {@link #burnLimitedMaxStep}. The two differ only for a slow engine, which
   * {@link OrekitService#burnAwareMaxStep} lets burn at the step of a coast.
   *
   * <p>Reserved to those stages: any other one would fly its coasts with this step as well.
   *
   * @param entryState the spacecraft state at the start of the burn-hosting propagation
   * @param vehicle the mission vehicle stack
   * @return the largest integrator max step in seconds while an engine of the active stage fires
   */
  protected static double burnAwareMaxStep(SpacecraftState entryState, Vehicle vehicle) {
    return OrekitService.burnAwareMaxStep(lightestBurn(entryState, vehicle));
  }

  /** The active stage's engine, at the smallest mass it can fire at. */
  private static OrekitService.BurnSpec lightestBurn(SpacecraftState entryState, Vehicle vehicle) {
    ActiveStageInfo stage = vehicle.resolveActiveStage(entryState.getMass());
    PropulsionSystem propulsion = stage.propulsion();
    return new OrekitService.BurnSpec(
        propulsion.thrust(), propulsion.isp(), stage.depletionFloor());
  }

  /**
   * Returns the name of this stage.
   *
   * @return the stage name
   */
  public final String getName() {
    return name;
  }

  /**
   * Returns the expected end date for this stage, set during {@link #configure}. Used by the
   * ephemeris generator to propagate to the exact end time rather than an arbitrary safety limit.
   *
   * @return the end date, or {@code null} if not set
   */
  public AbsoluteDate getConfiguredEndDate() {
    return configuredEndDate;
  }
}
