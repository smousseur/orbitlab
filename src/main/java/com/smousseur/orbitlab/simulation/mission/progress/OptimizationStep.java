package com.smousseur.orbitlab.simulation.mission.progress;

/** The two phases a single attempt of a search goes through, in order. */
public enum OptimizationStep {
  /**
   * Looking for the region of the best solution: independent CMA-ES runs sampling the whole bounded
   * domain, one after the other until one is good enough, or the starts of a simplex search.
   */
  EXPLORATION,
  /** Closing in on the solution from the best point found by the exploration. */
  REFINEMENT
}
