package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.runtime.MadeUpComputation;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.ui.mission.report.ReportStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What becomes of a click on "Report", up to the browser or to a notification card. */
class ReportAppStateTest {

  @TempDir Path home;

  private final List<Path> opened = new ArrayList<>();
  private final LaterExecutor thread = new LaterExecutor();
  private ApplicationContext context;
  private MissionEntry entry;

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  @BeforeEach
  void computeAMission() {
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    entry = new MissionEntry(spec("Coastal imager"));
    entry.computationSucceeded(MadeUpComputation.of(entry.mission()));
    context.missionContext().addMission(entry);
  }

  @Test
  void theReportIsWrittenThenOpenedAndNothingIsSaid() throws Exception {
    ask(state(reports(), opened::add));
    assertTrue(opened.isEmpty(), "nothing is composed on the thread that draws");

    thread.runAll();

    assertEquals(1, opened.size());
    assertEquals(reports(), opened.getFirst().getParent());
    assertTrue(Files.readString(opened.getFirst()).contains("\"mission\":\"Coastal imager\""));
    assertNull(context.eventBus().pollNotice());
  }

  @Test
  void aSecondClickWaitsForTheFirstReport() {
    ReportAppState state = state(reports(), opened::add);
    ask(state);
    ask(state);
    thread.runAll();
    assertEquals(1, opened.size());

    ask(state);
    thread.runAll();
    assertEquals(2, opened.size());
    assertEquals(opened.getFirst(), opened.getLast(), "the same computation has one file");
  }

  /** The next frame can edit the mission, which drops its flight. */
  @Test
  void theReportTellsTheFlightThatWasThereWhenItWasAskedFor() throws Exception {
    ask(state(reports(), opened::add));
    entry.applySpec(spec("Renamed"));

    thread.runAll();

    assertTrue(Files.readString(opened.getFirst()).contains("\"mission\":\"Coastal imager\""));
  }

  @Test
  void aMissionWithoutAFlightIsNotReported() {
    entry.mission().setStatus(MissionStatus.COMPUTING);
    ask(state(reports(), opened::add));
    thread.runAll();
    assertEquals(List.of(), opened);

    entry.mission().setStatus(MissionStatus.READY);
    entry.setFlightStatistics(null);
    ask(state(reports(), opened::add));
    thread.runAll();
    assertEquals(List.of(), opened);
  }

  @Test
  void aReportThatCannotBeWrittenIsToldAndNotOpened() throws Exception {
    Path blocked = Files.writeString(home.resolve("blocked"), "a file, not a folder");
    ReportAppState state = state(blocked, opened::add);

    ask(state);
    thread.runAll();

    EventBus.Notice notice = context.eventBus().pollNotice();
    assertEquals("Report of \"Coastal imager\" not written", title(notice));
    assertTrue(notice.reason().startsWith("a file is in the way: "), notice::reason);
    assertEquals(List.of(), opened);

    Files.delete(blocked);
    ask(state);
    thread.runAll();
    assertEquals(1, opened.size(), "a failure does not hold the next click");
  }

  @Test
  void aReportThatCannotBeOpenedSaysWhereItIs() throws Exception {
    ReportAppState state =
        state(
            reports(),
            page -> {
              throw new IOException("xdg-open ended with code 3");
            });

    ask(state);
    thread.runAll();

    EventBus.Notice notice = context.eventBus().pollNotice();
    assertEquals("Report of \"Coastal imager\" not opened", title(notice));
    assertEquals("The file is in the .orbitlab/reports folder.", notice.reason());
    assertEquals(1, Files.list(reports()).toList().size());
  }

  private Path reports() {
    return home.resolve("reports");
  }

  private ReportAppState state(Path folder, ReportAppState.Browser browser) {
    return new ReportAppState(context, new ReportStore(folder), browser, thread);
  }

  /** A click, then the frame that serves it. */
  private void ask(ReportAppState state) {
    context.eventBus().publishUiNavigation(new EventBus.UiNavigationEvent.OpenReport(entry.id()));
    state.update(0.016f);
  }

  private static String title(EventBus.Notice notice) {
    return notice.before() + notice.name() + notice.after();
  }

  private static MissionSpec spec(String name) {
    return MissionSpec.EarthOrbit.dueEast(
        name,
        LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY),
        400_000.0,
        400_000.0,
        "Kourou",
        5.23,
        -52.77,
        0.0,
        null);
  }

  /** A thread that works when it is told to. */
  private static final class LaterExecutor extends AbstractExecutorService {
    private final Queue<Runnable> tasks = new ArrayDeque<>();

    void runAll() {
      while (!tasks.isEmpty()) {
        tasks.remove().run();
      }
    }

    @Override
    public void execute(Runnable task) {
      tasks.add(task);
    }

    @Override
    public void shutdown() {}

    @Override
    public List<Runnable> shutdownNow() {
      return Collections.emptyList();
    }

    @Override
    public boolean isShutdown() {
      return false;
    }

    @Override
    public boolean isTerminated() {
      return false;
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) {
      return true;
    }
  }
}
