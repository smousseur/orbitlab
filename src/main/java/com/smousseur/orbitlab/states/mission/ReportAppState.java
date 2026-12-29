package com.smousseur.orbitlab.states.mission;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.BrowserLauncher;
import com.smousseur.orbitlab.core.SafeFiles;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.ui.mission.report.ReportSource;
import com.smousseur.orbitlab.ui.mission.report.ReportStore;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Serves {@link EventBus.UiNavigationEvent.OpenReport}, published by the "Report" button of the
 * mission details: writes the report of the flight, then opens it in the browser.
 *
 * <p>What the mission holds is taken on the frame that serves the request. Composing, writing and
 * opening take place on a thread of their own, one report after the other. A browser that opens
 * says enough, so only a failure is told, on a notification card.
 */
public final class ReportAppState extends BaseAppState {

  private static final Logger logger = LogManager.getLogger(ReportAppState.class);

  private static final String WHERE_REPORTS_ARE = "The file is in the .orbitlab/reports folder.";

  private final ApplicationContext context;
  private final ReportStore store;
  private final Browser browser;
  private final ExecutorService executor;

  /** The missions whose report is under way, for a second click not to open it twice. */
  private final Set<MissionId> underWay = ConcurrentHashMap.newKeySet();

  /** What shows a page to the user. */
  @FunctionalInterface
  interface Browser {
    void open(Path page) throws IOException;
  }

  /**
   * @param context the application context
   */
  public ReportAppState(ApplicationContext context) {
    this(
        context,
        ReportStore.inUserHome(),
        new BrowserLauncher()::open,
        Executors.newSingleThreadExecutor(ReportAppState::daemon));
  }

  ReportAppState(
      ApplicationContext context, ReportStore store, Browser browser, ExecutorService executor) {
    this.context = Objects.requireNonNull(context, "context");
    this.store = Objects.requireNonNull(store, "store");
    this.browser = Objects.requireNonNull(browser, "browser");
    this.executor = Objects.requireNonNull(executor, "executor");
  }

  private static Thread daemon(Runnable task) {
    Thread thread = new Thread(task, "flight-report");
    thread.setDaemon(true);
    return thread;
  }

  @Override
  protected void initialize(Application app) {}

  @Override
  public void update(float tpf) {
    EventBus.UiNavigationEvent.OpenReport request = context.eventBus().pollOpenReport();
    while (request != null) {
      serve(request.missionId());
      request = context.eventBus().pollOpenReport();
    }
  }

  private void serve(MissionId missionId) {
    context
        .missionContext()
        .findMission(missionId)
        .flatMap(ReportSource::of)
        .filter(source -> underWay.add(missionId))
        .ifPresent(source -> executor.execute(() -> report(missionId, source)));
  }

  private void report(MissionId missionId, ReportSource source) {
    try {
      Path file = write(source);
      if (file != null) {
        open(source.spec().name(), file);
      }
    } finally {
      underWay.remove(missionId);
    }
  }

  /**
   * @return the file written, or {@code null} once the user was told why there is none
   */
  private Path write(ReportSource source) {
    String mission = source.spec().name();
    try {
      Path file = store.write(mission, source.computedAt(), source.toHtml());
      logger.info("Report of mission '{}' written to {}", mission, file);
      return file;
    } catch (IOException e) {
      logger.error("Report of mission '{}' not written in {}", mission, store.directory(), e);
      tell(mission, "\" not written", SafeFiles.cause(e));
    } catch (RuntimeException e) {
      logger.error("Report of mission '{}' could not be composed", mission, e);
      tell(mission, "\" not written", MissionEntry.describeFailure(e));
    }
    return null;
  }

  private void open(String mission, Path file) {
    try {
      browser.open(file);
    } catch (IOException | RuntimeException e) {
      logger.error("Report of mission '{}' not opened, its file is {}", mission, file, e);
      tell(mission, "\" not opened", WHERE_REPORTS_ARE);
    }
  }

  private void tell(String mission, String what, String reason) {
    context.eventBus().publishNotice(new EventBus.Notice("Report of \"", mission, what, reason));
  }

  /** A report under way is left to end: it is written beside its file, then put in its place. */
  @Override
  protected void cleanup(Application app) {
    executor.shutdown();
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}
}
