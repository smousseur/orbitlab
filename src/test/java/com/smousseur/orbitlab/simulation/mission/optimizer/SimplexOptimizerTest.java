package com.smousseur.orbitlab.simulation.mission.optimizer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.StopSignal;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressEvent;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressListener;
import com.smousseur.orbitlab.simulation.mission.progress.OptimizationStep;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.ToDoubleFunction;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;

/** The scan and the descent, on costs whose lowest point is known. */
class SimplexOptimizerTest {

  private static final double TOLERANCE = 1.0e-3;
  private static final int MAX_FLIGHTS = 200;
  private static final double[] STEPS = {-1.0, 0.5};

  /** Two basins, at (2, 1) and at (8, 1): the second is the deeper one. */
  private static final ToDoubleFunction<double[]> TWO_BASINS =
      x ->
          Math.min(Math.pow(x[0] - 2.0, 2), Math.pow(x[0] - 8.0, 2) - 5.0)
              + 4.0 * Math.pow(x[1] - 1.0, 2);

  @Test
  void theSearchDescendsFromTheBestOfItsStarts() {
    OptimizationResult found =
        optimizer(new Problem(TWO_BASINS), starts(0.0, 3.0, 6.5, 12.0), null).optimize();

    assertArrayEquals(new double[] {8.0, 1.0}, found.bestVariables(), 0.05);
    assertEquals(-5.0, found.bestCost(), TOLERANCE * 5);
  }

  /**
   * Three corners may cost the same without any of them being the lowest point. Here the start, the
   * corner one step below it and the corner half a step above it all cost 1.
   */
  @Test
  void aTriangleWhoseCornersCostTheSameByChance_isNotAMinimum() {
    ToDoubleFunction<double[]> cost =
        x -> {
          double u = x[0] + 0.5;
          double v = x[1] - 0.25;
          return (u * u + 4.0 * v * v) / 0.5;
        };
    double[] start = {0.0, 0.0};
    assertEquals(cost.applyAsDouble(start), cost.applyAsDouble(new double[] {-1.0, 0.0}), 1e-12);
    assertEquals(cost.applyAsDouble(start), cost.applyAsDouble(new double[] {0.0, 0.5}), 1e-12);

    OptimizationResult found = optimizer(new Problem(cost), List.of(start), null).optimize();

    assertEquals(0.0, found.bestCost(), 0.02);
  }

  /**
   * The function McKinnon built to defeat this descent: from that first simplex, it folds onto the
   * origin, which costs 0 and is no minimum. A new simplex of the first size leaves from there to
   * the lowest point, at −0.25.
   */
  @Test
  void aDescentThatFoldsBeforeTheBottom_startsAgain() {
    double slant = Math.sqrt(33.0);
    ToDoubleFunction<double[]> mcKinnon =
        point -> {
          double alongTheFirst = point[0] / STEPS[0];
          double alongTheSecond = point[1] / STEPS[1];
          double x = alongTheFirst + alongTheSecond * (1.0 + slant) / 8.0;
          double y = alongTheFirst + alongTheSecond * (1.0 - slant) / 8.0;
          return (x < 0.0 ? 360.0 : 6.0) * x * x + y + y * y;
        };

    OptimizationResult found = optimizer(new Problem(mcKinnon), starts(0.0), null).optimize();

    assertEquals(-0.25, found.bestCost(), 0.01);
  }

  @Test
  void theResultIsGivenInTheVariablesOfTheProblem() {
    Problem problem = new Problem(x -> Math.pow(x[0] - 4.0, 2) + Math.pow(x[1] - 9.0, 2));
    UnaryOperator<double[]> squareOfTheSecond = x -> new double[] {x[0], x[1] * x[1]};

    OptimizationResult found =
        new SimplexOptimizer(
                problem,
                squareOfTheSecond,
                List.of(new double[] {3.0, 2.0}),
                STEPS,
                TOLERANCE,
                MAX_FLIGHTS,
                null)
            .optimize();

    assertArrayEquals(new double[] {4.0, 9.0}, found.bestVariables(), 0.1);
  }

  /** The lowest point lies outside the box: the search ends against its edge. */
  @Test
  void nothingIsFlownOutsideTheBoxOfTheProblem() {
    Problem problem = new Problem(x -> Math.pow(x[0] - 25.0, 2) + Math.pow(x[1] - 1.0, 2));

    OptimizationResult found = optimizer(problem, starts(18.0), null).optimize();

    assertTrue(problem.flown.stream().allMatch(x -> x[0] <= Problem.WIDTH), "flown in the box");
    assertEquals(Problem.WIDTH, found.bestVariables()[0], 0.2);
  }

  @Test
  void theFlightsAreCountedAndLimited() {
    Problem problem = new Problem(TWO_BASINS);
    AtomicInteger reported = new AtomicInteger();

    OptimizationResult found =
        new SimplexOptimizer(
                problem,
                UnaryOperator.identity(),
                starts(0.0, 3.0, 6.5, 12.0),
                STEPS,
                0.0,
                25,
                counting(reported, new ArrayList<>()))
            .optimize();

    assertEquals(problem.flown.size(), found.evaluations());
    assertEquals(problem.flown.size(), reported.get());
    assertTrue(found.evaluations() >= 25 && found.evaluations() <= 28, "" + found.evaluations());
  }

  /** The starts fly side by side: which of them lands first must not show in the result. */
  @Test
  void theSameSearchGivesTheSameResultToTheBit() {
    OptimizationResult first =
        optimizer(new Problem(TWO_BASINS), starts(0.0, 3.0, 6.5, 12.0), null).optimize();

    for (int i = 0; i < 20; i++) {
      OptimizationResult again =
          optimizer(new Problem(TWO_BASINS), starts(0.0, 3.0, 6.5, 12.0), null).optimize();
      assertArrayEquals(first.bestVariables(), again.bestVariables(), 0.0);
      assertEquals(first.evaluations(), again.evaluations());
    }
  }

  @Test
  void theProgressTellsTheScanFromTheDescent() {
    List<MissionProgressEvent> events = new ArrayList<>();

    optimizer(new Problem(TWO_BASINS), starts(0.0, 6.5), counting(new AtomicInteger(), events))
        .optimize();

    assertEquals(
        List.of(
            new MissionProgressEvent.StepStarted(OptimizationStep.EXPLORATION),
            new MissionProgressEvent.StepStarted(OptimizationStep.REFINEMENT)),
        events);
  }

  @Test
  void aStopEndsTheScan() {
    assertStopsAt(2);
  }

  @Test
  void aStopEndsTheDescent() {
    assertStopsAt(9);
  }

  private static void assertStopsAt(int evaluation) {
    StopSignal signal = new StopSignal();
    AtomicInteger evaluations = new AtomicInteger();
    Problem problem = new Problem(TWO_BASINS);
    MissionProgressListener stopping =
        new MissionProgressListener() {
          @Override
          public void onProgress(MissionProgressEvent event) {}

          @Override
          public void onEvaluation() {
            if (evaluations.incrementAndGet() == evaluation) {
              signal.raise();
            }
          }
        };

    assertThrows(
        CancellationException.class,
        optimizer(
                problem,
                starts(0.0, 3.0, 6.5, 12.0),
                MissionProgressListener.stoppedBy(signal, stopping))
            ::optimize);

    assertTrue(problem.flown.size() < evaluation + 4, "flown after the stop: " + problem.flown);
  }

  private static SimplexOptimizer optimizer(
      Problem problem, List<double[]> starts, MissionProgressListener progress) {
    return new SimplexOptimizer(
        problem, UnaryOperator.identity(), starts, STEPS, TOLERANCE, MAX_FLIGHTS, progress);
  }

  private static List<double[]> starts(double... firsts) {
    List<double[]> starts = new ArrayList<>();
    for (double first : firsts) {
      starts.add(new double[] {first, 0.0});
    }
    return starts;
  }

  private static MissionProgressListener counting(
      AtomicInteger evaluations, List<MissionProgressEvent> events) {
    return new MissionProgressListener() {
      @Override
      public void onProgress(MissionProgressEvent event) {
        events.add(event);
      }

      @Override
      public void onEvaluation() {
        evaluations.incrementAndGet();
      }
    };
  }

  /** A cost over a box, handed from {@code propagate} to {@code computeCost} as a flight is. */
  private static final class Problem implements StageProblem {
    static final double WIDTH = 20.0;

    final Queue<double[]> flown = new ConcurrentLinkedQueue<>();
    private final ToDoubleFunction<double[]> cost;
    private final ThreadLocal<double[]> last = new ThreadLocal<>();

    Problem(ToDoubleFunction<double[]> cost) {
      this.cost = cost;
    }

    @Override
    public double[] getLowerBounds() {
      return new double[] {-WIDTH, -WIDTH};
    }

    @Override
    public double[] getUpperBounds() {
      return new double[] {WIDTH, WIDTH};
    }

    @Override
    public SpacecraftState propagate(double[] variables) {
      flown.add(variables.clone());
      last.set(variables);
      return null;
    }

    @Override
    public double computeCost(SpacecraftState state) {
      return cost.applyAsDouble(last.get());
    }

    @Override
    public TrajectoryOptimizer optimizer(MissionProgressListener progress) {
      throw new UnsupportedOperationException();
    }
  }
}
