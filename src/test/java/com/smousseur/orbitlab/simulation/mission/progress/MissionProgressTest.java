package com.smousseur.orbitlab.simulation.mission.progress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the assembly of a computation's advancement. No JME and no optimizer: the events
 * are pushed by hand, the way {@code AppMenuModelTest} exercises the menu model.
 */
class MissionProgressTest {

  @Test
  void startsQueuedWithNoPhaseAndNoElapsedTime() {
    MissionProgress progress = new MissionProgress();

    assertEquals(MissionProgress.State.QUEUED, progress.state());
    assertTrue(progress.phase().isEmpty());
    assertEquals(0L, progress.evaluations());
    assertEquals(0.0, progress.elapsedSeconds());
  }

  @Test
  void startingArmsTheClockAndSwitchesToRunning() {
    MissionProgress progress = new MissionProgress();

    progress.start();

    assertEquals(MissionProgress.State.RUNNING, progress.state());
    assertTrue(progress.elapsedSeconds() >= 0.0);
  }

  @Test
  void aStageThenAStepComposeOnePhase() {
    MissionProgress progress = new MissionProgress();

    progress.onProgress(new MissionProgressEvent.StageEntered(2, 2));
    progress.onProgress(new MissionProgressEvent.StepStarted(OptimizationStep.REFINEMENT));

    assertEquals(
        new ProgressPhase(2, 2, OptimizationStep.REFINEMENT), progress.phase().orElseThrow());
  }

  @Test
  void enteringAStageRewindsTheStep() {
    MissionProgress progress = new MissionProgress();

    progress.onProgress(new MissionProgressEvent.StageEntered(1, 2));
    progress.onProgress(new MissionProgressEvent.StepStarted(OptimizationStep.REFINEMENT));
    progress.onProgress(new MissionProgressEvent.StageEntered(2, 2));

    assertEquals(
        new ProgressPhase(2, 2, OptimizationStep.EXPLORATION), progress.phase().orElseThrow());
  }

  @Test
  void malformedTransitionsAreRejectedAtTheEvent() {
    assertThrows(IllegalArgumentException.class, () -> new MissionProgressEvent.StageEntered(3, 2));
  }

  @Test
  void evaluationCountIsExactUnderConcurrentIncrements() throws Exception {
    int threads = 8;
    int perThread = 20_000;
    MissionProgress progress = new MissionProgress();
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch start = new CountDownLatch(1);
    List<java.util.concurrent.Future<?>> futures = new ArrayList<>();

    try {
      for (int t = 0; t < threads; t++) {
        futures.add(
            pool.submit(
                () -> {
                  start.await();
                  for (int i = 0; i < perThread; i++) {
                    progress.onEvaluation();
                  }
                  return null;
                }));
      }
      start.countDown();
      for (java.util.concurrent.Future<?> future : futures) {
        future.get(30, TimeUnit.SECONDS);
      }
    } finally {
      pool.shutdownNow();
    }

    assertEquals((long) threads * perThread, progress.evaluations());
  }
}
