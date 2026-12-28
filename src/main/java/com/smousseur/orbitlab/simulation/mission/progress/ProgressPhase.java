package com.smousseur.orbitlab.simulation.mission.progress;

import java.util.Objects;

/**
 * Where a running computation currently is, as a single immutable snapshot the render thread can
 * read without locking.
 *
 * @param stage the one-based index of the stage being optimized
 * @param stageCount how many optimizable stages the mission has
 * @param step the step the search of that stage is in
 */
public record ProgressPhase(int stage, int stageCount, OptimizationStep step) {

  public ProgressPhase {
    Objects.requireNonNull(step, "step");
  }
}
