package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import com.smousseur.orbitlab.simulation.mission.detector.MinAltitudeTracker;
import java.util.List;
import org.orekit.propagation.SpacecraftState;

/**
 * How the gravity-turn optimization problem flies a candidate:
 *
 * <ul>
 *   <li>{@link AscentChainPropagation} — the three explicit phases flown through {@code
 *       StageChainRunner}, i.e. the very chain the ephemeris pass replays. <b>This is what every
 *       mission uses.</b>
 *   <li>{@link
 *       com.smousseur.orbitlab.simulation.mission.maneuver.GravityTurnManeuver#asPropagation} — the
 *       pre-split single propagator carrying burn 1, the jettison detector and burn 2. Kept as the
 *       numeric reference the migration's non-regression fixtures compare against.
 * </ul>
 *
 * <p>Injecting the strategy is what let the split land in two commits rather than one: the phases
 * and their optimize path were built and measured while the missions still flew the old stage, so
 * no single step changed both the structure and the trajectory.
 *
 * <p><b>Concurrency.</b> CMA-ES explores in parallel, so implementations must tolerate concurrent
 * {@link #propagate} calls and must report {@link #lastAltitudeTracker()}, {@link #lastJettisons()}
 * and {@link #lastPeakDynamicPressure()} per thread.
 */
public interface AscentPropagation {

  /**
   * Flies one candidate from gravity-turn entry to MECO, returning a penalizing state (in practice
   * the entry state, so the cost function sees ~zero elapsed time) when the propagation fails.
   *
   * @param entryState the pre-kick state at gravity-turn entry
   * @param variables the raw CMA-ES variables (transitionTime, exponent)
   * @return the state at MECO, or a penalty state
   */
  SpacecraftState propagate(SpacecraftState entryState, double[] variables);

  /**
   * Returns the altitude tracker of the most recent {@link #propagate} on the calling thread, or
   * {@code null} if this thread has flown nothing yet. The cost function reads it to grade a
   * trajectory that dipped underground instead of returning a flat penalty.
   *
   * @return the tracker, or {@code null}
   */
  MinAltitudeTracker lastAltitudeTracker();

  /**
   * Returns the stages dropped by the most recent {@link #propagate} on the calling thread, in the
   * order they were dropped. The cost function reads them to grade where each dropped stage is
   * left.
   *
   * <p>Empty by default: an implementation that does not observe its jettisons reports none, and
   * the cost function then charges nothing for them. The pre-split single propagator is such an
   * implementation.
   *
   * @return the jettisons, empty if this thread has flown nothing yet or none was recorded
   */
  default List<AscentJettison> lastJettisons() {
    return List.of();
  }

  /**
   * Returns the highest dynamic pressure met by the most recent {@link #propagate} on the calling
   * thread. The cost function reads it to charge an ascent that exceeds what its launcher stands.
   *
   * <p>Zero by default, which is charged nothing: it is the answer of an ascent flown in vacuum,
   * and of an implementation that does not observe the pressure. The pre-split single propagator is
   * such an implementation.
   *
   * @return the peak dynamic pressure (Pa), zero if this thread has flown nothing yet
   */
  default double lastPeakDynamicPressure() {
    return 0.0;
  }
}
