package com.smousseur.orbitlab.measure;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.util.BufferUtils;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.OrbitLabApplication;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.app.dataset.DatasetChecker;
import com.smousseur.orbitlab.app.view.ViewMode;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.scene.graph.SceneGraph;
import com.smousseur.orbitlab.measure.InterfaceProbeApp.Rect;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import com.smousseur.orbitlab.states.mission.MissionOrchestratorAppState;
import com.smousseur.orbitlab.ui.UiLayers;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.orekit.time.AbsoluteDate;

/**
 * Starts the whole application off-screen, computes three missions, and reads what is drawn of
 * them: at the end of each computation, around the launch, and how many clicks it takes to reach
 * the rocket.
 *
 * <p>A probe, not a test: run alone, with {@code -Dorbitlab.probe=true --tests '*Ui10SceneProbe*'},
 * since the application refuses to start twice in one JVM; and with {@code
 * -Dorbitlab.probe.set=<name> -Dorbitlab.probe.against=<name>} to keep the images and to compare
 * them, see {@link ProbeAlbum}. It needs the dataset, and fails without starting anything when it
 * is missing.
 *
 * <p>The first mission is optimized for good. The others are the same one at another date and
 * replay its solution, as a mission reopened from a scenario does: everything but the search is
 * real.
 *
 * <p>The clock is stopped at a date of its own before each image, so that how long a computation
 * took does not show on it.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui10SceneProbe {

  private static final int WIDTH = 1280;
  private static final int HEIGHT = 720;

  @Test
  void playTheScene() throws Exception {
    assertTrue(DatasetChecker.forThisBuild().check().ready(), "the dataset is not installed");
    ProbeAlbum album = ProbeAlbum.open("ui10", "scene");
    CompletableFuture<String> done = new CompletableFuture<>();
    OrbitLabApplication application = new ProbedApplication(new Script(album, done), done);
    var settings = new AppSettings(true);
    settings.setResolution(WIDTH, HEIGHT);
    application.setSettings(settings);
    application.setShowSettings(false);
    application.start(JmeContext.Type.OffscreenSurface);
    String report;
    try {
      report = done.get(540, TimeUnit.SECONDS);
    } finally {
      // Waiting for a render thread that has thrown would never end.
      application.stop(!done.isCompletedExceptionally());
    }
    Files.writeString(album.directory().resolve("report.txt"), report, StandardCharsets.UTF_8);
    System.out.print(report);
    System.out.print(album.compare());
  }

  private static final class ProbedApplication extends OrbitLabApplication {

    private final Script script;
    private final CompletableFuture<String> done;

    ProbedApplication(Script script, CompletableFuture<String> done) {
      this.script = script;
      this.done = done;
    }

    @Override
    public void simpleInitApp() {
      super.simpleInitApp();
      stateManager.attach(script);
    }

    /** Replaces JME's own handler, which opens an error window and leaves the caller waiting. */
    @Override
    public void handleError(String message, Throwable error) {
      done.completeExceptionally(new IllegalStateException(message, error));
    }
  }

  /**
   * One action, what it is waited for, how long the scene is then left to settle, and what is read
   * of the frame that follows.
   */
  private record Step(Runnable action, BooleanSupplier until, float settle, Runnable reading) {}

  private static final class Script extends BaseAppState {

    private static final String FIRST = "First";
    private static final String SECOND = "Second";
    private static final String TOMORROW = "Tomorrow";

    private static final String FIRST_LAUNCH = "2026-12-20 10:00:00";
    private static final String SECOND_LAUNCH = "2026-12-20 10:15:00";
    private static final String TOMORROW_LAUNCH = "2026-12-21 10:00:00";

    /** For the planets, their orbits and their textures to be there, in seconds. */
    private static final float LOADING = 12f;

    /** For a window to be laid out, or an icon to be put in its place. */
    private static final float SETTLED = 1f;

    /** For a mesh to be loaded and a hover to have faded as well. */
    private static final float DRAWN = 4f;

    private static final List<String> WINDOWS =
        List.of(
            HudWindow.MISSION_MANAGEMENT,
            HudWindow.MISSION_PANEL,
            HudWindow.TELEMETRY,
            HudWindow.MISSION_TIMELINE);

    private final ProbeAlbum album;
    private final CompletableFuture<String> done;
    private final ProbeVerdicts verdicts = new ProbeVerdicts();
    private final List<Step> steps = new ArrayList<>();

    /** What has been clicked on the way to the rocket of the mission being played. */
    private final List<String> clicks = new ArrayList<>();

    private ApplicationContext context;
    private int step;
    private boolean acted;
    private boolean reached;
    private float settled;
    private boolean toRead;

    Script(ProbeAlbum album, CompletableFuture<String> done) {
      this.album = album;
      this.done = done;
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    private void write() {
      then(() -> clockAt(FIRST_LAUNCH, 0), () -> true, LOADING, () -> {});
      scriptFirst();
      scriptSecond();
      scriptTomorrow();
      scriptLaunch();
      scriptComputeAgain();
    }

    /** From the whole solar system, where the application starts. */
    private void scriptFirst() {
      String name = "01-first-computed";
      scriptComputation(FIRST, FIRST_LAUNCH, () -> clockAt(FIRST_LAUNCH, 120), name);
      then(() -> clickIcon("the Earth", SolarSystemBody.EARTH.displayName()));
      then(() -> clickIcon("its rocket", FIRST));
      arrival(name, FIRST);
    }

    /** From the Earth, while the first one is followed. */
    private void scriptSecond() {
      String name = "02-second-computed";
      then(this::backToTheEarth, this::cameraIsStill, SETTLED, () -> {});
      scriptComputation(SECOND, SECOND_LAUNCH, () -> clockAt(SECOND_LAUNCH, 300), name);
      then(() -> clickSwitch(SECOND));
      then(() -> clickIcon("its rocket", SECOND));
      arrival(name, SECOND);
    }

    /** From the Earth, with a launch that is still to come. */
    private void scriptTomorrow() {
      String name = "03-tomorrow-computed";
      then(this::backToTheEarth, this::cameraIsStill, SETTLED, () -> {});
      scriptComputation(TOMORROW, TOMORROW_LAUNCH, () -> clockAt(SECOND_LAUNCH, 300), name);
      then(() -> clickSwitch(TOMORROW));
      then(this::clickStart);
      then(
          this::clickPlay,
          () -> context.clock().now().durationFrom(date(TOMORROW_LAUNCH)) > 1,
          0f,
          () -> clockAt(TOMORROW_LAUNCH, 1));
      then(() -> clickIcon("its rocket", TOMORROW));
      arrival(name, TOMORROW);
    }

    /** Beside the last rocket reached: what stands there before it leaves, and just after. */
    private void scriptLaunch() {
      then(
          () -> clockAt(TOMORROW_LAUNCH, -6),
          () -> true,
          DRAWN,
          () -> {
            String name = "04-six-seconds-before";
            capture(name);
            verdicts.ask(name, "is the rocket on its pad?", isDrawn(TOMORROW), true, "L3");
            verdicts.note(name, placeOfTheCamera());
          });
      then(
          () -> clockAt(TOMORROW_LAUNCH, 1),
          () -> true,
          DRAWN,
          () -> {
            String name = "05-one-second-after";
            capture(name);
            verdicts.ask(
                name, "is the rocket drawn once it has left?", isDrawn(TOMORROW), true, "-");
            verdicts.note(name, placeOfTheCamera());
          });
    }

    private void scriptComputeAgain() {
      String name = "06-computed-again";
      then(
          () -> {
            replay(FIRST);
            publish(new EventBus.UiNavigationEvent.OpenMissionManagement());
          });
      then(
          () -> clickLightning(FIRST),
          () -> true,
          SETTLED,
          () -> {
            capture(name);
            verdicts.ask(
                name,
                "is it asked before a trajectory is computed again?",
                dialog().isPresent(),
                true,
                "L2");
            verdicts.note(name, "status " + entry(FIRST).mission().getStatus());
          });
      // Stopping in the middle of a computation would leave its thread behind.
      then(
          () -> dialog().ifPresent(asked -> InterfaceProbeApp.click(asked, "Cancel")),
          () -> entry(FIRST).mission().getStatus() != MissionStatus.COMPUTING,
          0f,
          () -> {});
    }

    /** Creates a mission, computes it, and reads what the end of the computation shows of it. */
    private void scriptComputation(String mission, String launch, Runnable clock, String name) {
      then(
          () -> {
            clicks.clear();
            create(mission, launch);
          },
          () -> find(mission).filter(entry -> has(entry, MissionStatus.DRAFT)).isPresent(),
          SETTLED,
          () -> {
            if (!FIRST.equals(mission)) {
              replay(mission);
            }
          });
      then(
          () -> clickLightning(mission),
          () -> has(entry(mission), MissionStatus.READY) && isComputed(mission),
          SETTLED,
          () -> {});
      then(
          clock,
          () -> true,
          DRAWN,
          () -> {
            capture(name);
            verdicts.ask(
                name, "is the mission drawn once it is computed?", isDrawn(mission), true, "L4");
            verdicts.note(
                name,
                "view "
                    + context.focusView().getMode()
                    + ", made visible: "
                    + entry(mission).isVisible());
          });
    }

    /** Says whether the clicks have led to the rocket, and how many it took. */
    private void arrival(String name, String mission) {
      then(
          () -> {},
          this::cameraIsStill,
          DRAWN,
          () -> {
            boolean there =
                context.focusView().getMode() == ViewMode.SPACECRAFT
                    && entry(mission).id().equals(context.focusView().getFocusedMission())
                    && isDrawn(mission);
            verdicts.ask(
                name,
                "how many clicks from \"Create\" to the rocket?",
                there ? String.valueOf(clicks.size()) : "not reached in " + clicks.size(),
                "2",
                "L4");
            verdicts.note(name, "clicks: " + String.join(", ", clicks));
          });
    }

    // -------------------------------------------------------------------------------------------
    // Gestures
    // -------------------------------------------------------------------------------------------

    /** What the last step of the wizard sends when "Create" is clicked. */
    private void create(String mission, String launch) {
      Map<String, Object> values = new HashMap<>();
      values.put("MISSION_NAME", mission);
      values.put("LAUNCH_SITE_NAME", "Kourou - French Guiana");
      values.put("LAUNCH_SITE_LAT", 5.23);
      values.put("LAUNCH_SITE_LONG", -52.77);
      values.put("LAUNCH_SITE_ALT", 0.0);
      values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
      values.put("PAYLOAD_TYPE", "EARTH_OBS_SAT");
      values.put("PAYLOAD_MASS", 10_000.0);
      values.put("LEO_PERIGEE_ALT", 400.0);
      values.put("LEO_APOGEE_ALT", 400.0);
      values.put("LAUNCH_DATE", launch);
      context.missionContext().setSelectedMissionType(MissionType.LEO);
      publish(new EventBus.UiNavigationEvent.CreateMission(values));
      publish(new EventBus.UiNavigationEvent.OpenMissionManagement());
    }

    /**
     * Gives a mission the solution of the first one, which its next computation then only flies.
     */
    private void replay(String mission) {
      MissionEntry first = entry(FIRST);
      entry(mission)
          .setPendingSolutions(
              MissionSolutions.from(
                  first.getOptimizerResult().orElseThrow(), first.getFlownLauncherLoads()));
    }

    private void backToTheEarth() {
      context.cameraTransition().requestPlanet(SolarSystemBody.EARTH);
    }

    private void clickIcon(String what, String label) {
      Spatial icon = icon(label).orElseThrow(() -> new IllegalStateException("no icon: " + label));
      if (!Rect.drawn(capsule()).intersection(Rect.drawn(icon)).isEmpty()) {
        throw new IllegalStateException(label + " stands behind the time capsule");
      }
      press(what, icon);
    }

    private void clickLightning(String mission) {
      press(
          "the lightning",
          inRow(window(HudWindow.MISSION_MANAGEMENT), mission, "icon-action-compute-white"));
    }

    /** Shows a mission, and follows it: the one switch of the display panel that does both. */
    private void clickSwitch(String mission) {
      press(
          "its telemetry switch",
          inRow(window(HudWindow.MISSION_PANEL), mission, "icon-action-telemetry-white"));
    }

    private void clickStart() {
      press("|< START", button(timeline(), button -> "|< START".equals(button.getText())));
    }

    private void clickPlay() {
      press(
          "play",
          button(
              capsule(),
              button ->
                  InterfaceProbeApp.all(button, Geometry.class).stream()
                      .anyMatch(part -> "glyph-play".equals(InterfaceProbeApp.textureOf(part)))));
    }

    /**
     * Clicks an element, after the windows that stand over it have been closed: each one is a click
     * more.
     */
    private void press(String what, Spatial target) {
      for (String name : WINDOWS) {
        if (context.hudWindows().isOpen(name) && covers(window(name), target)) {
          clicks.add("the cross of " + name);
          InterfaceProbeApp.click(
              InterfaceProbeApp.all(window(name), Geometry.class).stream()
                  .filter(geometry -> "icon-close".equals(InterfaceProbeApp.textureOf(geometry)))
                  .findFirst()
                  .map(Script::pressable)
                  .orElseThrow());
        }
      }
      clicks.add(what);
      if (target instanceof Button button) {
        button.click();
      } else {
        InterfaceProbeApp.click(target);
      }
    }

    private static boolean covers(Spatial window, Spatial target) {
      return window.getWorldTranslation().z > target.getWorldTranslation().z
          && !target.hasAncestor((Node) window)
          && !Rect.drawn(window).intersection(Rect.drawn(target)).isEmpty();
    }

    private void clockAt(String launch, double seconds) {
      context.clock().pause();
      context.clock().seek(date(launch).shiftedBy(seconds));
    }

    private void publish(EventBus.UiNavigationEvent event) {
      context.eventBus().publishUiNavigation(event);
    }

    // -------------------------------------------------------------------------------------------
    // Reading
    // -------------------------------------------------------------------------------------------

    private Optional<MissionEntry> find(String mission) {
      return context.missionContext().getMissions().stream()
          .filter(entry -> mission.equals(entry.mission().getName()))
          .findFirst();
    }

    private MissionEntry entry(String mission) {
      return find(mission).orElseThrow();
    }

    private static boolean has(MissionEntry entry, MissionStatus status) {
      if (entry.mission().getStatus() == MissionStatus.FAILED) {
        throw new IllegalStateException("the mission failed: " + entry.getLastError());
      }
      return entry.mission().getStatus() == status;
    }

    /** A mission is said ready a moment before its trajectory is there. */
    private boolean isComputed(String mission) {
      return entry(mission).getEphemeris().isPresent();
    }

    private boolean cameraIsStill() {
      return !context.cameraTransition().isActive();
    }

    /** Whether a mission shows in the scene, as an icon or as a rocket. */
    private boolean isDrawn(String mission) {
      if (icon(mission).isPresent()) {
        return true;
      }
      String anchor = SceneGraph.NEAR_PLANET_ANCHOR_PREFIX + "mission-" + entry(mission).id();
      Spatial rocket = context.sceneGraph().getNearRoot().getChild(anchor);
      return rocket != null
          && InterfaceProbeApp.all(rocket, Geometry.class).stream()
              .anyMatch(part -> part.getCullHint() != CullHint.Always);
    }

    /**
     * Where the camera stands beside the rocket it follows, which is the origin of the near scene,
     * in kilometres: below the horizon of a rocket on its pad, it is in the ground.
     */
    private String placeOfTheCamera() {
      Vector3f camera = context.nearCamera().getLocation();
      Vector3f up =
          context
              .sceneGraph()
              .getNearRoot()
              .getChild(SceneGraph.NEAR_PLANET_ANCHOR_PREFIX + SolarSystemBody.EARTH.name())
              .getWorldTranslation()
              .negate();
      double above = Math.toDegrees(Math.asin(camera.normalize().dot(up.normalize())));
      return String.format(
          Locale.ROOT,
          "the camera is %.0f m from the rocket, %.0f degrees above its horizon; the rocket is"
              + " %.1f km from the centre of the Earth",
          camera.length() * 1_000,
          above,
          up.length());
    }

    /** The icon of the scene that carries a name, if it is drawn on the screen. */
    private Optional<Spatial> icon(String label) {
      return InterfaceProbeApp.all(context.guiGraph().getPlanetBillboardsNode(), Label.class)
          .stream()
          .filter(candidate -> label.equals(candidate.getText()))
          .filter(candidate -> candidate.getCullHint() != CullHint.Always)
          .<Spatial>map(Label::getParent)
          .filter(icon -> icon.getControl(MouseEventControl.class) != null)
          .filter(Script::isOnScreen)
          .findFirst();
    }

    private static boolean isOnScreen(Spatial icon) {
      Vector3f at = icon.getWorldTranslation();
      return at.x > 0 && at.x < WIDTH && at.y > 0 && at.y < HEIGHT;
    }

    private Spatial window(String name) {
      Node parent =
          switch (name) {
            case HudWindow.TELEMETRY -> context.guiGraph().getTelemetryNode();
            case HudWindow.MISSION_TIMELINE -> context.guiGraph().getTimelineNode();
            default -> context.guiGraph().getMissionPanelNode();
          };
      return InterfaceProbeApp.windowRoot(parent, name);
    }

    private Spatial timeline() {
      return window(HudWindow.MISSION_TIMELINE);
    }

    private Spatial capsule() {
      return context.guiGraph().getTimelineNode().getChildren().stream()
          .filter(child -> child != timelineOrNull())
          .findFirst()
          .orElseThrow();
    }

    private Spatial timelineOrNull() {
      return context.hudWindows().isOpen(HudWindow.MISSION_TIMELINE) ? timeline() : null;
    }

    private static Button button(Spatial surface, Predicate<Button> wanted) {
      return InterfaceProbeApp.all(surface, Button.class).stream()
          .filter(wanted)
          .findFirst()
          .orElseThrow();
    }

    /** The icon of a row, found in the row itself: the nearest one can be that of the next row. */
    private static Spatial inRow(Spatial window, String mission, String texture) {
      for (Label name : InterfaceProbeApp.all(window, Label.class)) {
        if (!mission.equals(name.getText())) {
          continue;
        }
        for (Node row = name.getParent(); row != window && row != null; row = row.getParent()) {
          Optional<Geometry> icon =
              InterfaceProbeApp.all(row, Geometry.class).stream()
                  .filter(part -> texture.equals(InterfaceProbeApp.textureOf(part)))
                  .findFirst();
          if (icon.isPresent()) {
            return pressable(icon.get());
          }
        }
      }
      throw new IllegalStateException("no " + texture + " in the row of " + mission);
    }

    /** What takes the click given to an icon: one of those it is drawn in. */
    private static Spatial pressable(Spatial icon) {
      Spatial target = icon;
      while (target.getControl(MouseEventControl.class) == null) {
        target = target.getParent();
      }
      return target;
    }

    private Optional<Spatial> dialog() {
      return context.guiGraph().getModalNode().getChildren().stream()
          .filter(child -> child.getLocalTranslation().z == UiLayers.DIALOG)
          .filter(child -> child.getControl(GuiControl.class) != null)
          .findFirst();
    }

    private static AbsoluteDate date(String text) {
      return TimeConverter.parseUtcDate(text).orElseThrow();
    }

    /** Writes the frame just rendered, which the window would have shown as it is. */
    private void capture(String name) {
      ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
      getApplication().getRenderer().readFrameBuffer(null, pixels);
      BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
      for (int y = 0; y < HEIGHT; y++) {
        for (int x = 0; x < WIDTH; x++) {
          int i = (y * WIDTH + x) * 4;
          image.setRGB(
              x,
              HEIGHT - 1 - y,
              (pixels.get(i) & 0xFF) << 16
                  | (pixels.get(i + 1) & 0xFF) << 8
                  | pixels.get(i + 2) & 0xFF);
        }
      }
      album.add(name, image);
    }

    // -------------------------------------------------------------------------------------------
    // Playing
    // -------------------------------------------------------------------------------------------

    private void then(Runnable action, BooleanSupplier until, float settle, Runnable reading) {
      steps.add(new Step(action, until, settle, reading));
    }

    private void then(Runnable action) {
      then(action, this::cameraIsStill, SETTLED, () -> {});
    }

    @Override
    public void update(float tpf) {
      if (done.isDone() || toRead) {
        return;
      }
      if (context == null) {
        context = contextOfTheApplication();
        write();
      }
      if (step == steps.size()) {
        done.complete(verdicts.report());
        return;
      }
      Step current = steps.get(step);
      if (!acted) {
        acted = true;
        current.action().run();
        return;
      }
      reached = reached || current.until().getAsBoolean();
      if (!reached) {
        return;
      }
      settled += tpf;
      toRead = settled >= current.settle();
    }

    /** The frame is read here: in an update, it would still be the one before the action. */
    @Override
    public void postRender() {
      if (!toRead) {
        return;
      }
      steps.get(step).reading().run();
      step++;
      acted = false;
      reached = false;
      settled = 0f;
      toRead = false;
    }

    /** The application keeps its context to itself, and its states are handed it one by one. */
    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    private ApplicationContext contextOfTheApplication() {
      try {
        Field field = MissionOrchestratorAppState.class.getDeclaredField("context");
        field.setAccessible(true);
        return (ApplicationContext) field.get(getState(MissionOrchestratorAppState.class));
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    }

    @Override
    protected void initialize(Application app) {
      // Nothing to prepare: the states this one reads are not all there yet.
    }

    @Override
    protected void cleanup(Application app) {
      // Nothing to release.
    }

    @Override
    protected void onEnable() {
      // Always on.
    }

    @Override
    protected void onDisable() {
      // Always on.
    }
  }
}
