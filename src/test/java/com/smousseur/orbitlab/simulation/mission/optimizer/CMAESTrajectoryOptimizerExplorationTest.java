package com.smousseur.orbitlab.simulation.mission.optimizer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;

/**
 * The exploration runs one search at a time and stops as soon as it knows enough: on the first
 * search that reaches the acceptable cost, or on the first two that agree. What it returns depends
 * on the seed alone, never on the speed of the threads that evaluate the candidates.
 */
class CMAESTrajectoryOptimizerExplorationTest {

  private static final double ACCEPTABLE_COST = 0.01;
  private static final int MAX_EVALUATIONS = 20_000;
  private static final long SEED = 42L;

  @Test
  void aSearchThatReachesTheTargetIsTheOnlyOne() {
    WellsProblem problem = new WellsProblem(0.0, 0.0, 0.0);

    OptimizationResult result = problem.optimize();

    assertEquals(Set.of(0), problem.searchedWells());
    assertTrue(result.bestCost() <= ACCEPTABLE_COST, () -> "cost " + result.bestCost());
  }

  @Test
  void twoSearchesThatAgreeEndTheExploration() {
    WellsProblem problem = new WellsProblem(0.1, 0.1, 0.1);

    OptimizationResult result = problem.optimize();

    assertEquals(Set.of(0, 1), problem.searchedWells());
    assertEquals(0.1, result.bestCost(), 1e-4);
  }

  @Test
  void twoSearchesThatDisagreeCallForAThird() {
    WellsProblem problem = new WellsProblem(0.3, 0.2, 0.0);

    OptimizationResult result = problem.optimize();

    assertEquals(Set.of(0, 1, 2), problem.searchedWells());
    assertTrue(result.bestCost() <= ACCEPTABLE_COST, () -> "cost " + result.bestCost());
  }

  @Test
  void theSolutionDoesNotDependOnTheSpeedOfTheCandidates() {
    assertSameSolutionEveryTime(CMAESTrajectoryOptimizerExplorationTest::bowl);
  }

  @Test
  void equallyGoodCandidatesAreToldApartWithoutARace() {
    assertSameSolutionEveryTime(vars -> bowl(vars) < 0.4 ? ACCEPTABLE_COST / 2 : 1.0);
  }

  private static void assertSameSolutionEveryTime(ToDoubleFunction<double[]> cost) {
    OptimizationResult first = optimizeAtRandomSpeed(cost);
    for (int i = 0; i < 10; i++) {
      OptimizationResult again = optimizeAtRandomSpeed(cost);
      assertArrayEquals(first.bestVariables(), again.bestVariables(), 0.0);
      assertEquals(first.evaluations(), again.evaluations());
    }
  }

  private static OptimizationResult optimizeAtRandomSpeed(ToDoubleFunction<double[]> cost) {
    return new CMAESTrajectoryOptimizer(new UnevenProblem(cost), MAX_EVALUATIONS, SEED).optimize();
  }

  private static double bowl(double[] vars) {
    return vars[0] * vars[0] + vars[1] * vars[1];
  }

  /** Two variables in [-1, 1], whose cost is read on the thread that propagated them. */
  private abstract static class PlaneProblem implements TrajectoryProblem {

    private final ThreadLocal<double[]> lastVars = new ThreadLocal<>();

    abstract double cost(double[] variables);

    @Override
    public double getAcceptableCost() {
      return ACCEPTABLE_COST;
    }

    @Override
    public int getNumVariables() {
      return 2;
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
    public SpacecraftState propagate(double[] variables) {
      lastVars.set(variables.clone());
      return null;
    }

    @Override
    public double computeCost(SpacecraftState state) {
      return cost(lastVars.get());
    }
  }

  /**
   * Three wells side by side, each with its own floor, and one search started in each: the
   * analytical seed in the first, the initial guess in the second, and in the third the start the
   * optimizer draws between the guess and the whole range, which these tests' seed puts there. The
   * steps are small enough for a search to stay in its well, so that the wells visited tell which
   * searches were run.
   */
  private static final class WellsProblem extends PlaneProblem {

    private static final double[] CENTERS = {-0.6, 0.6, 0.0};
    private static final double START_OFFSET = 0.1;

    private final double[] floors;
    private final Set<Integer> searched = new ConcurrentSkipListSet<>();

    private WellsProblem(double... floors) {
      this.floors = floors;
    }

    OptimizationResult optimize() {
      return new CMAESTrajectoryOptimizer(this, MAX_EVALUATIONS, SEED).optimize();
    }

    Set<Integer> searchedWells() {
      return searched;
    }

    private static double[] startIn(int well) {
      return new double[] {CENTERS[well] + START_OFFSET, START_OFFSET};
    }

    @Override
    public double[] buildAnalyticalSeed() {
      return startIn(0);
    }

    @Override
    public double[] buildInitialGuess() {
      return startIn(1);
    }

    @Override
    public double[] getInitialSigma() {
      return new double[] {0.05, 0.05};
    }

    @Override
    double cost(double[] variables) {
      int well = variables[0] < -0.3 ? 0 : variables[0] < 0.3 ? 2 : 1;
      searched.add(well);
      double dx = variables[0] - CENTERS[well];
      return floors[well] + dx * dx + variables[1] * variables[1];
    }
  }

  /** Candidates that take a random time to fly, as on a busy machine. */
  private static final class UnevenProblem extends PlaneProblem {

    private static final long MAX_DELAY_NANOS = 50_000L;

    private final ToDoubleFunction<double[]> cost;

    private UnevenProblem(ToDoubleFunction<double[]> cost) {
      this.cost = cost;
    }

    @Override
    public double[] buildInitialGuess() {
      return new double[] {0.5, 0.5};
    }

    @Override
    public double[] getInitialSigma() {
      return new double[] {0.6, 0.6};
    }

    @Override
    double cost(double[] variables) {
      long end = System.nanoTime() + ThreadLocalRandom.current().nextLong(MAX_DELAY_NANOS);
      while (System.nanoTime() < end) {
        Thread.onSpinWait();
      }
      return cost.applyAsDouble(variables);
    }
  }
}
