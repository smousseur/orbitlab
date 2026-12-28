package com.smousseur.orbitlab.simulation.mission.progress;

import com.smousseur.orbitlab.simulation.StopSignal;

/**
 * Sink the optimization chain reports its advancement to. Handed down as a nullable constructor
 * parameter from the orchestrator to {@code SimplexOptimizer}, on the pattern of {@code
 * StageChainRunner.StageListener}: everything mutable lives in the caller's listener, so a listener
 * that accumulates must be safe for concurrent use.
 *
 * <p>The two methods are not called from the same threads, which is why they are two:
 *
 * <ul>
 *   <li>{@link #onProgress} is called from the thread of the computation, a few times over a whole
 *       mission, and carries a sealed event.
 *   <li>{@link #onEvaluation} is called once per trajectory flown, from the parallel evaluation
 *       threads.
 * </ul>
 */
public interface MissionProgressListener {

  /**
   * Reports a transition in the optimization.
   *
   * @param event what just happened
   */
  void onProgress(MissionProgressEvent event);

  /** Reports one objective function evaluation. Called from arbitrary optimizer threads. */
  void onEvaluation();

  /**
   * Wraps a listener so that an evaluation about to start is given up when the computation is asked
   * to stop. The evaluations run on threads the signal does not follow, see {@link StopSignal}.
   *
   * @param signal the signal read at each evaluation
   * @param delegate the listener to forward everything to
   * @return a listener whose {@link #onEvaluation()} throws once the signal is raised
   */
  static MissionProgressListener stoppedBy(StopSignal signal, MissionProgressListener delegate) {
    return new MissionProgressListener() {
      @Override
      public void onProgress(MissionProgressEvent event) {
        delegate.onProgress(event);
      }

      @Override
      public void onEvaluation() {
        delegate.onEvaluation();
        signal.check();
      }
    };
  }
}
