package com.smousseur.orbitlab.simulation.mission.optimizer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.StopSignal;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressEvent;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressListener;
import com.smousseur.orbitlab.simulation.mission.progress.OptimizationStep;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;

/**
 * A stop ends the search in each of its phases. The search takes any error of an evaluation for a
 * bad candidate, and would otherwise go on to its next pass, then to its next attempt.
 */
class CMAESTrajectoryOptimizerStopTest {

  private static final int NEVER = -1;

  private final StopSignal signal = new StopSignal();
  private final AtomicInteger evaluations = new AtomicInteger();
  private final AtomicInteger stepsAfterTheStop = new AtomicInteger();

  @Test
  void aStopEndsTheSearchAtItsStartPoints() {
    assertStops(OptimizationStep.EXPLORATION, NEVER);

    assertEquals(0, evaluations.get(), "the exploration has not begun");
  }

  @Test
  void aStopEndsTheExploration() {
    assertStops(null, 50);
  }

  @Test
  void aStopEndsTheRefinement() {
    assertStops(OptimizationStep.REFINEMENT, NEVER);

    assertTrue(evaluations.get() > 0, "the exploration has run");
  }

  /**
   * @param step the phase whose start raises the signal, or {@code null}
   * @param evaluation the evaluation that raises it, or {@link #NEVER}
   */
  private void assertStops(OptimizationStep step, int evaluation) {
    MissionProgressListener listener =
        new MissionProgressListener() {
          @Override
          public void onProgress(MissionProgressEvent event) {
            if (signal.isRaised()) {
              stepsAfterTheStop.incrementAndGet();
            }
            if (event instanceof MissionProgressEvent.StepStarted started
                && started.step() == step) {
              signal.raise();
            }
          }

          @Override
          public void onEvaluation() {
            if (evaluations.incrementAndGet() == evaluation) {
              signal.raise();
            }
          }
        };
    CMAESTrajectoryOptimizer optimizer =
        new CMAESTrajectoryOptimizer(
            new FlatProblem(), 20_000, 42L, MissionProgressListener.stoppedBy(signal, listener));

    assertThrows(CancellationException.class, optimizer::optimize);

    assertEquals(0, stepsAfterTheStop.get(), "phases begun after the stop");
  }

  /** Never good enough, so that no phase is skipped; it meets a stop as a propagation does. */
  private final class FlatProblem implements TrajectoryProblem {

    @Override
    public double getAcceptableCost() {
      return 0.01;
    }

    @Override
    public int getNumVariables() {
      return 2;
    }

    @Override
    public double[] buildInitialGuess() {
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
      signal.check();
      return null;
    }

    @Override
    public double computeCost(SpacecraftState state) {
      return 0.5;
    }
  }
}
