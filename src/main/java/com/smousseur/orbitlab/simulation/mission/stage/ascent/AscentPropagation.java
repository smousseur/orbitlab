package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import java.util.List;
import org.orekit.propagation.SpacecraftState;

/**
 * How the search of the gravity turn flies a candidate, and what it can read of the flight once it
 * is over. Every mission uses {@link AscentChainPropagation}, which flies the very phases the
 * ephemeris pass replays.
 *
 * <p><b>Concurrency.</b> The search flies candidates side by side, so implementations must tolerate
 * concurrent {@link #propagate} calls and must report {@link #lastJettisons()}, {@link
 * #lastPeakDynamicPressure()} and {@link #lastPeakSideLoad()} per thread.
 */
public interface AscentPropagation {

  /**
   * Flies one candidate from gravity-turn entry to MECO, returning a penalizing state (in practice
   * the entry state, so the cost function sees ~zero elapsed time) when the propagation fails.
   *
   * @param entryState the pre-kick state at gravity-turn entry
   * @param variables the variables of the problem (transitionTime, exponent, hold)
   * @return the state at MECO, or a penalty state
   */
  SpacecraftState propagate(SpacecraftState entryState, double[] variables);

  /**
   * Returns the stages dropped by the most recent {@link #propagate} on the calling thread, in the
   * order they were dropped. The cost function reads them to grade where each dropped stage is
   * left.
   *
   * @return the jettisons, empty if this thread has flown nothing yet or none was recorded
   */
  List<AscentJettison> lastJettisons();

  /**
   * Returns the highest dynamic pressure met by the most recent {@link #propagate} on the calling
   * thread. The cost function reads it to charge an ascent that exceeds what its launcher stands.
   *
   * @return the peak dynamic pressure (Pa), zero in vacuum or if this thread has flown nothing yet
   */
  double lastPeakDynamicPressure();

  /**
   * Returns the highest side load met by the most recent {@link #propagate} on the calling thread,
   * charged for like the pressure.
   *
   * @return the peak side load (Pa·rad), zero in vacuum or if this thread has flown nothing yet
   */
  double lastPeakSideLoad();
}
