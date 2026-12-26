package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.detector.MinAltitudeTracker;
import com.smousseur.orbitlab.simulation.mission.detector.PeakDynamicPressureTracker;
import com.smousseur.orbitlab.simulation.mission.maneuver.GravityTurnManeuver;
import com.smousseur.orbitlab.simulation.mission.runtime.StageChainRunner;
import com.smousseur.orbitlab.simulation.mission.stage.StageSeparationStage;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.GravityTurnBurnStage.AscentInstrumentation;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.orekit.propagation.SpacecraftState;

/**
 * Flies a gravity-turn candidate as the three explicit ascent phases, through the very {@link
 * StageChainRunner} the ephemeris pass uses.
 *
 * <p><b>This is the point of the split</b>. As long as the optimize pass built one propagator for
 * the whole turn while the ephemeris pass walked stage by stage, the two passes saw different
 * sequences of integrator restarts and were free to drift apart — the divergence closed by bilan 11
 * §3.9. One traversal, used by both, cannot drift.
 *
 * <p><b>Nothing is shared between evaluations.</b> CMA-ES explores in parallel, so each {@link
 * #propagate} builds its own plan reference, its own three phases, its own trackers and its own
 * jettison recorder, and only reads immutable state from the mission (its vehicle). The trackers
 * and the jettisons are handed back per thread, the same contract the single-propagator path used
 * for the altitude tracker.
 */
public final class AscentChainPropagation implements AscentPropagation {

  private final GravityTurnFirstBurnStage firstBurn;
  private final GravityTurnManeuver maneuver;
  private final Mission mission;

  // Read by GravityTurnProblem#computeCost on the thread that just propagated, exactly as
  // GravityTurnManeuver#lastAltitudeTracker is on the single-propagator path.
  private final ThreadLocal<MinAltitudeTracker> lastAltitudeTracker = new ThreadLocal<>();
  private final ThreadLocal<JettisonRecorder> lastJettisons = new ThreadLocal<>();
  private final ThreadLocal<PeakDynamicPressureTracker> lastPressure = new ThreadLocal<>();

  /**
   * Creates the chain-based propagation of one gravity-turn problem.
   *
   * @param firstBurn the phase owning the ascent; used as the template of the per-evaluation chain
   * @param maneuver the maneuver decoding the CMA-ES variables into a dated plan
   * @param mission the parent mission, read for its vehicle
   */
  public AscentChainPropagation(
      GravityTurnFirstBurnStage firstBurn, GravityTurnManeuver maneuver, Mission mission) {
    this.firstBurn = Objects.requireNonNull(firstBurn, "firstBurn");
    this.maneuver = Objects.requireNonNull(maneuver, "maneuver");
    this.mission = Objects.requireNonNull(mission, "mission");
  }

  @Override
  public SpacecraftState propagate(SpacecraftState entryState, double[] variables) {
    MinAltitudeTracker tracker = new MinAltitudeTracker(0.0, Double.POSITIVE_INFINITY);
    lastAltitudeTracker.set(tracker);
    JettisonRecorder recorder = new JettisonRecorder(mission.getVehicle());
    lastJettisons.set(recorder);
    PeakDynamicPressureTracker pressure =
        maneuver.atmosphere().map(PeakDynamicPressureTracker::new).orElse(null);
    lastPressure.set(pressure);

    AscentInstrumentation instrumentation = AscentInstrumentation.optimizing(tracker);
    if (pressure != null) {
      instrumentation = instrumentation.recording(pressure);
    }
    AscentPlanRef planRef = new AscentPlanRef();
    // The plan is derived from the pre-kick entry state: the pitch kick preserves the date, so the
    // phase applying it later lands on exactly these dates.
    planRef.set(maneuver.plan(entryState, variables));

    return StageChainRunner.plain(recorder)
        .run(
            firstBurn.optimizationChain(mission.getVehicle(), planRef, instrumentation),
            entryState,
            mission);
  }

  @Override
  public MinAltitudeTracker lastAltitudeTracker() {
    return lastAltitudeTracker.get();
  }

  @Override
  public List<AscentJettison> lastJettisons() {
    JettisonRecorder recorder = lastJettisons.get();
    return recorder == null ? List.of() : recorder.jettisons();
  }

  @Override
  public double lastPeakDynamicPressure() {
    PeakDynamicPressureTracker pressure = lastPressure.get();
    return pressure == null ? 0.0 : pressure.peak();
  }

  /**
   * Records the stages one candidate drops, by the rule the ephemeris pass draws its debris with
   * ({@code MissionEphemerisGenerator}): at each separation, the stack's state at the end of the
   * preceding phase is the dropped stage's initial state, and the stack resolves the role the
   * dropped stage held at that mass. A separation that sheds no mass, or whose stage the stack
   * cannot name, records nothing — the same separations the ephemeris pass draws no debris for.
   */
  static final class JettisonRecorder implements StageChainRunner.StageListener {
    private final Vehicle vehicle;
    private final List<AscentJettison> jettisons = new ArrayList<>();
    private SpacecraftState previousStageFinalState;

    /**
     * @param vehicle the stack the candidate flies, which resolves the role of a dropped stage
     */
    JettisonRecorder(Vehicle vehicle) {
      this.vehicle = Objects.requireNonNull(vehicle, "vehicle");
    }

    @Override
    public void onStageEnd(StageChainRunner.StageRun run) {
      if (previousStageFinalState != null && run.stage() instanceof StageSeparationStage) {
        record(previousStageFinalState, run.entryState());
      }
      previousStageFinalState = run.finalState();
    }

    private void record(SpacecraftState preJettison, SpacecraftState postJettison) {
      if (!(preJettison.getMass() - postJettison.getMass() > 0.0)) {
        return;
      }
      StageRole role = vehicle.resolveActiveStage(preJettison.getMass()).role();
      if (role != null) {
        jettisons.add(new AscentJettison(role, preJettison));
      }
    }

    /** The jettisons recorded so far, in the order they happened. */
    List<AscentJettison> jettisons() {
      return List.copyOf(jettisons);
    }
  }
}
