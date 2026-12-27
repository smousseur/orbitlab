package com.smousseur.orbitlab.simulation.mission.optimizer;

import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressListener;
import org.orekit.propagation.SpacecraftState;

/**
 * What an optimizable stage has to solve: variables to find within a box, the flight they make, the
 * cost that grades it, and the search that finds them.
 *
 * <p>{@link #propagate} never throws because a trajectory went wrong: it returns a state {@link
 * #computeCost} recognizes and charges for. The only exception it lets out is the one that stops
 * the computation.
 */
public interface StageProblem {

  /** Lower bounds for each parameter. */
  double[] getLowerBounds();

  /** Upper bounds for each parameter. */
  double[] getUpperBounds();

  /**
   * Propagates the trajectory from the initial state using the given variables.
   *
   * <p>Responsibilities:
   *
   * <ul>
   *   <li>Decode the variables into physical parameters
   *   <li>Configure the numerical propagator
   *   <li>Add force models (gravity, thrust, etc.)
   *   <li>Propagate to the target date
   *   <li>In case of error: return a penalizing fallback state
   * </ul>
   *
   * @param variables the parameter vector
   * @return final spacecraft state, never null
   */
  SpacecraftState propagate(double[] variables);

  /**
   * Computes the scalar cost of the trajectory {@link #propagate} just flew on this thread.
   *
   * @param state the final state it returned
   * @return the cost, the lower the better
   */
  double computeCost(SpacecraftState state);

  /**
   * The search this problem is solved with.
   *
   * @param maxEvaluations the most trajectories it may fly
   * @param seed what its randomness is drawn from, ignored by a search that has none
   * @param progress the sink told how the search advances, or {@code null}
   * @return the search, not started
   */
  TrajectoryOptimizer optimizer(int maxEvaluations, long seed, MissionProgressListener progress);
}
