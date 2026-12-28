package com.smousseur.orbitlab.simulation.mission.maneuver;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.Physics;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.attitude.GravityTurnAttitudeProvider;
import com.smousseur.orbitlab.simulation.mission.detector.DepletionGuard;
import com.smousseur.orbitlab.simulation.mission.detector.DepletionStopTrigger;
import com.smousseur.orbitlab.simulation.mission.detector.ReentryGuard;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentPlan;
import com.smousseur.orbitlab.simulation.mission.vehicle.ActiveStageInfo;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.Optional;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.ode.events.Action;
import org.hipparchus.util.FastMath;
import org.orekit.forces.maneuvers.ConstantThrustManeuver;
import org.orekit.forces.maneuvers.Maneuver;
import org.orekit.models.earth.atmosphere.Atmosphere;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.events.DateDetector;
import org.orekit.propagation.events.EventDetector;
import org.orekit.propagation.events.handlers.EventHandler;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;

/**
 * Decodes the variables of the gravity turn into the dated {@link AscentPlan} the three ascent
 * phases fly, and holds the launcher-dependent quantities that plan is built from (burn 1 duration,
 * staging completion, depletion floor, integrator max step).
 *
 * <p>Stage resolution is automatic: the active stage and the next stage after jettison are
 * determined from the vehicle's reference mass via {@link Vehicle#resolveActiveStage(double)}.
 *
 * <p><b>The single-propagator ascent below is the pre-split reference, not a production path.</b>
 * {@link #configure} and {@link #propagateForOptimization} build one propagator carrying burn 1,
 * the jettison detector and burn 2 — the way the ascent was flown before it became {@code Gravity
 * turn (S1) → S1 separation → Gravity turn (S2)}. No mission uses them: they are kept because the
 * migration's non-regression fixtures are defined <em>against</em> them, and a later step still has
 * a behaviour change to measure from that reference.
 */
public class GravityTurnManeuver {

  private static final Logger logger = LogManager.getLogger(GravityTurnManeuver.class);

  private static final Vector3D EARTH_ROTATION =
      new Vector3D(0.0, 0.0, Constants.WGS84_EARTH_ANGULAR_VELOCITY);

  private final FlightContext context;
  private final double pitchKickAngleRad;
  private final double launchAzimuth;
  private final double entrySeconds;
  private final double interstageCoastDuration;
  private final boolean commandedPlane;
  private final ActiveStageInfo activeStage;
  private final ActiveStageInfo coreStage;
  private final ActiveStageInfo nextStage;
  private final double burn1Duration;
  private final double coreBurnDuration;

  /**
   * Creates a gravity turn maneuver entered at lift-off, for the given vehicle and launch
   * parameters.
   *
   * @param vehicle the vehicle performing the maneuver (must have at least two stages)
   * @param entryMass the actual spacecraft mass at gravity turn entry (kg); already reflects any
   *     propellant burnt during the vertical ascent
   * @param pitchKickAngleRad the initial pitch kick angle in radians
   * @param launchAzimuth the launch azimuth angle in radians (measured from north)
   * @param interstageCoastDuration unpowered coast between jettison and next-stage ignition (s)
   */
  public GravityTurnManeuver(
      Vehicle vehicle,
      double entryMass,
      double pitchKickAngleRad,
      double launchAzimuth,
      double interstageCoastDuration,
      FlightContext context) {
    this(
        vehicle,
        entryMass,
        0.0,
        pitchKickAngleRad,
        launchAzimuth,
        interstageCoastDuration,
        false,
        context);
  }

  /**
   * Creates a gravity turn maneuver, optionally steering into the plane the azimuth defines.
   *
   * @param vehicle the vehicle performing the maneuver (must have at least two stages)
   * @param entryMass the actual spacecraft mass at gravity turn entry (kg); already reflects any
   *     propellant burnt during the vertical ascent
   * @param entrySeconds the time since lift-off at gravity turn entry (s), which the throttle
   *     program of the lower stages is dated from
   * @param pitchKickAngleRad the initial pitch kick angle in radians
   * @param launchAzimuth the launch azimuth angle in radians (measured from north)
   * @param interstageCoastDuration unpowered coast between jettison and next-stage ignition (s)
   * @param commandedPlane {@code true} to steer the turn into the plane the azimuth defines, {@code
   *     false} to follow the plane the kick leaves behind — the historical, calibrated behaviour
   */
  public GravityTurnManeuver(
      Vehicle vehicle,
      double entryMass,
      double entrySeconds,
      double pitchKickAngleRad,
      double launchAzimuth,
      double interstageCoastDuration,
      boolean commandedPlane,
      FlightContext context) {
    this.entrySeconds = entrySeconds;
    this.pitchKickAngleRad = pitchKickAngleRad;
    this.launchAzimuth = launchAzimuth;
    this.interstageCoastDuration = interstageCoastDuration;
    this.commandedPlane = commandedPlane;
    this.context = context;
    this.activeStage = vehicle.resolveActiveStage(entryMass);
    ActiveStageInfo afterFirstJettison =
        vehicle.resolveActiveStage(activeStage.massAfterJettison());
    // A parallel block whose boosters run dry first leaves the core burning alone, so the ascent
    // gains a phase and the stage flying the second burn is one entry higher.
    boolean corePhase =
        activeStage.role() == StageRole.BOOSTER && afterFirstJettison.role() == StageRole.CORE;
    this.coreStage = corePhase ? afterFirstJettison : null;
    this.nextStage =
        corePhase
            ? vehicle.resolveActiveStage(afterFirstJettison.massAfterJettison())
            : afterFirstJettison;
    this.burn1Duration = burnToDepletion(activeStage, entrySeconds, entryMass);
    this.coreBurnDuration =
        corePhase
            ? burnToDepletion(
                coreStage, entrySeconds + burn1Duration, activeStage.massAfterJettison())
            : 0.0;
  }

  /**
   * Decodes raw optimization variables into the fully dated ascent schedule. The burn durations are
   * derived from the propellant remaining at gravity turn entry, and every date the ascent hangs
   * off is fixed here — this is the single place they are computed, which is what lets the ascent
   * be flown either as one propagation or as three phases without drifting.
   *
   * @param entryState the state at gravity turn entry; only its date is read, and the pitch kick
   *     preserves it, so the pre-kick and kicked states give the same plan
   * @param variables the raw optimization variable array (transitionTime, exponent)
   * @return the ascent plan
   */
  public AscentPlan plan(SpacecraftState entryState, double[] variables) {
    double transitionTime = variables[0];
    double exponent = variables[1];

    // A MECO below staging completion commands the core off early instead of running it to
    // depletion — the optimizer's only lever to lower an over-delivered apogee. The full burn is
    // kept bit-for-bit at or above staging completion: the shortfall is zero there, so subtracting
    // it leaves the full burn untouched. Once the shortfall reaches the full burn, the clamp gives
    // a zero core burn, and getStagingFloor() keeps the search above that.
    double flownCoreBurn = coreBurnDuration;
    if (coreStage != null) {
      double stagingShortfall = FastMath.max(0.0, getStagingCompleteTime() - transitionTime);
      flownCoreBurn = FastMath.max(0.0, coreBurnDuration - stagingShortfall);
    }

    // Burn2 duration after every launcher jettison and the interstage coast, until transitionTime
    double burn2Duration = FastMath.max(0.0, transitionTime - getStagingCompleteTime());

    return new AscentPlan(
        entryState.getDate().shiftedBy(-entrySeconds),
        entryState.getDate(),
        transitionTime,
        exponent,
        burn1Duration,
        flownCoreBurn,
        interstageCoastDuration,
        burn2Duration,
        maxStepSeconds(),
        activeStage,
        coreStage,
        nextStage,
        commandedPlaneNormal(entryState));
  }

  /**
   * The unit normal of the plane this ascent pushes in, or {@code null} when none is commanded.
   *
   * <p>Built once, at the kick, from the site {@code r₀} and the commanded azimuth:
   *
   * <pre>
   *   û_A = cos A · n̂ + sin A · ê        the direction the orbit must leave the site in
   *   Δv  = √(μ / r₀) · û_A − ω × r₀     the speed left to give, the ground giving its own
   *   ĥ   = (r₀ × Δv).normalize()        the normal of the plane the thrust stays in
   * </pre>
   *
   * <p><b>That plane is not the target plane, and it must not be.</b> The thrust never leaves it,
   * so a thrust held in the target plane could not cancel the speed the Earth's rotation gives
   * across it: up to 463 m/s for a polar launch from Kourou, which a later burn would then pay for.
   * Pushing slightly off the target plane cancels it during the climb.
   *
   * <p>Only the <em>position</em> of the entry state is read, and the pitch kick preserves it, so
   * the pre-kick and post-kick states yield the same plane — which is what lets the optimize pass
   * (which plans from the pre-kick state) and the replay pass (which plans from the kicked one) fly
   * the same ascent.
   */
  private Vector3D commandedPlaneNormal(SpacecraftState entryState) {
    if (!commandedPlane) {
      return null;
    }
    Vector3D site = entryState.getPosition();
    double circularSpeed = FastMath.sqrt(entryState.getOrbit().getMu() / site.getNorm());
    Vector3D orbital =
        new Vector3D(circularSpeed, Physics.localHorizontalDirection(site, launchAzimuth));
    Vector3D toGive = orbital.subtract(Vector3D.crossProduct(EARTH_ROTATION, site));
    return Vector3D.crossProduct(site, toGive).normalize();
  }

  /**
   * Applies the initial pitch kick to the spacecraft state, marking the entry into the gravity
   * turn. The kick rotates the velocity vector by the configured pitch angle along the launch
   * azimuth.
   *
   * @param state the spacecraft state before the pitch kick
   * @return the spacecraft state after the pitch kick has been applied
   */
  public SpacecraftState applyKick(SpacecraftState state) {
    return Physics.applyPitchKick(state, pitchKickAngleRad, launchAzimuth);
  }

  /**
   * Configures the given propagator with the gravity turn thrust maneuver and MECO event. This is
   * THE single source of truth for gravity turn configuration.
   *
   * @param propagator the propagator to configure
   * @param plan the ascent plan produced by {@link #plan}
   */
  public void configure(NumericalPropagator propagator, AscentPlan plan) {
    if (plan.hasCorePhase()) {
      throw new OrbitlabException(
          "the single-propagator gravity turn cannot fly a parallel block: it plants the jettison"
              + " inside the burn and knows two burns, not three. Teaching it the core-only phase"
              + " would duplicate the five-phase chain in a second place, which is what"
              + " AscentChainPropagation exists to prevent");
    }
    GravityTurnAttitudeProvider attitudeProvider =
        new GravityTurnAttitudeProvider(
            plan.kickDate(), plan.transitionTime(), plan.exponent(), plan.commandedPlaneNormal());
    propagator.setAttitudeProvider(attitudeProvider);

    // Burn 1 — active stage propulsion, flame-out semantics: the engine thrusts
    // until stage 1's depletion floor instead of a date window. The analytic burn1Duration remains
    // the schedule prediction for the jettison and burn 2 dates below.
    Maneuver burn1 =
        new Maneuver(
            null,
            new DepletionStopTrigger(plan.firstIgnitionDate(), plan.firstStage().depletionFloor()),
            new ThrottledPropulsionModel(
                plan.firstStage(), plan.liftoffDate(), context, "GT-burn1"));
    propagator.addForceModel(burn1);

    // Jettison — mass drops to the reference mass of all stages above
    double massAfterJettison = plan.massAfterJettison();
    DateDetector jettisonDetector =
        new DateDetector(plan.jettisonDate())
            .withHandler(
                new EventHandler() {
                  @Override
                  public Action eventOccurred(
                      SpacecraftState s, EventDetector detector, boolean increasing) {
                    return Action.RESET_STATE;
                  }

                  @Override
                  public SpacecraftState resetState(
                      EventDetector detector, SpacecraftState oldState) {
                    return oldState.withMass(massAfterJettison);
                  }
                });
    propagator.addEventDetector(jettisonDetector);
    // Burn 2 — next stage propulsion (after jettison and interstage coast)
    PropulsionSystem propulsion2 = plan.secondStage().propulsion();
    ConstantThrustManeuver burn2 =
        new ConstantThrustManeuver(
            plan.secondIgnitionDate(),
            plan.burn2Duration(),
            propulsion2.thrust(),
            propulsion2.isp(),
            Vector3D.PLUS_I);
    propagator.addForceModel(burn2);
  }

  /**
   * Returns the depletion floor guarding this maneuver: the post-jettison stack floor. A single
   * detector at this floor covers both burns — during burn 1 the mass stays above stage 1's own
   * floor, which is above this one. Burn 2's window is transition-time-driven, not fuel-capped, so
   * this is where a wrong mass accounting would burn nonexistent propellant.
   */
  public double getDepletionFloor() {
    return nextStage.depletionFloor();
  }

  /**
   * Integrator max step keeping the late-ignition invariant for this maneuver. Burn 2 (the next
   * stage) ignites after the interstage coast, so a coast-sized trial step at its ignition mass
   * ({@link ActiveStageInfo#massAfterJettison()}, the full post-jettison stack) must not drive the
   * mass negative. Burn 1 fires immediately (no preceding coast, so no late-ignition hazard) and is
   * excluded. See {@link OrekitService#burnLimitedMaxStep}.
   *
   * @return the integrator max step in seconds
   */
  public double maxStepSeconds() {
    PropulsionSystem propulsion2 = nextStage.propulsion();
    // Mass at second ignition: whatever the last launcher jettison leaves behind, which is the
    // core's jettison when there is a core-only phase and the block's otherwise.
    ActiveStageInfo lastJettisoned = coreStage == null ? activeStage : coreStage;
    OrekitService.BurnSpec secondBurn =
        new OrekitService.BurnSpec(
            propulsion2.thrust(), propulsion2.isp(), lastJettisoned.massAfterJettison());
    if (coreStage == null) {
      return OrekitService.burnLimitedMaxStep(secondBurn);
    }
    PropulsionSystem corePropulsion = coreStage.propulsion();
    return OrekitService.burnLimitedMaxStep(
        secondBurn,
        new OrekitService.BurnSpec(
            corePropulsion.thrust(), corePropulsion.isp(), activeStage.massAfterJettison()));
  }

  /**
   * Propagates the trajectory for optimization purposes (creates its own propagator). Returns a
   * penalizing fallback state on error.
   */
  public SpacecraftState propagateForOptimization(
      SpacecraftState initialState, double[] variables) {
    SpacecraftState kickedState = applyKick(initialState);
    AscentPlan plan = plan(kickedState, variables);

    NumericalPropagator propagator =
        OrekitService.get().createOptimizationPropagator(context, plan.maxStepSeconds());
    propagator.setInitialState(kickedState);
    configure(propagator, plan);
    // Quiet guard: infeasible candidates crossing the floor are truncated (and thus penalized by
    // the cost function) instead of burning nonexistent propellant.
    DepletionGuard.armQuiet(propagator, getDepletionFloor());
    // Same rationale one level down: a candidate whose turn is too aggressive flies back into the
    // ground.
    ReentryGuard.armQuiet(propagator, context.gravity());
    AbsoluteDate endDate = plan.mecoDate();

    try {
      return propagator.propagate(endDate);
    } catch (Exception e) {
      logger.debug("Gravity turn propagation failed (penalty applied): {}", e.getMessage());
      return kickedState; // penalty
    }
  }

  /**
   * Returns the duration of burn 1, computed from the propellant remaining in the active stage at
   * gravity turn entry. The first stage fires until propellant exhaustion, along the throttle
   * program of the launcher.
   *
   * @return the burn 1 duration in seconds
   */
  public double getBurn1Duration() {
    return burn1Duration;
  }

  /**
   * Returns the duration of the core-only burn, zero when there is none. The core ignites at the
   * mass the booster jettison leaves behind and fires to its own depletion floor, at the full
   * thrust it recovers once the boosters are gone or below it if the throttle program says so.
   *
   * @return the core burn duration in seconds
   */
  public double getCoreBurnDuration() {
    return coreBurnDuration;
  }

  private static double burnToDepletion(ActiveStageInfo stage, double seconds, double mass) {
    return stage.burnDuration(seconds, mass, stage.remainingFuel(mass));
  }

  /**
   * How long the upper stage could burn if it emptied its tanks, in seconds.
   *
   * <p>{@code GravityTurnProblem} dates its search with it: the MECO it starts from, the first step
   * it takes and the latest MECO it may fly are all fractions of this burn.
   *
   * @return the upper stage's full-tank burn duration in seconds
   */
  public double getUpperStageBurnCapacity() {
    PropulsionSystem propulsion = nextStage.propulsion();
    double massFlow = propulsion.thrust() / (propulsion.isp() * Constants.G0_STANDARD_GRAVITY);
    return nextStage.vehicle().propellantLoad() / massFlow;
  }

  /**
   * Earliest MECO that still completes first-stage staging: burn 1 run to depletion plus the
   * interstage settling coast. Burn 2 has zero duration exactly at this time.
   *
   * <p><b>It used to be a safety invariant.</b> While the jettison was a {@link DateDetector}
   * inside {@link #configure}, a transition time below this value ended the propagation before the
   * detector fired: burn 1 truncated, the first stage never dropped, and it stayed active for every
   * downstream phase — silent and knife-edge, on the GEO profile the search once settled at 149.6 s
   * against a 150.0 s burn 1, stranding 3.3 t in S1, after which the "S2 separation" jettisoned S1
   * in its place and S2 flew the payload kick motor's burns. The ascent now drops the stage in a
   * phase of its own, so that cannot happen.
   *
   * <p>What remains below this value is, for a launcher without a core-only phase, a region where
   * the transition time controls nothing: every candidate flies the same ascent and ends at the
   * same jettison coast. See {@link #getStagingFloor()}.
   *
   * @return the earliest transition time that completes staging, in seconds
   */
  public double getStagingCompleteTime() {
    double corePhase =
        coreStage == null ? 0.0 : AscentPlan.BOOSTER_SEPARATION_COAST + getCoreBurnDuration();
    return getBurn1Duration() + corePhase + interstageCoastDuration;
  }

  /**
   * The MECO floor below which the schedule is degenerate, and which the search never goes below.
   *
   * <p>With a commandable core it is <b>below</b> {@link #getStagingCompleteTime()} by the whole
   * core burn: a MECO between the two commands an early core cutoff ({@link #plan}), so that region
   * is a live lever rather than a plateau. Only below this floor does the core never fire. A
   * launcher with no core-only phase has staging completion as its floor.
   *
   * @return the earliest non-degenerate transition time, in seconds
   */
  public double getStagingFloor() {
    if (coreStage == null) {
      return getStagingCompleteTime();
    }
    return getStagingCompleteTime() - getCoreBurnDuration();
  }

  /**
   * The atmosphere this ascent climbs through, the very one its drag is computed against.
   *
   * @return the atmosphere, empty in vacuum and around a body that has none
   */
  public Optional<Atmosphere> atmosphere() {
    if (!context.hasDrag()) {
      return Optional.empty();
    }
    return Optional.ofNullable(
        OrekitService.get().atmosphere(context.drag().model(), context.gravity()));
  }
}
