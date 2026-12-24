package com.smousseur.orbitlab.simulation.mission.optimizer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;

/**
 * Verifies the retry wrapper of {@link CMAESTrajectoryOptimizer} using mock {@link
 * TrajectoryProblem} implementations. No Orekit data, propagator, or {@link SpacecraftState} is
 * exercised — the mocks return {@code null} states and arbitrary scalar costs.
 *
 * <p>Three scenarios:
 *
 * <ol>
 *   <li>A trap problem whose cost is artificially flat-bad on the first attempt and well-behaved
 *       afterwards: the optimizer must trigger a retry and succeed below the acceptable cost.
 *   <li>A simple convex problem solved on the first attempt: the optimizer must NOT retry.
 *   <li>A plateau problem whose cost is constant on every attempt: the first retry must still run
 *       (it is the escape mechanism), but plateau detection must skip the remaining retries.
 * </ol>
 */
class CMAESTrajectoryOptimizerRetryTest {

  /** Acceptable cost shared by both problems — chosen well below typical convex residuals. */
  private static final double ACCEPTABLE_COST = 0.01;

  /**
   * A problem that traps the very first attempt at a constant cost above the acceptable threshold,
   * then exposes a real distance-to-origin cost on subsequent attempts.
   *
   * <p>"Pass" detection leverages the optimizer contract: {@link #buildInitialGuess()} is called
   * exactly once per single pass (and an additional time per retry by {@code
   * buildSeededStartPoints}). Counting calls therefore distinguishes the first attempt (passCount
   * == 1) from any retry (passCount &ge; 2).
   */
  static final class TrapThenConvexProblem implements TrajectoryProblem {
    private int passCount = 0;
    private final ThreadLocal<double[]> lastVars = ThreadLocal.withInitial(() -> new double[2]);

    int passCount() {
      return passCount;
    }

    @Override
    public double getAcceptableCost() {
      return ACCEPTABLE_COST;
    }

    @Override
    public int getNumVariables() {
      return 2;
    }

    @Override
    public double[] buildInitialGuess() {
      passCount++;
      return new double[] {0.5, 0.5};
    }

    @Override
    public double[] getLowerBounds() {
      return new double[] {-1.0, -1.0};
    }

    @Override
    public double[] getUpperBounds() {
      return new double[] {1.0, 1.0};
    }

    @Override
    public double[] getInitialSigma() {
      return new double[] {0.6, 0.6};
    }

    @Override
    public SpacecraftState propagate(double[] variables) {
      lastVars.set(variables.clone());
      return null;
    }

    @Override
    public double computeCost(SpacecraftState state) {
      if (passCount <= 1) {
        return 0.5;
      }
      double[] vars = lastVars.get();
      return vars[0] * vars[0] + vars[1] * vars[1];
    }
  }

  /** Convex distance-to-origin problem, solvable on the first attempt without any retry. */
  static final class ConvexProblem implements TrajectoryProblem {
    private int passCount = 0;
    private final ThreadLocal<double[]> lastVars = ThreadLocal.withInitial(() -> new double[2]);

    int passCount() {
      return passCount;
    }

    @Override
    public double getAcceptableCost() {
      return ACCEPTABLE_COST;
    }

    @Override
    public int getNumVariables() {
      return 2;
    }

    @Override
    public double[] buildInitialGuess() {
      passCount++;
      return new double[] {0.4, 0.4};
    }

    @Override
    public double[] getLowerBounds() {
      return new double[] {-1.0, -1.0};
    }

    @Override
    public double[] getUpperBounds() {
      return new double[] {1.0, 1.0};
    }

    @Override
    public double[] getInitialSigma() {
      return new double[] {0.6, 0.6};
    }

    @Override
    public SpacecraftState propagate(double[] variables) {
      lastVars.set(variables.clone());
      return null;
    }

    @Override
    public double computeCost(SpacecraftState state) {
      double[] vars = lastVars.get();
      return vars[0] * vars[0] + vars[1] * vars[1];
    }
  }

  /** A problem stuck at a constant cost above the acceptable threshold on every attempt. */
  static final class PlateauProblem implements TrajectoryProblem {
    private int passCount = 0;

    int passCount() {
      return passCount;
    }

    @Override
    public double getAcceptableCost() {
      return ACCEPTABLE_COST;
    }

    @Override
    public int getNumVariables() {
      return 2;
    }

    @Override
    public double[] buildInitialGuess() {
      passCount++;
      return new double[] {0.5, 0.5};
    }

    @Override
    public double[] getLowerBounds() {
      return new double[] {-1.0, -1.0};
    }

    @Override
    public double[] getUpperBounds() {
      return new double[] {1.0, 1.0};
    }

    @Override
    public double[] getInitialSigma() {
      return new double[] {0.6, 0.6};
    }

    @Override
    public SpacecraftState propagate(double[] variables) {
      return null;
    }

    @Override
    public double computeCost(SpacecraftState state) {
      return 0.5;
    }
  }

  /**
   * Convex problem with an irreducible cost floor above the acceptable threshold — the synthetic
   * version of a structural optimum (e.g. the gravity turn's FPA-soft floor). Every exploration
   * descends into the same basin: consensus must conclude on the first attempt.
   */
  static final class FlooredConvexProblem implements TrajectoryProblem {
    private int passCount = 0;

    // The candidates of a generation are evaluated on a thread pool: the variables smuggled from
    // propagate() to computeCost() must be per-thread or parallel candidates corrupt each other's
    // costs — the strict consensus window makes this test sensitive to that race.
    private final ThreadLocal<double[]> lastVars = ThreadLocal.withInitial(() -> new double[2]);

    int passCount() {
      return passCount;
    }

    @Override
    public double getAcceptableCost() {
      return ACCEPTABLE_COST;
    }

    @Override
    public int getNumVariables() {
      return 2;
    }

    @Override
    public double[] buildInitialGuess() {
      passCount++;
      return new double[] {0.5, 0.5};
    }

    @Override
    public double[] getLowerBounds() {
      return new double[] {-1.0, -1.0};
    }

    @Override
    public double[] getUpperBounds() {
      return new double[] {1.0, 1.0};
    }

    @Override
    public double[] getInitialSigma() {
      return new double[] {0.6, 0.6};
    }

    @Override
    public SpacecraftState propagate(double[] variables) {
      lastVars.set(variables.clone());
      return null;
    }

    @Override
    public double computeCost(SpacecraftState state) {
      double[] vars = lastVars.get();
      return 0.1 + vars[0] * vars[0] + vars[1] * vars[1];
    }
  }

  /**
   * Convex problem whose analytical seed already scores below the acceptable cost — the synthetic
   * version of the transfer stage seeded by a good Hohmann solution. The exploration must not
   * conclude at the seed itself: a run counts once it has <em>completed</em>, so the winning run
   * has actually optimized before the phase ends.
   */
  static final class AcceptableSeedProblem implements TrajectoryProblem {
    static final double[] SEED = {0.05, 0.05};

    private final ThreadLocal<double[]> lastVars = ThreadLocal.withInitial(() -> new double[2]);

    @Override
    public double getAcceptableCost() {
      return ACCEPTABLE_COST;
    }

    @Override
    public int getNumVariables() {
      return 2;
    }

    @Override
    public double[] buildInitialGuess() {
      return SEED.clone();
    }

    @Override
    public double[] buildAnalyticalSeed() {
      return SEED.clone();
    }

    @Override
    public double[] getLowerBounds() {
      return new double[] {-1.0, -1.0};
    }

    @Override
    public double[] getUpperBounds() {
      return new double[] {1.0, 1.0};
    }

    @Override
    public double[] getInitialSigma() {
      return new double[] {0.6, 0.6};
    }

    @Override
    public SpacecraftState propagate(double[] variables) {
      lastVars.set(variables.clone());
      return null;
    }

    @Override
    public double computeCost(SpacecraftState state) {
      double[] vars = lastVars.get();
      return vars[0] * vars[0] + vars[1] * vars[1];
    }
  }

  /**
   * Ill-conditioned ellipsoid (condition 10⁶) with an unreachable floor: exploration runs out of
   * budget before following the narrowest axes, and the refinement cascade — smaller sigma, same
   * box — closes the remaining gap. That is the shape of every transfer stage of the 550 km LEO run
   * of 2026-08-22 except one.
   */
  static final class IllConditionedProblem implements TrajectoryProblem {
    private int passCount = 0;

    private final ThreadLocal<double[]> lastVars = ThreadLocal.withInitial(() -> new double[4]);

    int passCount() {
      return passCount;
    }

    @Override
    public double getAcceptableCost() {
      return ACCEPTABLE_COST;
    }

    @Override
    public int getNumVariables() {
      return 4;
    }

    @Override
    public double[] buildInitialGuess() {
      passCount++;
      return new double[] {-0.8, 0.8, -0.8, 0.8};
    }

    @Override
    public double[] getLowerBounds() {
      return new double[] {-1.0, -1.0, -1.0, -1.0};
    }

    @Override
    public double[] getUpperBounds() {
      return new double[] {1.0, 1.0, 1.0, 1.0};
    }

    @Override
    public double[] getInitialSigma() {
      return new double[] {0.6, 0.6, 0.6, 0.6};
    }

    @Override
    public SpacecraftState propagate(double[] variables) {
      lastVars.set(variables.clone());
      return null;
    }

    @Override
    public double computeCost(SpacecraftState state) {
      double[] vars = lastVars.get();
      double cost = 0.1;
      for (int i = 0; i < vars.length; i++) {
        double d = vars[i] - 0.3;
        cost += Math.pow(10.0, 3.0 * i) * d * d;
      }
      return cost;
    }
  }

  /**
   * Convex problem whose optimum sits <em>outside</em> the initial search box and inside the
   * relaxed one — the synthetic form of {@code TransferProblem}'s β1 anti-saturation relaxation.
   * The first attempt can only reach the wall; the retry is only useful if the widened box reaches
   * CMA-ES itself, and not merely the sigma and the start points.
   */
  static final class OutOfBoxOptimumProblem implements TrajectoryProblem {
    /** Optimum, outside the base box [-1, 1]² and inside the relaxed box [-3, 3]². */
    static final double[] OPTIMUM = {2.0, 2.0};

    private static final double RELAXED = 3.0;

    private final ThreadLocal<double[]> lastVars = ThreadLocal.withInitial(() -> new double[2]);

    @Override
    public double getAcceptableCost() {
      return ACCEPTABLE_COST;
    }

    @Override
    public int getNumVariables() {
      return 2;
    }

    @Override
    public double[] buildInitialGuess() {
      return new double[] {0.0, 0.0};
    }

    @Override
    public double[] getLowerBounds() {
      return new double[] {-1.0, -1.0};
    }

    @Override
    public double[] getUpperBounds() {
      return new double[] {1.0, 1.0};
    }

    @Override
    public double[] getInitialSigma() {
      return new double[] {0.6, 0.6};
    }

    @Override
    public double[] getLowerBoundsForAttempt(int attempt, double[] previousBestVars) {
      return attempt <= 0 ? getLowerBounds() : new double[] {-RELAXED, -RELAXED};
    }

    @Override
    public double[] getUpperBoundsForAttempt(int attempt, double[] previousBestVars) {
      return attempt <= 0 ? getUpperBounds() : new double[] {RELAXED, RELAXED};
    }

    @Override
    public double[] getInitialSigmaForAttempt(int attempt, double[] previousBestVars) {
      double[] lo = getLowerBoundsForAttempt(attempt, previousBestVars);
      double[] hi = getUpperBoundsForAttempt(attempt, previousBestVars);
      return new double[] {0.3 * (hi[0] - lo[0]), 0.3 * (hi[1] - lo[1])};
    }

    @Override
    public SpacecraftState propagate(double[] variables) {
      lastVars.set(variables.clone());
      return null;
    }

    @Override
    public double computeCost(SpacecraftState state) {
      double[] vars = lastVars.get();
      double dx = vars[0] - OPTIMUM[0];
      double dy = vars[1] - OPTIMUM[1];
      return dx * dx + dy * dy;
    }
  }

  @Test
  void seedAlreadyBelowAcceptable_isOptimizedNotReturnedVerbatim() {
    AcceptableSeedProblem problem = new AcceptableSeedProblem();
    CMAESTrajectoryOptimizer optimizer = new CMAESTrajectoryOptimizer(problem, 20_000, 42L);

    OptimizationResult result = optimizer.optimize();

    // cost(SEED) = 0.005, already below ACCEPTABLE_COST = 0.01. Concluding at the seed (the
    // first-crossing early-stop bug) leaves the cost at exactly 0.005; genuine optimization on
    // this convex bowl lands orders of magnitude lower.
    double seedCost = 2 * 0.05 * 0.05;
    assertTrue(
        result.bestCost() < seedCost / 10.0,
        () ->
            "Optimizer must improve on an already-acceptable seed (seed cost "
                + seedCost
                + "), got "
                + result.bestCost());
  }

  @Test
  void consensusOnFlooredOptimum_skipsRefinementAndRetries() {
    FlooredConvexProblem problem = new FlooredConvexProblem();
    // Budget sized so each exploration converges tightly (like production runs): the consensus
    // window is strict and under-converged runs legitimately fail to agree.
    CMAESTrajectoryOptimizer optimizer = new CMAESTrajectoryOptimizer(problem, 20_000, 42L);

    OptimizationResult result = optimizer.optimize();

    assertEquals(
        1,
        problem.passCount(),
        "Consensus must conclude on attempt 0: no retry, no seeded start points");
    assertEquals(0.1, result.bestCost(), 1e-3, "Best cost must sit on the structural floor");
  }

  @Test
  void plateauSkipsSecondRetryButNotFirst() {
    PlateauProblem problem = new PlateauProblem();
    CMAESTrajectoryOptimizer optimizer = new CMAESTrajectoryOptimizer(problem, 5_000, 42L);

    OptimizationResult result = optimizer.optimize();

    // buildInitialGuess call count: 1 (attempt 0) + 2 (retry 1: seeded start points + pass).
    // Without plateau detection retry 2 would add 2 more calls (total 5).
    assertEquals(
        3,
        problem.passCount(),
        "Plateau: retry 1 must run (escape mechanism) but retry 2 must be skipped");
    assertEquals(0.5, result.bestCost(), 1e-12, "Best cost must be the plateau value");
  }

  @Test
  void retryRecoversFromBadFirstAttempt() {
    TrapThenConvexProblem problem = new TrapThenConvexProblem();
    CMAESTrajectoryOptimizer optimizer = new CMAESTrajectoryOptimizer(problem, 5_000);

    OptimizationResult result = optimizer.optimize();

    assertTrue(
        problem.passCount() >= 2,
        () ->
            "Expected at least one retry (passCount >= 2 due to buildSeededStartPoints), got "
                + problem.passCount());
    assertTrue(
        result.bestCost() <= ACCEPTABLE_COST,
        () ->
            "Expected final cost <= " + ACCEPTABLE_COST + " after retry, got " + result.bestCost());
    double[] bestVars = result.bestVariables();
    double dist = Math.sqrt(bestVars[0] * bestVars[0] + bestVars[1] * bestVars[1]);
    assertTrue(dist < 0.3, () -> "Expected solution near origin after retry, got distance " + dist);
  }

  @Test
  void noRetryWhenFirstAttemptSucceeds() {
    ConvexProblem problem = new ConvexProblem();
    CMAESTrajectoryOptimizer optimizer = new CMAESTrajectoryOptimizer(problem, 5_000);

    OptimizationResult result = optimizer.optimize();

    assertTrue(
        result.bestCost() <= ACCEPTABLE_COST,
        () -> "Convex problem should converge below acceptable cost, got " + result.bestCost());
    assertEquals(
        1,
        problem.passCount(),
        "First attempt should succeed without retry; passCount must remain 1 "
            + "(no buildSeededStartPoints, no second runSinglePass).");
  }

  @Test
  void retrySearchesTheRelaxedBoxNotJustTheBaseOne() {
    OutOfBoxOptimumProblem problem = new OutOfBoxOptimumProblem();
    // A single exploration run: with four, they all descend to the same corner of the base box and
    // the consensus early-stop concludes the attempt before any retry can widen it — which is a
    // property of the consensus, not of the bounds plumbing this test is about.
    CMAESTrajectoryOptimizer optimizer =
        new CMAESTrajectoryOptimizer(problem, 5_000, 1, 2, 1e-6, 1e-4, 1e-6);

    OptimizationResult result = optimizer.optimize();

    double[] best = result.bestVariables();
    assertTrue(
        result.bestCost() <= ACCEPTABLE_COST,
        () ->
            "A retry that relaxes the bounds must hand the widened box to CMA-ES, not only to the "
                + "sigma and the start points; best cost was "
                + result.bestCost());
    assertTrue(
        best[0] > 1.0 && best[1] > 1.0,
        () ->
            "Solution must sit outside the base box the first attempt was confined to, got ["
                + best[0]
                + ", "
                + best[1]
                + "]");
  }

  @Test
  void noRetryWhenTheRefinementCascadeAlreadyDescended() {
    IllConditionedProblem problem = new IllConditionedProblem();
    CMAESTrajectoryOptimizer optimizer = new CMAESTrajectoryOptimizer(problem, 5_000);

    OptimizationResult result = optimizer.optimize();

    assertEquals(
        1,
        problem.passCount(),
        () ->
            "A cascade that improved on its own exploration has converged in this box; a retry "
                + "searching the same box only re-derives it. Best cost was "
                + result.bestCost());
  }
}
