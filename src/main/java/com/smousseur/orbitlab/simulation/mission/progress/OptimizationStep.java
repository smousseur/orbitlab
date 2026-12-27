package com.smousseur.orbitlab.simulation.mission.progress;

/** The two phases a search goes through, in order. */
public enum OptimizationStep {
  /** Looking for the region of the best solution: the starts of the search, flown side by side. */
  EXPLORATION,
  /** Closing in on the solution from the best point found by the exploration. */
  REFINEMENT
}
