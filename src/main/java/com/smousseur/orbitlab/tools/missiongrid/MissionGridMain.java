package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.tools.missiongrid.GridRow.Outcome;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.LoggerConfig;

/**
 * Flies a grid of missions through the production path, reads the statistics of each flight, and
 * writes what they say: which missions fly, which are refused or fail, which figures are wrong, and
 * which are outside the range a real launcher would show.
 *
 * <pre>
 *   MissionGridMain [outputDir] [filter...] [--variants] [--jobs=n] [--against=grid.csv]
 *   # outputDir defaults to ./missiongrid-out
 * </pre>
 *
 * <p>Without a filter it flies the 70 missions of {@link GridCell#base()}. A filter is a
 * case-insensitive substring of a mission id, and a mission flies when it matches any of them.
 * {@code --variants} flies the 14 variants of {@link GridCell#variants()} instead.
 *
 * <p>It writes {@code grid.csv}, one line per mission, and {@code grid.md}, the tables to read.
 * {@code --against} names the CSV of an earlier grid: the Markdown then opens on what changed. The
 * figures are compared as they are written.
 *
 * <p>{@code --jobs} missions fly at once, three by default, each in a process of its own, so that
 * the outcome does not depend on how many, nor on the order. While they fly, {@code progress.log}
 * takes two lines per mission: how it ended, and where the grid stands, with the time it should end
 * at. That time is best known with {@code --against}, which tells how long each mission took
 * before.
 */
public final class MissionGridMain {

  /** What makes a process a worker instead of the grid itself. */
  static final String WORKER_FLAG = "--worker";

  private static final int DEFAULT_JOBS = 3;

  private MissionGridMain() {}

  /**
   * The command line, read.
   *
   * @param outputDir where the grid is written
   * @param filters the substrings a mission id must match one of; empty for all
   * @param variants whether the variants fly instead of the base grid
   * @param jobs how many processes share the missions
   * @param against the CSV of the grid to compare with, or {@code null}
   */
  private record Options(
      Path outputDir, List<String> filters, boolean variants, int jobs, Path against) {

    static Options parse(String[] args) {
      List<String> positional = new ArrayList<>();
      boolean variants = false;
      int jobs = DEFAULT_JOBS;
      Path against = null;
      for (String arg : args) {
        if ("--variants".equals(arg)) {
          variants = true;
        } else if (arg.startsWith("--jobs=")) {
          jobs = Integer.parseInt(arg.substring("--jobs=".length()));
        } else if (arg.startsWith("--against=")) {
          against = Path.of(arg.substring("--against=".length()));
        } else if (arg.startsWith("--")) {
          throw new IllegalArgumentException("Unknown option " + arg);
        } else {
          positional.add(arg);
        }
      }
      if (jobs < 1) {
        throw new IllegalArgumentException("--jobs must be at least 1, got " + jobs);
      }
      Path outputDir = Path.of(positional.isEmpty() ? "missiongrid-out" : positional.getFirst());
      List<String> filters =
          positional.size() > 1 ? List.copyOf(positional.subList(1, positional.size())) : List.of();
      return new Options(outputDir, filters, variants, jobs, against);
    }

    List<GridCell> cells() {
      return (variants ? GridCell.variants() : GridCell.base())
          .stream().filter(this::keeps).toList();
    }

    Path logs() {
      return outputDir.resolve("logs");
    }

    Path progressLog() {
      return outputDir.resolve("progress.log");
    }

    private boolean keeps(GridCell cell) {
      String id = cell.id().toLowerCase(Locale.ROOT);
      return filters.isEmpty()
          || filters.stream().anyMatch(filter -> id.contains(filter.toLowerCase(Locale.ROOT)));
    }
  }

  /**
   * Flies the grid, or one mission of it as a worker.
   *
   * @param args see the class documentation
   * @throws Exception if the grid cannot be flown or written
   */
  public static void main(String[] args) throws Exception {
    if (args.length == 2 && WORKER_FLAG.equals(args[0])) {
      answer(args[1]);
      return;
    }
    Options options = Options.parse(args);
    List<GridCell> cells = options.cells();
    if (cells.isEmpty()) {
      throw new IllegalArgumentException("No mission matches " + options.filters());
    }
    // Read before the first flight, so that a wrong path does not cost a whole grid.
    Map<String, GridRow> earlier =
        options.against() == null ? Map.of() : readCsv(options.against());

    Files.createDirectories(options.logs());
    long start = System.nanoTime();
    Map<String, GridRow> rows = flyAll(cells, options, earlier);
    double minutes = (System.nanoTime() - start) / 60.0e9;

    List<GridRow> ordered = cells.stream().map(cell -> rows.get(cell.id())).toList();
    writeCsv(options.outputDir().resolve("grid.csv"), ordered);
    Path report = options.outputDir().resolve("grid.md");
    Files.writeString(
        report, new GridReport(cells, rows, earlier, options.jobs(), minutes).render());
    print("Grid of %d missions flown in %.1f min, see %s", cells.size(), minutes, report);
  }

  /**
   * Shares the missions out between the processes. The two launchers take turns, because one takes
   * several times longer to compute than the other: flown one after the other, the slow one would
   * only show in the estimated end once the grid is half done.
   */
  private static Map<String, GridRow> flyAll(
      List<GridCell> cells, Options options, Map<String, GridRow> earlier)
      throws IOException, InterruptedException, ExecutionException {
    Queue<GridCell> waiting =
        new ConcurrentLinkedQueue<>(
            cells.stream()
                .sorted(Comparator.comparing(GridCell::site).thenComparing(GridCell::profile))
                .toList());
    Map<String, Duration> known = new HashMap<>();
    earlier.forEach(
        (id, row) ->
            known.put(
                id, Duration.ofSeconds(Math.round(row.searchSeconds() + row.computeSeconds()))));
    Map<String, GridRow> rows = new ConcurrentHashMap<>();
    int jobs = Math.min(options.jobs(), cells.size());
    Files.write(
        options.progressLog(),
        List.of(
            cells.size() + " missions, " + jobs + " processus : première réponse sous une minute"));
    GridProgress progress = new GridProgress(cells, jobs, known, Instant.now());
    try (ExecutorService pool = Executors.newFixedThreadPool(jobs)) {
      List<Future<?>> running = new ArrayList<>();
      for (int job = 0; job < jobs; job++) {
        running.add(
            pool.submit(
                () -> {
                  flyWaiting(waiting, rows, progress, options);
                  return null;
                }));
      }
      for (Future<?> job : running) {
        job.get();
      }
    }
    return rows;
  }

  private static void flyWaiting(
      Queue<GridCell> waiting, Map<String, GridRow> rows, GridProgress progress, Options options)
      throws InterruptedException {
    GridWorker worker = new GridWorker(options.logs());
    for (GridCell cell = waiting.poll(); cell != null; cell = waiting.poll()) {
      progress.started(cell, Instant.now());
      GridRow row = flyOrFail(worker, cell);
      rows.put(cell.id(), row);
      progress.finished(cell, row.outcome(), Instant.now());
      follow(options.progressLog(), row, progress);
    }
  }

  /** Flies a mission; a process or a log that cannot be opened costs that mission, not the grid. */
  private static GridRow flyOrFail(GridWorker worker, GridCell cell) throws InterruptedException {
    try {
      return worker.fly(cell);
    } catch (IOException e) {
      return GridRow.grounded(cell.id(), Outcome.FAILED, e.toString(), "", 0.0, 0.0);
    }
  }

  /** Tells how a mission ended and where the grid stands, on the console and in a file to tail. */
  private static synchronized void follow(Path progressLog, GridRow row, GridProgress progress) {
    String mission =
        String.format(
            Locale.ROOT,
            "%s : %s en %.0f s%s",
            row.id(),
            row.outcome().label(),
            row.searchSeconds() + row.computeSeconds(),
            row.reason().isEmpty() ? "" : " (" + row.reason() + ")");
    String standing = "    " + progress.line(Instant.now(), ZoneId.systemDefault());
    print("%s", mission);
    print("%s", standing);
    try {
      Files.write(
          progressLog,
          List.of(mission, standing),
          StandardOpenOption.CREATE,
          StandardOpenOption.APPEND);
    } catch (IOException e) {
      print("progress not written: %s", e);
    }
  }

  /** Flies one mission and prints its row. */
  private static void answer(String id) {
    keepOutOfTheApplicationLog();
    OrekitService.get().initialize();
    GridCell cell =
        Stream.concat(GridCell.base().stream(), GridCell.variants().stream())
            .filter(known -> known.id().equals(id))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown mission " + id));
    print("%s", GridWorker.ANSWER + GridFlight.fly(cell).toCsv());
  }

  /**
   * Stops the logging configuration of the application from writing its file: several workers would
   * interleave their lines in the log the user reads the application's own in.
   */
  // PMD.CloseResource: the context belongs to Log4j, and closing it would stop all logging.
  @SuppressWarnings("PMD.CloseResource")
  private static void keepOutOfTheApplicationLog() {
    LoggerContext context = (LoggerContext) LogManager.getContext(false);
    for (LoggerConfig logger : context.getConfiguration().getLoggers().values()) {
      logger.removeAppender("File");
    }
    context.updateLoggers();
  }

  private static void writeCsv(Path file, List<GridRow> rows) throws IOException {
    List<String> lines = new ArrayList<>();
    lines.add(GridRow.header());
    rows.forEach(row -> lines.add(row.toCsv()));
    Files.write(file, lines);
  }

  private static Map<String, GridRow> readCsv(Path file) throws IOException {
    List<String> lines = Files.readAllLines(file);
    if (lines.isEmpty() || !lines.getFirst().equals(GridRow.header())) {
      throw new IllegalArgumentException(
          file + " was not written with the metrics of this grid, it cannot be compared");
    }
    Map<String, GridRow> rows = new LinkedHashMap<>();
    for (String line : lines.subList(1, lines.size())) {
      GridRow row = GridRow.parse(line);
      rows.put(row.id(), row);
    }
    return rows;
  }

  /** The console is the interface of the tool, and the channel its workers answer on. */
  private static void print(String format, Object... figures) {
    System.out.println(String.format(Locale.ROOT, format, figures));
  }
}
