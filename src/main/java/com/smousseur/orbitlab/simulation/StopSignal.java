package com.smousseur.orbitlab.simulation;

import java.util.concurrent.CancellationException;
import java.util.function.Supplier;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.propagation.sampling.OrekitStepHandler;
import org.orekit.propagation.sampling.OrekitStepInterpolator;
import org.orekit.time.AbsoluteDate;

/**
 * A request to give up a computation, raised by one thread and read by those that compute.
 *
 * <p>A computation spends most of its time inside propagations, and a single one of them can last
 * over a minute: the signal is therefore read at every integration step. {@link #watchOver} ties it
 * to the thread the work runs on, and {@link OrekitService#createOptimizationPropagator} gives a
 * watcher to each propagator that thread creates. Any other thread creates its propagators bare,
 * the parallel evaluations of the optimizer included: those are short, and read the signal once
 * each.
 *
 * <p>The computation gives up with a {@link CancellationException}. The signal is never lowered, so
 * a {@code catch} that mistakes this exception for an ordinary failure only delays the stop until
 * the next propagation.
 */
public final class StopSignal {

  private static final ThreadLocal<StopSignal> OF_THIS_THREAD = new ThreadLocal<>();

  private volatile boolean raised;

  /** Asks the computation to give up. Can be called from any thread, any number of times. */
  public void raise() {
    raised = true;
  }

  /**
   * @return whether the computation has been asked to give up
   */
  public boolean isRaised() {
    return raised;
  }

  /**
   * Gives up if asked to.
   *
   * @throws CancellationException if the signal is raised
   */
  public void check() {
    if (raised) {
      throw new CancellationException("The computation was stopped");
    }
  }

  /**
   * Runs a work on this thread, and gives it up when the signal is raised.
   *
   * @param work the work, whose propagations are watched when they are prepared on this thread
   * @param <T> what the work gives
   * @return the result of the work, never of one that ended after the signal was raised
   * @throws CancellationException if the signal is raised before the work ends
   */
  public <T> T watchOver(Supplier<T> work) {
    OF_THIS_THREAD.set(this);
    try {
      T result = work.get();
      check();
      return result;
    } finally {
      OF_THIS_THREAD.remove();
    }
  }

  /** Makes the propagations of a propagator give up with the work this thread runs, if any. */
  static void watch(NumericalPropagator propagator) {
    StopSignal signal = OF_THIS_THREAD.get();
    if (signal != null) {
      propagator.getMultiplexer().add(signal.new StepWatcher());
    }
  }

  private final class StepWatcher implements OrekitStepHandler {

    @Override
    public void init(SpacecraftState start, AbsoluteDate target) {
      check();
    }

    @Override
    public void handleStep(OrekitStepInterpolator interpolator) {
      check();
    }
  }
}
