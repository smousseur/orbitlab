package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.tools.missiongrid.GridRow.Outcome;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Flies each mission in a process of its own.
 *
 * <p><b>The process has to be a new one.</b> What a process computed before can change the ascent
 * the optimizer finds next: the polar mission of an Ariane 64 from Baikonur was measured with 1 513
 * m/s of losses on its own, and with 2 041 m/s after other missions. Two grids of the same code
 * would then differ, and a comparison would show changes nobody made.
 *
 * <p>It also means that a mission that never ends can be stopped, and that one that exhausts the
 * memory takes no other down with it.
 *
 * <p>Everything the process prints goes to a log named after the mission, its row included, on a
 * line that starts with {@link #ANSWER}.
 */
final class GridWorker {

  /** What the line of the row starts with, among the log lines of the process. */
  static final String ANSWER = "@@ROW ";

  /** The heap of a process: twenty missions flown in a row were measured to hold in it. */
  private static final String HEAP = "-Xmx1g";

  /** Over nine times the slowest FAST mission measured, 124 s. */
  private static final Duration FAST_LIMIT = Duration.ofMinutes(20);

  /** The other modes search for longer, by an amount the grid has not measured yet. */
  private static final Duration SEARCH_LIMIT = Duration.ofMinutes(90);

  private final Path logs;

  /**
   * Prepares the flights of a grid.
   *
   * @param logs the directory that takes the log of each mission
   */
  GridWorker(Path logs) {
    this.logs = logs;
  }

  /**
   * Has a mission flown.
   *
   * @param cell the mission
   * @return its row; a failed one when the process died or ran out of time
   * @throws IOException if the process cannot be started, or its log cannot be read
   * @throws InterruptedException if the grid is stopped, in which case the process is too
   */
  GridRow fly(GridCell cell) throws IOException, InterruptedException {
    Path log = logs.resolve(cell.id() + ".log");
    Duration limit = cell.mode() == OptimizationType.FAST ? FAST_LIMIT : SEARCH_LIMIT;
    long start = System.nanoTime();
    Process process = start(cell, log);
    try {
      if (!process.waitFor(limit.toSeconds(), TimeUnit.SECONDS)) {
        return failed(
            cell, "aucune réponse après " + limit.toMinutes() + " min, calcul arrêté", start);
      }
    } finally {
      process.destroyForcibly();
    }
    return answerIn(log)
        .orElseGet(
            () -> failed(cell, "le processus s'est arrêté, voir " + log.getFileName(), start));
  }

  private static Process start(GridCell cell, Path log) throws IOException {
    ProcessBuilder builder =
        new ProcessBuilder(
            List.of(
                ProcessHandle.current().info().command().orElse("java"),
                HEAP,
                "-Dstdout.encoding=UTF-8",
                MissionGridMain.class.getName(),
                MissionGridMain.WORKER_FLAG,
                cell.id()));
    // Through the environment and not the command line, which Windows caps at 32 767 characters.
    builder.environment().put("CLASSPATH", System.getProperty("java.class.path"));
    return builder.redirectErrorStream(true).redirectOutput(log.toFile()).start();
  }

  private static Optional<GridRow> answerIn(Path log) throws IOException {
    // Not Files.lines, which refuses a file with a single byte that is not UTF-8.
    return new String(Files.readAllBytes(log), StandardCharsets.UTF_8)
        .lines()
        .filter(line -> line.startsWith(ANSWER))
        .map(line -> GridRow.parse(line.substring(ANSWER.length())))
        .findFirst();
  }

  private static GridRow failed(GridCell cell, String reason, long start) {
    double seconds = (System.nanoTime() - start) / 1.0e9;
    return GridRow.grounded(cell.id(), Outcome.FAILED, reason, "", 0.0, seconds);
  }
}
