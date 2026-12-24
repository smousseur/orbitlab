package com.smousseur.orbitlab.simulation.mission.progress;

/** The two phases a single CMA-ES attempt goes through, in order. */
public enum OptimizationStep {
  /**
   * Independent runs sampling the whole bounded domain, one after the other until one is good
   * enough.
   */
  EXPLORATION,
  /** Sequential passes narrowing sigma around the best point found by the exploration. */
  REFINEMENT
}
