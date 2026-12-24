package com.smousseur.orbitlab.simulation.mission.optimizer;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import org.hipparchus.util.FastMath;

/**
 * The single pool a CMA-ES generation's offspring are evaluated on. A holder singleton, on the
 * pattern of {@code OrekitService}: the mission orchestrator computes one mission at a time, and a
 * computation runs one search at a time, so a shared pool has no contention.
 *
 * <p><b>Sized {@code availableProcessors − 1}</b> — one core left for the JME render thread.
 * <b>Daemon and named</b>, so it never holds the process open at shutdown.
 */
public final class OptimizerThreadPool {

  private OptimizerThreadPool() {}

  private static final class Holder {
    static final ForkJoinPool INSTANCE =
        new ForkJoinPool(
            FastMath.max(1, Runtime.getRuntime().availableProcessors() - 1),
            OptimizerThreadPool::newDaemonWorker,
            null,
            false);
  }

  private static ForkJoinWorkerThread newDaemonWorker(ForkJoinPool pool) {
    ForkJoinWorkerThread thread = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
    thread.setName("cmaes-eval-" + thread.getPoolIndex());
    thread.setDaemon(true);
    return thread;
  }

  /**
   * The shared evaluation pool.
   *
   * @return the pool
   */
  public static ForkJoinPool get() {
    return Holder.INSTANCE;
  }
}
