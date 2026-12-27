package com.smousseur.orbitlab.simulation.mission.progress;

import java.util.Objects;

/**
 * A transition in the optimization of a mission, reported on the cold path of {@link
 * MissionProgressListener}.
 *
 * <p>Each producer in the optimization chain emits only what it knows — the mission optimizer knows
 * which stage it entered, the search knows which step it started — and {@link MissionProgress}
 * assembles them into the {@link ProgressPhase} the UI reads.
 *
 * <p>Evaluation counting is deliberately <em>not</em> an event: it comes from the parallel
 * evaluation threads, not from the one of the computation.
 */
public sealed interface MissionProgressEvent
    permits MissionProgressEvent.StageEntered, MissionProgressEvent.StepStarted {

  /**
   * The mission optimizer moved on to another optimizable stage.
   *
   * @param index the one-based index of the stage among the optimizable ones
   * @param count how many optimizable stages the mission has
   */
  record StageEntered(int index, int count) implements MissionProgressEvent {

    public StageEntered {
      if (index < 1 || count < 1 || index > count) {
        throw new IllegalArgumentException(errorMessage("stage", index, count));
      }
    }
  }

  /**
   * The search of the current stage entered one of its two steps.
   *
   * @param step the step being entered
   */
  record StepStarted(OptimizationStep step) implements MissionProgressEvent {

    public StepStarted {
      Objects.requireNonNull(step, "step");
    }
  }

  private static String errorMessage(String element, int index, int count) {
    return element + " " + index + " of " + count;
  }
}
