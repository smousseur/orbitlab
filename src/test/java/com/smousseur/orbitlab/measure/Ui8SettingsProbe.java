package com.smousseur.orbitlab.measure;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.smousseur.orbitlab.OrbitLabApplication;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.DisplaySettings;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import com.smousseur.orbitlab.states.mission.AppMenuBarAppState;
import com.smousseur.orbitlab.ui.UiLayers;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the application still knows of its settings once it has been closed and launched again, and
 * once a workspace has been opened.
 *
 * <p>Each launch is the real application in a process of its own, off screen, with a user folder of
 * its own: nothing is written in the one of the user, whose dataset is only read. It is closed by
 * the call the cross of the window makes, or by the one <i>Quit</i> makes.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui8SettingsProbe {

  private static final String LOT = "L1";
  private static final List<String> SETTINGS =
      List.of(
          "orbits", "trajectories", "debris", "labels", "telemetry", "timeline", "missionTimeline");

  /** The values the application starts with on a machine it never ran on. */
  private static final Map<String, Boolean> FACTORY =
      Map.of(
          "orbits", true,
          "trajectories", true,
          "debris", false,
          "labels", true,
          "telemetry", true,
          "timeline", true,
          "missionTimeline", true);

  private final Path out =
      Path.of("build", "ui8", System.getProperty("orbitlab.probe.set", "current")).toAbsolutePath();
  private final Path home = out.resolve("home-" + System.nanoTime());
  private final ProbeVerdicts verdicts = new ProbeVerdicts();

  private record Run(int exitCode, double seconds, Map<String, Map<String, Boolean>> readings) {}

  @Test
  void closeAndLaunchAgain() throws Exception {
    Files.createDirectories(home);

    Run first = launch("1", "read start", "flip", "save flipped", "read changed", "cross");
    ask("1. first launch", first, "start", false);
    ask("1. changed", first, "changed", true);

    withoutItsSettings("flipped", "old");
    Run second =
        launch("2", "read start", "factory", "open flipped", "read opened", "factory", "quit");
    ask("2. launched again", second, "start", true);
    ask("2. workspace opened", second, "opened", true);

    Run third = launch("3", "read start", "flip", "open old", "read opened", "cross");
    ask("3. closed by Quit", third, "start", false);
    ask("3. older workspace opened", third, "opened", true);

    Path settings = home.resolve(".orbitlab").resolve("settings.json");
    Files.deleteIfExists(settings);
    Files.createDirectories(settings.resolve("in-the-way"));
    Run fourth = launch("4", "read start", "flip", "cross");
    ask("4. settings not readable", fourth, "start", false);

    for (Run run : List.of(first, second, third, fourth)) {
      verdicts.ask("closing", "the process ends by itself with", "" + run.exitCode(), "0", LOT);
      verdicts.note("launch", String.format(Locale.ROOT, "%.1f s", run.seconds()));
    }
    String report = verdicts.report();
    Files.writeString(out.resolve("report.txt"), report, StandardCharsets.UTF_8);
    System.out.print(report);
  }

  private void ask(String situation, Run run, String label, boolean flipped) {
    Map<String, Boolean> read = run.readings().get(label);
    assertTrue(read != null, () -> "nothing read as " + label + " in " + situation);
    for (String setting : SETTINGS) {
      verdicts.ask(situation, setting, read.get(setting), FACTORY.get(setting) ^ flipped, LOT);
    }
    verdicts.ask(
        situation, "time capsule on screen", read.get("capsule"), read.get("timeline"), LOT);
  }

  /** Copies a workspace as a version that knew nothing of the settings would have written it. */
  private void withoutItsSettings(String from, String to) throws IOException {
    Path folder = home.resolve(".orbitlab").resolve("workspaces");
    JsonMapper mapper = JsonMapper.builder().build();
    ObjectNode workspace =
        (ObjectNode) mapper.readTree(Files.readString(folder.resolve(from + ".json")));
    workspace.remove("display");
    Files.writeString(folder.resolve(to + ".json"), mapper.writeValueAsString(workspace));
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
    boolean ended = process.waitFor(90, TimeUnit.SECONDS);
    if (!ended) {
      process.destroyForcibly().waitFor();
    }
    double seconds = (System.nanoTime() - start) / 1e9;

    Map<String, Map<String, Boolean>> readings = new LinkedHashMap<>();
    for (String line : Files.readAllLines(log)) {
      if (line.startsWith("PROBE ")) {
        String[] words = line.split(" ");
        Map<String, Boolean> values = new LinkedHashMap<>();
        for (int i = 2; i < words.length; i++) {
          String[] pair = words[i].split("=");
          values.put(pair[0], Boolean.valueOf(pair[1]));
        }
        readings.put(words[1], values);
      }
    }
    return new Run(ended ? process.exitValue() : -1, seconds, readings);
  }

  /** The application, played by the words of its command line, one every few frames. */
  static final class Launched extends OrbitLabApplication {

    private static final int SETTLE_FRAMES = 8;
    private static final long SETTLE_NANOS = 60_000_000L;

    private final Deque<Runnable> steps = new ArrayDeque<>();
    private int frame;
    private long actedAt = System.nanoTime();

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
        case "read" -> steps.add(() -> read(command[1]));
        case "flip" -> turnTo(true);
        case "factory" -> turnTo(false);
        case "save" -> {
          steps.add(() -> browse(WorkspaceBrowserMode.SAVE));
          steps.add(() -> InterfaceProbeApp.emptyField(modal()).setText(command[1]));
          steps.add(() -> InterfaceProbeApp.click(modal(), "Save"));
        }
        case "open" -> {
          steps.add(() -> browse(WorkspaceBrowserMode.OPEN));
          steps.add(() -> InterfaceProbeApp.click(modal(), command[1]));
          steps.add(() -> InterfaceProbeApp.click(modal(), "Open"));
        }
        case "cross" -> steps.add(() -> requestClose(false));
        case "quit" -> steps.add(this::stop);
        default -> throw new IllegalArgumentException(command[0]);
      }
    }

    /**
     * Puts every setting at the other value than the factory one, or back at it: by the menus for
     * the five that can be, directly for the two windows that need a mission to be followed.
     */
    private void turnTo(boolean flipped) {
      steps.add(() -> InterfaceProbeApp.click(bar(), "SHOW"));
      turnByMenu("Orbits", "orbits", flipped);
      turnByMenu("Trajectories", "trajectories", flipped);
      turnByMenu("Debris", "debris", flipped);
      turnByMenu("Labels", "labels", flipped);
      steps.add(() -> InterfaceProbeApp.click(bar(), "SHOW"));
      steps.add(
          () -> {
            if (values().get("timeline") == flipped) {
              InterfaceProbeApp.click(bar(), "WINDOWS");
            }
          });
      steps.add(
          () -> {
            if (values().get("timeline") == flipped) {
              InterfaceProbeApp.click(menu(), "Timeline");
            }
          });
      steps.add(
          () -> {
            context().displaySettings().setTelemetryVisible(!flipped);
            context().displaySettings().setMissionTimelineVisible(!flipped);
          });
    }

    private void turnByMenu(String entry, String setting, boolean flipped) {
      steps.add(
          () -> {
            if (values().get(setting) != (FACTORY.get(setting) ^ flipped)) {
              InterfaceProbeApp.click(menu(), entry);
            }
          });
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
      Runnable next = steps.poll();
      if (next != null) {
        next.run();
      }
    }

    /** A step that fails ends the process at once, instead of leaving a window that waits. */
    @Override
    @SuppressWarnings("PMD.DoNotTerminateVM")
    public void handleError(String message, Throwable error) {
      error.printStackTrace(System.out);
      Runtime.getRuntime().halt(3);
    }

    private void browse(WorkspaceBrowserMode mode) {
      context()
          .eventBus()
          .publishUiNavigation(new EventBus.UiNavigationEvent.OpenWorkspaceBrowser(mode));
    }

    private void read(String label) {
      StringBuilder line = new StringBuilder("PROBE ").append(label);
      values().forEach((name, value) -> line.append(' ').append(name).append('=').append(value));
      line.append(" capsule=").append(context().hudWindows().isOpen(HudWindow.TIMELINE));
      System.out.println(line);
    }

    private Map<String, Boolean> values() {
      DisplaySettings settings = context().displaySettings();
      Map<String, Boolean> values = new LinkedHashMap<>();
      values.put("orbits", settings.isOrbitsVisible());
      values.put("trajectories", settings.isTrajectoriesVisible());
      values.put("debris", settings.isDebrisVisible());
      values.put("labels", settings.isLabelsVisible());
      values.put("telemetry", settings.isTelemetryVisible());
      values.put("timeline", settings.isTimelineVisible());
      values.put("missionTimeline", settings.isMissionTimelineVisible());
      return values;
    }

    private Node bar() {
      return context().guiGraph().getMissionPanelNode();
    }

    private Spatial menu() {
      return InterfaceProbeApp.childAt(bar(), UiLayers.MENU_DROPDOWN);
    }

    private Spatial modal() {
      return InterfaceProbeApp.childAt(context().guiGraph().getModalNode(), UiLayers.MODAL);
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
