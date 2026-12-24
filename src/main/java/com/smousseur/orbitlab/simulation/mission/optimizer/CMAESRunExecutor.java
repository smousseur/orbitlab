package com.smousseur.orbitlab.simulation.mission.optimizer;

import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressListener;
import java.util.Arrays;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hipparchus.analysis.MultivariateFunction;
import org.hipparchus.optim.InitialGuess;
import org.hipparchus.optim.MaxEval;
import org.hipparchus.optim.SimpleBounds;
import org.hipparchus.optim.nonlinear.scalar.GoalType;
import org.hipparchus.optim.nonlinear.scalar.ObjectiveFunction;
import org.hipparchus.random.MersenneTwister;
import org.hipparchus.util.MathArrays;
import org.orekit.propagation.SpacecraftState;

/**
 * Executes a single CMA-ES optimization run for a {@link TrajectoryProblem}.
 *
 * <p>Wraps objective function evaluation (with exception penalty), CMAESOptimizer construction, and
 * result capture. Delegates convergence decisions to {@link AdaptiveConvergenceChecker}. The
 * candidates of a generation are evaluated in parallel on the {@link OptimizerThreadPool}.
 *
 * <p>A run always goes to its own end (checker convergence or budget exhaustion), even once it has
 * crossed the problem's acceptable cost: a good analytical seed can start below that cost, and
 * claiming victory there would end the search without any optimization having happened (observed:
 * the transfer stage returning its Hohmann seed verbatim, angles unexplored).
 */
final class CMAESRunExecutor {

  private static final Logger logger = LogManager.getLogger(CMAESRunExecutor.class);

  static final double EXCEPTION_PENALTY_COST = 1e10;

  /**
   * Result of a single CMA-ES optimization run.
   *
   * @param bestVariables the parameter vector that produced the lowest cost
   * @param bestCost the lowest cost value achieved during the run
   * @param evaluations the number of objective function evaluations performed
   */
  record RunResult(double[] bestVariables, double bestCost, int evaluations) {}

  /**
   * The best candidate of a run, whatever the order in which the evaluation threads offer them. Of
   * two candidates with the same cost, the one nearer to the start point is kept: keeping the first
   * one offered would let the scheduling of the threads choose the solution on a plateau.
   */
  private static final class BestCandidate {
    private final double[] startPoint;
    private double[] variables;
    private double cost = Double.MAX_VALUE;

    private BestCandidate(double[] startPoint) {
      this.startPoint = startPoint.clone();
      this.variables = this.startPoint;
    }

    private synchronized void offer(double[] candidate, double candidateCost) {
      if (candidateCost < cost || candidateCost == cost && comesFirst(candidate)) {
        variables = candidate.clone();
        cost = candidateCost;
      }
    }

    private boolean comesFirst(double[] candidate) {
      int byDistance =
          Double.compare(
              MathArrays.distance(candidate, startPoint),
              MathArrays.distance(variables, startPoint));
      return byDistance < 0 || byDistance == 0 && Arrays.compare(candidate, variables) < 0;
    }

    private synchronized RunResult toResult(int evaluations) {
      return new RunResult(variables.clone(), cost, evaluations);
    }
  }

  private final TrajectoryProblem problem;
  private final double stopFitness;
  private final double absoluteTolerance;
  private final double relativeTolerance;
  private final MissionProgressListener progress;

  /**
   * Creates a new executor for running CMA-ES optimization passes.
   *
   * @param problem the trajectory problem defining the objective function and bounds
   * @param stopFitness fitness value at which the optimizer stops immediately
   * @param absoluteTolerance absolute convergence tolerance
   * @param relativeTolerance relative convergence tolerance
   * @param progress the sink counting evaluations, or {@code null}. Called from every evaluation
   *     thread, which is why the objective wrapper below is the only place it is invoked from: it
   *     is the single point every candidate goes through.
   */
  CMAESRunExecutor(
      TrajectoryProblem problem,
      double stopFitness,
      double absoluteTolerance,
      double relativeTolerance,
      MissionProgressListener progress) {
    this.problem = problem;
    this.stopFitness = stopFitness;
    this.absoluteTolerance = absoluteTolerance;
    this.relativeTolerance = relativeTolerance;
    this.progress = progress;
  }

  /**
   * Runs a single CMA-ES pass with the given configuration.
   *
   * <p>The objective function wraps the problem's propagation and cost computation, assigning a
   * large penalty cost when exceptions occur or when the cost is NaN/Infinite.
   *
   * @param startPoint initial parameter vector for the optimization
   * @param sigma initial standard deviations for each parameter dimension
   * @param lower lower bounds of the search box for this attempt
   * @param upper upper bounds of the search box for this attempt. Taken from the caller rather than
   *     re-read off the problem: {@code CMAESTrajectoryOptimizer} may widen the box on a retry
   *     ({@code TrajectoryProblem.getUpperBoundsForAttempt}), and reading {@code
   *     problem.getUpperBounds()} here silently confined every retry to the base box while the
   *     sigma and the start points were already sized on the widened one — start points that then
   *     fell outside the box CMA-ES was given, which rejects them before the first evaluation
   *     (observed 2026-08-22: two exploration runs out of six returning {@code Double.MAX_VALUE}
   *     with zero evaluations)
   * @param populationSize CMA-ES population size per generation
   * @param maxEvals maximum number of objective function evaluations
   * @param earlyKill if true, the convergence checker will kill runs stuck in bad basins
   * @param seed seed for the MersenneTwister driving CMA-ES sampling
   * @return the result containing the best parameters, cost, and evaluation count
   */
  RunResult execute(
      double[] startPoint,
      double[] sigma,
      double[] lower,
      double[] upper,
      int populationSize,
      int maxEvals,
      boolean earlyKill,
      long seed) {

    BestCandidate best = new BestCandidate(startPoint);
    double acceptableCost = problem.getAcceptableCost();

    MultivariateFunction objectiveFunction =
        candidate -> {
          if (progress != null) {
            progress.onEvaluation();
          }
          try {
            SpacecraftState state = problem.propagate(candidate);
            double cost = problem.computeCost(state);
            if (Double.isNaN(cost) || Double.isInfinite(cost)) {
              return EXCEPTION_PENALTY_COST;
            }
            best.offer(candidate, cost);
            return cost;
          } catch (Exception e) {
            best.offer(candidate, EXCEPTION_PENALTY_COST);
            return EXCEPTION_PENALTY_COST;
          }
        };

    AdaptiveConvergenceChecker checker =
        new AdaptiveConvergenceChecker(
            earlyKill, acceptableCost, absoluteTolerance, relativeTolerance);

    // stopFitness stays the configured value on purpose: flooring it at the acceptable cost
    // would stop a well-seeded run at its start point (an analytical seed can already sit below
    // the acceptable cost) before any optimization happened. Per-run termination belongs to the
    // convergence checker.
    ParallelCMAESOptimizer optimizer =
        new ParallelCMAESOptimizer(
            maxEvals,
            stopFitness,
            true,
            0,
            0,
            new MersenneTwister(seed),
            false,
            checker,
            objectiveFunction,
            OptimizerThreadPool.get());

    try {
      optimizer.optimize(
          new MaxEval(maxEvals),
          new ObjectiveFunction(objectiveFunction),
          GoalType.MINIMIZE,
          new InitialGuess(startPoint),
          new ParallelCMAESOptimizer.Sigma(sigma),
          new ParallelCMAESOptimizer.PopulationSize(populationSize),
          new SimpleBounds(lower, upper));
    } catch (org.hipparchus.exception.MathRuntimeException e) {
      // Budget exhausted (TooManyEvaluationsException) or numerical issue — use best found so far
      logger.debug("CMA-ES run ended early: {}", e.getMessage());
    }

    return best.toResult(optimizer.getEvaluations());
  }
}
