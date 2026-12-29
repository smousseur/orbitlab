package com.smousseur.orbitlab.simulation.mission.optimizer;

import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressEvent;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressListener;
import com.smousseur.orbitlab.simulation.mission.progress.OptimizationStep;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hipparchus.util.FastMath;
import org.orekit.propagation.SpacecraftState;

/**
 * A search for a problem of a few variables whose cost is smooth: it flies the starts it is given,
 * then descends from the best of them with the simplex of Nelder and Mead.
 *
 * <p>The scan is what finds the right valley, and the descent what finds its bottom. Neither draws
 * anything at random, so the same problem gives the same result to the bit, although the starts and
 * the corners of a simplex are flown side by side.
 *
 * <p>A simplex may fold on itself before the bottom of the valley. So once a descent has settled,
 * another one leaves from where it ended with a simplex of the first size, as long as that lowers
 * the cost.
 *
 * <p>It searches in coordinates of its own, turned into the variables of the problem before each
 * flight: a descent along the axes is short when the coordinates act on the cost independently, and
 * the variables of a problem seldom do.
 */
public final class SimplexOptimizer implements TrajectoryOptimizer {
  private static final Logger logger = LogManager.getLogger(SimplexOptimizer.class);

  /** Cost of a point outside the box, which is not flown. */
  private static final double OUTSIDE_COST = 1.0e9;

  /**
   * Size of the simplex, relative to the first one, above which corners that cost the same are not
   * taken for the bottom of the valley. Around the first one they may do so by chance: such a
   * search stopped after nine flights, on an ascent that left 1.7 t less propellant than the best.
   */
  private static final double SETTLED_SIZE = 0.5;

  /** How many times the descent starts again, at most. */
  private static final int MAX_RESTARTS = 3;

  private static final Comparator<Candidate> BY_COST = Comparator.comparingDouble(Candidate::cost);

  private final StageProblem problem;
  private final UnaryOperator<double[]> variables;
  private final List<double[]> starts;
  private final double[] steps;
  private final double tolerance;
  private final int maxFlights;
  private final MissionProgressListener progress;
  private final double[] lowerBounds;
  private final double[] upperBounds;
  private final AtomicInteger flights = new AtomicInteger();

  /** A point of the search, the variables it stands for, and the flight they made. */
  private record Candidate(double[] point, double[] flown, SpacecraftState state, double cost) {}

  /**
   * @param problem the problem to solve
   * @param variables turns a point of the search into the variables of the problem
   * @param starts the points flown first, at least one, all within the box of the problem
   * @param steps the signed move along each coordinate that makes the first simplex
   * @param tolerance the difference of cost between the corners of the simplex that ends the search
   * @param maxFlights the number of flights past which the search ends, the simplex under way
   *     completed
   * @param progress the sink told how the search advances, or {@code null}
   */
  public SimplexOptimizer(
      StageProblem problem,
      UnaryOperator<double[]> variables,
      List<double[]> starts,
      double[] steps,
      double tolerance,
      int maxFlights,
      MissionProgressListener progress) {
    if (starts.isEmpty()) {
      throw new IllegalArgumentException("a search needs at least one start");
    }
    this.problem = problem;
    this.variables = variables;
    this.starts = List.copyOf(starts);
    this.steps = steps.clone();
    this.tolerance = tolerance;
    this.maxFlights = maxFlights;
    this.progress = progress;
    this.lowerBounds = problem.getLowerBounds();
    this.upperBounds = problem.getUpperBounds();
  }

  @Override
  public OptimizationResult optimize() {
    report(new MissionProgressEvent.StepStarted(OptimizationStep.EXPLORATION));
    Candidate start = flyAll(starts).stream().min(BY_COST).orElseThrow();
    logger.info("Best of {} starts: cost={} at {}", starts.size(), start.cost(), start.flown());

    report(new MissionProgressEvent.StepStarted(OptimizationStep.REFINEMENT));
    Candidate best = descend(start);
    logger.info("Descent: cost={} at {}, {} flights", best.cost(), best.flown(), flights.get());
    return new OptimizationResult(best.flown(), best.cost(), best.state(), flights.get());
  }

  private Candidate descend(Candidate start) {
    double[] signedSteps = steps.clone();
    Candidate best = descendFrom(start, signedSteps);
    for (int restart = 0; restart < MAX_RESTARTS && hasFlightsForAnotherSimplex(); restart++) {
      // The other way round: the side the last descent left from is the one it has explored.
      for (int i = 0; i < signedSteps.length; i++) {
        signedSteps[i] = -signedSteps[i];
      }
      Candidate next = descendFrom(best, signedSteps);
      double gain = best.cost() - next.cost();
      best = next;
      if (gain < tolerance) {
        break;
      }
    }
    return best;
  }

  /** Whether a new simplex can be flown, and moved once, within the limit. */
  private boolean hasFlightsForAnotherSimplex() {
    return flights.get() < maxFlights - steps.length - 1;
  }

  private Candidate descendFrom(Candidate start, double[] signedSteps) {
    int size = steps.length;
    double[][] corners = new double[size][];
    for (int i = 0; i < size; i++) {
      corners[i] = start.point().clone();
      corners[i][i] += signedSteps[i];
    }
    Candidate[] simplex = new Candidate[size + 1];
    simplex[0] = start;
    replaceTail(simplex, flyAll(Arrays.asList(corners)));

    while (flights.get() < maxFlights) {
      Arrays.sort(simplex, BY_COST);
      if (simplex[size].cost() - simplex[0].cost() < tolerance) {
        if (hasSettled(simplex)) {
          return simplex[0];
        }
        shrink(simplex);
        continue;
      }

      double[] centroid = centroidOfAllButTheWorst(simplex);
      Candidate worst = simplex[size];
      Candidate reflected = fly(along(centroid, worst.point(), -1.0));
      if (reflected.cost() < simplex[0].cost()) {
        Candidate expanded = fly(along(centroid, worst.point(), -2.0));
        simplex[size] = expanded.cost() < reflected.cost() ? expanded : reflected;
      } else if (reflected.cost() < simplex[size - 1].cost()) {
        simplex[size] = reflected;
      } else {
        double side = reflected.cost() < worst.cost() ? -0.5 : 0.5;
        Candidate contracted = fly(along(centroid, worst.point(), side));
        if (contracted.cost() < FastMath.min(reflected.cost(), worst.cost())) {
          simplex[size] = contracted;
        } else {
          shrink(simplex);
        }
      }
    }
    return Arrays.stream(simplex).min(BY_COST).orElseThrow();
  }

  /** Whether no corner is farther from the best one than half a step of the first simplex. */
  private boolean hasSettled(Candidate[] simplex) {
    double[] best = simplex[0].point();
    for (Candidate corner : simplex) {
      for (int i = 0; i < steps.length; i++) {
        if (FastMath.abs((corner.point()[i] - best[i]) / steps[i]) > SETTLED_SIZE) {
          return false;
        }
      }
    }
    return true;
  }

  /** Moves every corner halfway to the best one. */
  private void shrink(Candidate[] simplex) {
    double[] best = simplex[0].point();
    replaceTail(
        simplex,
        flyAll(
            Arrays.stream(simplex)
                .skip(1)
                .map(corner -> along(best, corner.point(), 0.5))
                .toList()));
  }

  private static void replaceTail(Candidate[] simplex, List<Candidate> corners) {
    for (int i = 0; i < corners.size(); i++) {
      simplex[i + 1] = corners.get(i);
    }
  }

  private static double[] centroidOfAllButTheWorst(Candidate[] simplex) {
    int kept = simplex.length - 1;
    double[] centroid = new double[kept];
    for (int corner = 0; corner < kept; corner++) {
      for (int i = 0; i < kept; i++) {
        centroid[i] += simplex[corner].point()[i] / kept;
      }
    }
    return centroid;
  }

  /** The point at {@code ratio} of the way from {@code origin} to {@code towards}. */
  private static double[] along(double[] origin, double[] towards, double ratio) {
    double[] point = new double[origin.length];
    for (int i = 0; i < point.length; i++) {
      point[i] = origin[i] + ratio * (towards[i] - origin[i]);
    }
    return point;
  }

  /** Flies the points side by side and returns them in the order they were given. */
  private List<Candidate> flyAll(List<double[]> points) {
    return OptimizerThreadPool.get()
        .submit(() -> points.parallelStream().map(this::fly).toList())
        .join();
  }

  private Candidate fly(double[] point) {
    double[] flown = variables.apply(point);
    if (!isInsideTheBox(flown)) {
      return new Candidate(point, flown, null, OUTSIDE_COST);
    }
    flights.incrementAndGet();
    if (progress != null) {
      progress.onEvaluation();
    }
    SpacecraftState state = problem.propagate(flown);
    return new Candidate(point, flown, state, problem.computeCost(state));
  }

  private boolean isInsideTheBox(double[] flown) {
    for (int i = 0; i < flown.length; i++) {
      if (!(flown[i] >= lowerBounds[i] && flown[i] <= upperBounds[i])) {
        return false;
      }
    }
    return true;
  }

  private void report(MissionProgressEvent event) {
    if (progress != null) {
      progress.onProgress(event);
    }
  }
}
