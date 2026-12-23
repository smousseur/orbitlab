package com.smousseur.orbitlab.measure;

import com.jme3.app.LegacyApplication;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.core.GuiControl;
import com.smousseur.orbitlab.OrbitLabApplication;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.settings.SavedDisplay;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizableMissionStage;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.optimizer.OptimizationResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionOptimizerResult;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceCodec;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceSession;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceStore;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceFile;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceMission;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceSite;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceVehicle;
import com.smousseur.orbitlab.states.mission.AppMenuBarAppState;
import com.smousseur.orbitlab.states.mission.NoticeAppState;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.NoticeCard;
import com.smousseur.orbitlab.ui.mission.wizard.WizardPrefill;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.orekit.time.AbsoluteDate;

/**
 * What it takes to save the open workspace again, what the application says of it, and what can be
 * lost on the way.
 *
 * <p>Each launch is the real application in a process of its own, off screen, with a user folder of
 * its own: nothing is written in the one of the user, whose dataset is only read. An off-screen
 * window has no title, so the one the application asks for is what is read.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui14WorkspaceProbe {

  private static final String LOT = "L1";

  /** Longer than the second the title may take to follow the missions. */
  private static final String TITLE_DELAY = "wait 1500";

  private final Path out =
      Path.of("build", "ui14", System.getProperty("orbitlab.probe.set", "current"))
          .toAbsolutePath();
  private final Path home = out.resolve("home-" + System.nanoTime());
  private final WorkspaceStore workspaces =
      new WorkspaceStore(home.resolve(".orbitlab").resolve("workspaces"));
  private final ProbeVerdicts verdicts = new ProbeVerdicts();

  /** What one launch printed, by the label it was asked for. */
  private record Run(int exitCode, double seconds, Map<String, String> read) {
    String get(String label) {
      return read.getOrDefault(label, "(nothing read)");
    }
  }

  @Test
  void saveTheOpenWorkspace() throws Exception {
    Files.createDirectories(home);
    OrekitService.get().initialize();

    saveAgain();
    namesThatDifferByTheirCase();
    aWorkspaceNotWhollyRestored();
    aWorkspaceFlownAgain();

    String report = verdicts.report();
    Files.writeString(out.resolve("report.txt"), report, StandardCharsets.UTF_8);
    System.out.print(report);
  }

  private void saveAgain() throws Exception {
    Run run =
        launch(
            "save",
            TITLE_DELAY,
            "title start",
            "create Alpha",
            TITLE_DELAY,
            "title created",
            "saveAs w1",
            "title saved",
            "cards saved",
            "create Bravo",
            TITLE_DELAY,
            "title changed",
            "file before w1",
            "ctrlS",
            "file after w1",
            "title ctrlS",
            "ctrlS",
            "cards twice",
            "resave w1",
            "file resaved w1",
            "wizard",
            "ctrlS",
            "file behind w1",
            "quit");

    verdicts.ask("title", "nothing open, no mission", run.get("start"), "OrbitLab", LOT);
    verdicts.ask("title", "nothing open, a mission", run.get("created"), "OrbitLab *", LOT);
    verdicts.ask("title", "saved as w1", run.get("saved"), "OrbitLab - w1", LOT);
    verdicts.ask("title", "a mission added", run.get("changed"), "OrbitLab - w1 *", LOT);
    verdicts.ask("title", "saved by Ctrl+S", run.get("ctrlS"), "OrbitLab - w1", LOT);

    verdicts.ask("save again", "clicks from the menu", run.get("clicks"), "2", LOT);
    verdicts.ask(
        "save again",
        "the menu writes the file",
        !run.get("file after").equals(run.get("file resaved")),
        true,
        LOT);
    verdicts.ask(
        "save again",
        "Ctrl+S writes the file",
        !run.get("file before").equals(run.get("file after")),
        true,
        LOT);
    verdicts.ask(
        "save again",
        "Ctrl+S writes behind the wizard",
        !run.get("file resaved").equals(run.get("file behind")),
        false,
        LOT);
    verdicts.ask("card", "after the first save", run.get("cards saved"), "\"w1\" saved", LOT);
    verdicts.ask("card", "after two Ctrl+S", run.get("cards twice"), "\"w1\" saved", LOT);
    ended(run);
  }

  private void namesThatDifferByTheirCase() throws Exception {
    Run run = launch("names", "create Charlie", "saveAs W1", "quit");

    verdicts.ask("W1 over w1", "asked before", run.get("asked"), "yes", LOT);
    verdicts.note("W1 over w1", "on disk afterwards: " + workspaces.list());
    ended(run);
  }

  /** The second mission asks for a launcher this build does not have. */
  private void aWorkspaceNotWhollyRestored() throws Exception {
    WorkspaceMission kept = workspaces.read("w1").missions().getFirst();
    workspaces.write(
        "mixed",
        new WorkspaceFile(
            WorkspaceFile.CURRENT_FORMAT_VERSION,
            "2026-12-23T10:00:00Z",
            null,
            SavedDisplay.NONE,
            List.of(kept, fromALauncherThatIsGone())));
    Run run =
        launch(
            "incomplete",
            "open mixed",
            TITLE_DELAY,
            "title opened",
            "ctrlS",
            "modal asked",
            "file after mixed",
            "quit");

    verdicts.ask("incomplete", "title once opened", run.get("opened"), "OrbitLab", LOT);
    verdicts.ask("incomplete", "Ctrl+S asks for a name", run.get("modal asked"), "yes", LOT);
    verdicts.ask(
        "incomplete",
        "missions left in the file",
        "" + workspaces.read("mixed").missions().size(),
        "2",
        LOT);
    ended(run);
  }

  private void aWorkspaceFlownAgain() throws Exception {
    Run computed =
        launch(
            "computed",
            "create Delta",
            "compute",
            "ready",
            "saveAs flown",
            TITLE_DELAY,
            "title computed",
            "quit");
    String solution = solution("flown");
    Run replayed =
        launch(
            "replayed",
            "open flown",
            "title opened",
            TITLE_DELAY,
            "title flying",
            "ready",
            TITLE_DELAY,
            "title ready",
            "resave flown",
            "quit");

    verdicts.ask("flown", "title once saved", computed.get("computed"), "OrbitLab - flown", LOT);
    verdicts.ask(
        "flown again", "title once opened", replayed.get("opened"), "OrbitLab - flown", LOT);
    verdicts.ask("flown again", "title in flight", replayed.get("flying"), "OrbitLab - flown", LOT);
    verdicts.ask("flown again", "title once ready", replayed.get("ready"), "OrbitLab - flown", LOT);
    verdicts.ask(
        "flown again", "same solution once saved", solution.equals(solution("flown")), true, LOT);
    ended(computed);
    ended(replayed);
  }

  /** What reading and writing down every mission costs, since the title asks for it again. */
  @Test
  void whatAComparisonCosts() {
    OrekitService.get().initialize();
    for (int count : new int[] {1, 10, 40}) {
      List<MissionEntry> entries = new ArrayList<>();
      for (int i = 0; i < count; i++) {
        entries.add(solved("Mission " + i));
      }
      for (int warmUp = 0; warmUp < 400; warmUp++) {
        writeDown(entries);
      }
      long[] nanos = new long[200];
      for (int i = 0; i < nanos.length; i++) {
        long start = System.nanoTime();
        writeDown(entries);
        nanos[i] = System.nanoTime() - start;
      }
      Arrays.sort(nanos);
      System.out.printf(
          Locale.ROOT,
          "PROBE %d missions: median %.3f ms, p99 %.3f ms%n",
          count,
          nanos[nanos.length / 2] / 1e6,
          nanos[nanos.length * 99 / 100] / 1e6);
    }
  }

  private static List<String> writeDown(List<MissionEntry> entries) {
    return WorkspaceSession.missionsOf(entries, WizardPrefill::fromEntry).stream()
        .map(WorkspaceCodec::contentOf)
        .toList();
  }

  private static MissionEntry solved(String name) {
    MissionEntry entry =
        new MissionEntry(MissionFactory.specFromWizardValues(values(name), MissionType.LEO));
    entry.setScheduledDate(AbsoluteDate.J2000_EPOCH);
    Map<String, OptimizationResult> results = new LinkedHashMap<>();
    entry.mission().getStages().stream()
        .filter(OptimizableMissionStage.class::isInstance)
        .map(stage -> ((OptimizableMissionStage<?>) stage).optimizationKey())
        .forEach(
            key ->
                results.put(
                    key,
                    new OptimizationResult(
                        new double[] {Math.PI, Math.E, 1.0 / 3.0, 0.1}, 0.0, null, 42)));
    entry.setOptimizerResult(new MissionOptimizerResult(results));
    return entry;
  }

  private String solution(String workspace) {
    var solution = workspaces.read(workspace).missions().getFirst().solution();
    if (solution == null) {
      return "none";
    }
    return solution.vectors().entrySet().stream()
            .map(vector -> vector.getKey() + Arrays.toString(vector.getValue()))
            .sorted()
            .collect(Collectors.joining())
        + Arrays.toString(solution.launcherLoads());
  }

  private static WorkspaceMission fromALauncherThatIsGone() {
    return new WorkspaceMission.Geo(
        MissionType.GEO,
        "GEO sat",
        "2030-03-01T12:00:00Z",
        new WorkspaceSite("Kourou - French Guiana", 5.236, -52.769, 14.0),
        new WorkspaceVehicle("LEFT_THE_CATALOG", "GEO_SAT", 2_000.0),
        null,
        "NONE",
        "FAST",
        "#FFAA00",
        true,
        null,
        300.0);
  }

  private static Map<String, Object> values(String name) {
    Map<String, Object> values = new HashMap<>();
    values.put("MISSION_NAME", name);
    values.put("LAUNCH_DATE", "2030-03-01 12:00:00");
    values.put("LAUNCH_SITE_NAME", "Kourou - French Guiana");
    values.put("LAUNCH_SITE_LAT", 5.236);
    values.put("LAUNCH_SITE_LONG", -52.769);
    values.put("LAUNCH_SITE_ALT", 14.0);
    values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
    values.put("PAYLOAD_TYPE", "EARTH_OBS_SAT");
    values.put("PAYLOAD_MASS", 8_000.0);
    values.put("LEO_PERIGEE_ALT", 400.0);
    values.put("LEO_APOGEE_ALT", 400.0);
    return values;
  }

  private void ended(Run run) {
    verdicts.ask("closing", "the process ends by itself with", "" + run.exitCode(), "0", LOT);
    verdicts.note("launch", String.format(Locale.ROOT, "%.1f s", run.seconds()));
  }

  private Run launch(String name, String... commands) throws Exception {
    Path dataset = Path.of(System.getProperty("user.home"), ".orbitlab", "dataset");
    Path arguments = out.resolve("java-arguments.txt");
    Files.writeString(
        arguments,
        "-cp \"" + System.getProperty("java.class.path").replace('\\', '/') + '"',
        StandardCharsets.UTF_8);
    List<String> command =
        new ArrayList<>(
            List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "@" + arguments,
                "-Duser.home=" + home,
                "-Ddataset.path=" + home.resolve(".orbitlab").relativize(dataset),
                Launched.class.getName()));
    command.addAll(List.of(commands));
    Path log = out.resolve("launch-" + name + ".log");
    long start = System.nanoTime();
    Process process =
        new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
    boolean ended = process.waitFor(300, TimeUnit.SECONDS);
    if (!ended) {
      process.destroyForcibly().waitFor();
    }
    double seconds = (System.nanoTime() - start) / 1e9;

    Map<String, String> read = new LinkedHashMap<>();
    for (String line : Files.readAllLines(log)) {
      String[] parts = line.split("\t", -1);
      if (parts.length == 3 && "PROBE".equals(parts[0])) {
        read.put(parts[1], parts[2]);
      }
    }
    return new Run(ended ? process.exitValue() : -1, seconds, read);
  }

  /** The application, played by the words of its command line, one every few frames. */
  static final class Launched extends OrbitLabApplication {

    private static final int SETTLE_FRAMES = 8;
    private static final long SETTLE_NANOS = 60_000_000L;

    /** Each is tried again until it says it is done. */
    private final Deque<BooleanSupplier> steps = new ArrayDeque<>();

    private int frame;
    private long actedAt = System.nanoTime();
    private String title = "OrbitLab";
    private int clicks;

    public static void main(String[] commands) {
      Launched application = new Launched();
      var offscreen = new AppSettings(true);
      offscreen.setResolution(1280, 720);
      application.setSettings(offscreen);
      application.setShowSettings(false);
      for (String command : commands) {
        application.plan(command.split(" "));
      }
      application.start(JmeContext.Type.OffscreenSurface);
    }

    private void plan(String... command) {
      switch (command[0]) {
        case "wait" -> {
          long nanos = Long.parseLong(command[1]) * 1_000_000L;
          long[] since = {0L};
          until(
              () -> {
                since[0] = since[0] == 0L ? System.nanoTime() : since[0];
                return System.nanoTime() - since[0] >= nanos;
              });
        }
        case "title" -> then(() -> print(command[1], title));
        case "cards" -> then(() -> print("cards " + command[1], cards()));
        case "file" -> then(() -> print("file " + command[1], written(command[2])));
        case "modal" ->
            then(
                () -> print("modal " + command[1], surface(UiLayers.MODAL) == null ? "no" : "yes"));
        case "create" ->
            then(
                () ->
                    publish(
                        new EventBus.UiNavigationEvent.CreateMission(
                            MissionType.LEO, values(command[1]))));
        case "wizard" -> then(() -> publish(new EventBus.UiNavigationEvent.OpenMissionWizard()));
        case "compute" ->
            then(
                () ->
                    context()
                        .missionContext()
                        .getMissions()
                        .forEach(
                            entry ->
                                context()
                                    .eventBus()
                                    .publishMissionAction(
                                        entry.id(), EventBus.MissionAction.OPTIMIZE)));
        case "ready" ->
            until(
                () ->
                    !context().missionContext().getMissions().isEmpty()
                        && context().missionContext().getMissions().stream()
                            .allMatch(
                                entry ->
                                    entry.mission().getStatus() == MissionStatus.READY
                                        && entry.getOptimizerResult().isPresent()));
        case "ctrlS" -> then(this::pressCtrlS);
        case "saveAs" -> saveAs(command[1]);
        case "resave" -> resave(command[1]);
        case "open" -> open(command[1]);
        case "quit" -> then(this::stop);
        default -> throw new IllegalArgumentException(command[0]);
      }
    }

    private void then(Runnable step) {
      until(
          () -> {
            step.run();
            return true;
          });
    }

    private void until(BooleanSupplier step) {
      steps.add(step);
    }

    private void saveAs(String name) {
      then(() -> InterfaceProbeApp.click(bar(), "ORBITLAB"));
      then(() -> clickFirst(menu(), "Save workspace as...", "Save workspace..."));
      then(() -> InterfaceProbeApp.emptyField(surface(UiLayers.MODAL)).setText(name));
      then(() -> InterfaceProbeApp.click(surface(UiLayers.MODAL), "Save"));
      then(
          () -> {
            Spatial dialog = surface(UiLayers.DIALOG);
            print("asked", dialog == null ? "no" : "yes");
            if (dialog != null) {
              InterfaceProbeApp.click(dialog, "Overwrite");
            }
          });
    }

    /** Saves over a workspace by the menu, whatever it goes through, and counts the clicks. */
    private void resave(String name) {
      then(
          () -> {
            clicks = 1;
            InterfaceProbeApp.click(bar(), "ORBITLAB");
          });
      then(
          () -> {
            clicks++;
            clickFirst(menu(), "Save workspace", "Save workspace...");
          });
      clickIfOpen(UiLayers.MODAL, name);
      clickIfOpen(UiLayers.MODAL, "Save");
      clickIfOpen(UiLayers.DIALOG, "Overwrite");
      then(() -> print("clicks", "" + clicks));
    }

    private void clickIfOpen(float layer, String text) {
      then(
          () -> {
            Spatial surface = surface(layer);
            if (surface != null) {
              clicks++;
              InterfaceProbeApp.click(surface, text);
            }
          });
    }

    private void open(String name) {
      then(
          () ->
              publish(
                  new EventBus.UiNavigationEvent.OpenWorkspaceBrowser(WorkspaceBrowserMode.OPEN)));
      then(() -> InterfaceProbeApp.click(surface(UiLayers.MODAL), name));
      then(() -> InterfaceProbeApp.click(surface(UiLayers.MODAL), "Open"));
    }

    @Override
    public void simpleInitApp() {
      recordTheTitle();
      super.simpleInitApp();
    }

    @Override
    public void simpleUpdate(float tpf) {
      super.simpleUpdate(tpf);
      frame++;
      if (frame < SETTLE_FRAMES || System.nanoTime() - actedAt < SETTLE_NANOS) {
        return;
      }
      frame = 0;
      actedAt = System.nanoTime();
      BooleanSupplier next = steps.peek();
      if (next != null && next.getAsBoolean()) {
        steps.remove();
      }
    }

    /** A step that fails ends the process at once, instead of leaving a window that waits. */
    @Override
    @SuppressWarnings("PMD.DoNotTerminateVM")
    public void handleError(String message, Throwable error) {
      error.printStackTrace(System.out);
      Runtime.getRuntime().halt(3);
    }

    private static void print(String label, String value) {
      System.out.println("PROBE\t" + label + "\t" + value);
    }

    private void publish(EventBus.UiNavigationEvent event) {
      context().eventBus().publishUiNavigation(event);
    }

    private static void clickFirst(Spatial surface, String... texts) {
      List<String> shown =
          InterfaceProbeApp.all(surface, Label.class).stream().map(Label::getText).toList();
      for (String text : texts) {
        if (shown.contains(text)) {
          InterfaceProbeApp.click(surface, text);
          return;
        }
      }
      throw new IllegalStateException("none of " + List.of(texts) + " in " + shown);
    }

    private String cards() {
      Spatial layer = context().guiGraph().getModalNode().getChild(NoticeAppState.NODE_NAME);
      if (layer == null) {
        return "";
      }
      return InterfaceProbeApp.all(layer, NoticeCard.class).stream()
          .map(
              card ->
                  InterfaceProbeApp.all(card, Label.class).stream()
                      .map(Label::getText)
                      .collect(Collectors.joining(", ")))
          .collect(Collectors.joining(" | "));
    }

    /** When a workspace was last written: two saves of the same missions do not write the same. */
    private static String written(String workspace) {
      Path file = WorkspaceStore.inUserHome().pathFor(workspace);
      try {
        return Files.exists(file) ? "" + Files.getLastModifiedTime(file).toMillis() : "none";
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }

    /** The keys as the window delivers them, to an off-screen surface that has none to poll. */
    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    private void pressCtrlS() {
      try {
        Field permitted = InputManager.class.getDeclaredField("eventsPermitted");
        permitted.setAccessible(true);
        permitted.setBoolean(inputManager, true);
        inputManager.onKeyEvent(new KeyInputEvent(KeyInput.KEY_LCONTROL, '\0', true, false));
        inputManager.onKeyEvent(new KeyInputEvent(KeyInput.KEY_S, '\0', true, false));
        inputManager.onKeyEvent(new KeyInputEvent(KeyInput.KEY_S, '\0', false, false));
        inputManager.onKeyEvent(new KeyInputEvent(KeyInput.KEY_LCONTROL, '\0', false, false));
        permitted.setBoolean(inputManager, false);
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    }

    /** An off-screen window ignores its title, so what it is asked for is noted on the way. */
    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    private void recordTheTitle() {
      try {
        Field held = LegacyApplication.class.getDeclaredField("context");
        held.setAccessible(true);
        Object real = Objects.requireNonNull(held.get(this));
        held.set(
            this,
            Proxy.newProxyInstance(
                JmeContext.class.getClassLoader(),
                new Class<?>[] {JmeContext.class},
                (proxy, method, arguments) -> {
                  if ("setTitle".equals(method.getName())) {
                    title = (String) arguments[0];
                  }
                  try {
                    return method.invoke(real, arguments);
                  } catch (InvocationTargetException e) {
                    throw e.getCause();
                  }
                }));
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    }

    private Node bar() {
      return context().guiGraph().getMissionPanelNode();
    }

    private Spatial menu() {
      return InterfaceProbeApp.childAt(bar(), UiLayers.MENU_DROPDOWN);
    }

    /** What is open at this depth, or {@code null}. */
    private Spatial surface(float layer) {
      for (Spatial child : context().guiGraph().getModalNode().getChildren()) {
        if (child.getLocalTranslation().z == layer && child.getControl(GuiControl.class) != null) {
          return child;
        }
      }
      return null;
    }

    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    private ApplicationContext context() {
      try {
        Field held = AppMenuBarAppState.class.getDeclaredField("context");
        held.setAccessible(true);
        return (ApplicationContext) held.get(stateManager.getState(AppMenuBarAppState.class));
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    }
  }
}
