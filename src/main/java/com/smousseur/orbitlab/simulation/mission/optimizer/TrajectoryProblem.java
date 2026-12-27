package com.smousseur.orbitlab.simulation.mission.optimizer;

import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressListener;

/**
 * A stage problem solved by CMA-ES: what it adds to {@link StageProblem} is what that search asks
 * for, a cost it may stop at, a guess to start from and the scale to explore around it.
 */
public interface TrajectoryProblem extends StageProblem {

  @Override
  default TrajectoryOptimizer optimizer(
      int maxEvaluations, long seed, MissionProgressListener progress) {
    return new CMAESTrajectoryOptimizer(this, maxEvaluations, seed, progress);
  }

  /**
   * Gets acceptable threshold below which we consider the solution acceptable
   *
   * @return the acceptable cost
   */
  default double getAcceptableCost() {
    return 0.1;
  }

  /** Total number of optimization variables. For a multi-arc problem: numArcs × paramsPerArc. */
  int getNumVariables();

  /**
   * Builds the initial guess in the unconstrained space. The returned vector has exactly {@link
   * #getNumVariables()} elements.
   *
   * @return initial variables (unconstrained space, values from -∞ to +∞)
   */
  double[] buildInitialGuess();

  /**
   * Returns a pure analytical seed (e.g., Hohmann transfer) used by the optimizer to force at least
   * one exploration run to start from the closed-form physical solution. Returns an empty array
   * when no analytical solution is available for this problem.
   *
   * @return the analytical parameter vector, empty when there is none
   */
  default double[] buildAnalyticalSeed() {
    return new double[0];
  }

  /** Initial standard deviation (sigma) for each parameter (CMA-ES exploration). */
  double[] getInitialSigma();

  /**
   * Lower bounds for a specific retry attempt. Default returns {@link #getLowerBounds()}, ignoring
   * the attempt index and the previous best vector. Problems may override to relax bounds on retry
   * when the previous attempt landed against a saturated bound.
   *
   * @param attempt the zero-based attempt index (0 is the initial run, ≥1 are retries)
   * @param previousBestVars the best vector from the failed previous attempt, or {@code null} when
   *     {@code attempt == 0}
   */
  default double[] getLowerBoundsForAttempt(int attempt, double[] previousBestVars) {
    return getLowerBounds();
  }

  /**
   * Upper bounds for a specific retry attempt. Default returns {@link #getUpperBounds()}; see
   * {@link #getLowerBoundsForAttempt(int, double[])}.
   */
  default double[] getUpperBoundsForAttempt(int attempt, double[] previousBestVars) {
    return getUpperBounds();
  }

  /**
   * Initial sigma for a specific retry attempt. Default returns {@link #getInitialSigma()};
   * problems that relax bounds on retry should also override this so the exploration scale tracks
   * the new box width.
   */
  default double[] getInitialSigmaForAttempt(int attempt, double[] previousBestVars) {
    return getInitialSigma();
  }
}
