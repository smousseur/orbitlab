package com.smousseur.orbitlab.measure;

import com.jme3.app.SimpleApplication;
import com.jme3.bounding.BoundingBox;
import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.CursorMotionEvent;
import com.simsilica.lemur.event.KeyAction;
import com.simsilica.lemur.event.MouseEventControl;
import com.simsilica.lemur.style.BaseStyles;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.ScenarioBrowserMode;
import com.smousseur.orbitlab.simulation.OrbitElements;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgress;
import com.smousseur.orbitlab.simulation.mission.runtime.AchievedOrbit;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionPerformanceReport;
import com.smousseur.orbitlab.simulation.mission.runtime.StagePerformance;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.PayloadModel;
import com.smousseur.orbitlab.states.mission.MissionDisplayPanelAppState;
import com.smousseur.orbitlab.states.mission.MissionPanelWidgetAppState;
import com.smousseur.orbitlab.states.mission.MissionWizardAppState;
import com.smousseur.orbitlab.states.mission.TelemetryWidgetAppState;
import com.smousseur.orbitlab.states.time.MissionTimelineAppState;
import com.smousseur.orbitlab.states.time.TimelineWidgetAppState;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.form.WindowDragHandler;
import com.smousseur.orbitlab.ui.mission.scenario.ScenarioBrowserWidget;
import com.smousseur.orbitlab.ui.timeline.TimelineWidget;
import com.smousseur.orbitlab.ui.timeline.mission.MissionTimelineWidget;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.orekit.time.AbsoluteDate;

/**
 * Measures how deep each window of the interface really is, and photographs the two overlaps a
 * window order has to settle: the mission management window against the bottom band, and an open
 * wizard list against the confirmation dialog.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true --tests
 * '*Ui6WindowBaselineProbe*'}. The report and the images go to {@code build/ui6-baseline/}.
 *
 * <p>The surfaces are mounted by the production app states, on synthetic missions, and driven by
 * the events a user would cause, so each one stands where it stands in the application. Depths are
 * read on every geometry, through its world {@code z}: that is what the GUI bucket sorts on. Each
 * surface is read in its most loaded state, tooltips and lists open.
 *
 * <p>The verdict is fixed beforehand, per band of the layer scale to come: a free window and the
 * timeline have 20 units to themselves, a modal 200. A band that does not hold is <b>reported</b>,
 * not failed: what to do about it is a decision, not a defect of the measurement.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui6WindowBaselineProbe {

  private static final int WIDTH = 1280;
  private static final int HEIGHT = 720;
  private static final Path OUT = Path.of("build", "ui6-baseline");

  /** Frames left to Lemur between an action and its reading: layouts settle over several. */
  private static final int SETTLE_FRAMES = 6;

  /** The room a family of surfaces has before the next one starts. */
  private enum Band {
    FREE_WINDOW("free windows", 20f, 0f),
    TIMELINE("timeline", 20f, 0f),
    MODAL("modals", 200f, UiLayers.MODAL - UiLayers.MODAL_BACKDROP);

    private final String label;
    private final float room;

    /** What the surface's root already stands in front of its band's base. */
    private final float rootOffset;

    Band(String label, float room, float rootOffset) {
      this.label = label;
      this.room = room;
      this.rootOffset = rootOffset;
    }
  }

  /** One surface in one state; {@code min} and {@code max} are relative to its root. */
  private record Depth(
      String surface,
      String state,
      Band band,
      float base,
      float min,
      float max,
      int geometries,
      String highest) {

    float inBand() {
      return max + band.rootOffset;
    }
  }

  /** A screen rectangle in pixels, origin bottom-left as the GUI bucket counts. */
  private record Rect(float left, float bottom, float right, float top) {

    /** What the layout reserves for an element: a padded one draws less than that. */
    static Rect laidOut(Spatial element) {
      Vector3f corner = element.getWorldTranslation();
      Vector3f size = element.getControl(GuiControl.class).getSize();
      return new Rect(corner.x, corner.y - size.y, corner.x + size.x, corner.y);
    }

    /** What an element covers on screen, from its quads. */
    static Rect drawn(Spatial element) {
      BoundingBox box = (BoundingBox) element.getWorldBound();
      Vector3f center = box.getCenter();
      return new Rect(
          center.x - box.getXExtent(),
          center.y - box.getYExtent(),
          center.x + box.getXExtent(),
          center.y + box.getYExtent());
    }

    Rect intersection(Rect other) {
      return new Rect(
          Math.max(left, other.left),
          Math.max(bottom, other.bottom),
          Math.min(right, other.right),
          Math.min(top, other.top));
    }

    boolean isEmpty() {
      return right <= left || top <= bottom;
    }

    @Override
    public String toString() {
      return isEmpty()
          ? "none"
          : String.format(
              Locale.ROOT,
              "x %.0f..%.0f, y %.0f..%.0f (%.0f x %.0f)",
              left,
              right,
              bottom,
              top,
              right - left,
              top - bottom);
    }
  }

  /** One action of the script, and what is read once the interface has settled behind it. */
  private record Step(Runnable action, Runnable reading) {}

  @Test
  void measureDepthsAndPhotographTheOverlaps() throws Exception {
    Files.createDirectories(OUT.resolve("states"));
    CompletableFuture<String> result = new CompletableFuture<>();
    BaselineApp app = new BaselineApp(result);
    var settings = new AppSettings(true);
    settings.setResolution(WIDTH, HEIGHT);
    app.setSettings(settings);
    app.setShowSettings(false);
    app.start(JmeContext.Type.OffscreenSurface);
    String report = result.get(300, TimeUnit.SECONDS);
    Files.writeString(OUT.resolve("report.txt"), report, StandardCharsets.UTF_8);
    System.out.print(report);
  }

  /** Mounts the interface, then plays the script one step at a time. */
  private static final class BaselineApp extends SimpleApplication {

    private final CompletableFuture<String> result;
    private final List<Step> script = new ArrayList<>();
    private final List<Depth> depths = new ArrayList<>();
    private final List<String> overlaps = new ArrayList<>();

    private FrameBuffer frameBuffer;
    private ApplicationContext context;
    private MissionEntry followed;
    private ScenarioBrowserWidget scenarios;
    private Spatial openList;
    private int step;
    private int frame;

    BaselineApp(CompletableFuture<String> result) {
      this.result = result;
    }

    @Override
    public void simpleInitApp() {
      setDisplayFps(false);
      setDisplayStatView(false);
      flyCam.setEnabled(false);
      GuiGlobals.initialize(this);
      OrekitService.get().initialize();
      BaseStyles.loadGlassStyle();
      GuiGlobals.getInstance().getStyles().setDefaultStyle("base");
      try {
        AssetFactory.init(assetManager);
      } catch (OrbitlabException alreadyInitialized) {
        // A previous probe of this JVM initialized it.
      }
      AppStyles.init(assetManager);

      // One sample: a multisampled buffer reads back black without any error.
      frameBuffer = new FrameBuffer(WIDTH, HEIGHT, 1);
      frameBuffer.setDepthTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.Depth));
      frameBuffer.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.RGBA8));
      viewPort.setBackgroundColor(new ColorRGBA(0.01f, 0.012f, 0.02f, 1f));
      viewPort.setOutputFrameBuffer(frameBuffer);
      guiViewPort.setOutputFrameBuffer(frameBuffer);

      context = new ApplicationContext(null, rootNode, guiNode);
      context.clock().pause();
      registerMissions();
      stateManager.attachAll(
          new TimelineWidgetAppState(context),
          new TelemetryWidgetAppState(context),
          new MissionTimelineAppState(context),
          new MissionDisplayPanelAppState(context),
          new MissionPanelWidgetAppState(context),
          new MissionWizardAppState(context));

      scriptPermanentSurfaces();
      scriptManagementWindow();
      scriptScenarios();
      scriptWizard();
    }

    @Override
    public void simpleUpdate(float tpf) {
      if (scenarios != null) {
        scenarios.update(tpf, cam);
      }
      if (step >= script.size()) {
        return;
      }
      Step current = script.get(step);
      if (frame == 0) {
        current.action().run();
      }
      if (frame < SETTLE_FRAMES) {
        frame++;
        return;
      }
      current.reading().run();
      frame = 0;
      step++;
      if (step == script.size()) {
        result.complete(report());
        stop();
      }
    }

    /** Replaces JME's own handler, which opens an error window and leaves the caller waiting. */
    @Override
    public void handleError(String message, Throwable error) {
      result.completeExceptionally(new IllegalStateException(message, error));
      stop();
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    private void then(Runnable action, Runnable reading) {
      script.add(new Step(action, reading));
    }

    private void then(Runnable action) {
      then(action, () -> {});
    }

    private void scriptPermanentSurfaces() {
      then(
          () -> publish(new EventBus.UiNavigationEvent.OpenMissionDisplay()),
          () -> measure("display panel", "full page", Band.FREE_WINDOW, displayPanel()));
      then(
          () -> hover(displayPanel(), true),
          () -> measure("display panel", "every tooltip", Band.FREE_WINDOW, displayPanel()));
      then(
          () -> hover(displayPanel(), false),
          () -> measure("telemetry", "followed mission", Band.FREE_WINDOW, telemetry()));
      then(() -> {}, () -> measure("time capsule", "running date", Band.TIMELINE, capsule()));
      then(this::enterDate);
      then(
          this::rejectDate,
          () -> measure("time capsule", "refused date", Band.TIMELINE, capsule()));
      then(() -> runKey(dateField(), KeyInput.KEY_ESCAPE));
      then(
          () -> click(context.guiGraph().getTimelineNode(), "TIMELINE"),
          () -> measure("mission timeline", "playhead", Band.TIMELINE, missionTimeline()));
      then(
          this::openLongestTooltip,
          () -> measure("mission timeline", "tooltip", Band.TIMELINE, missionTimeline()));
      then(
          () -> context.clock().seek(followed.mission().getInitialDate().shiftedBy(-3600.0)),
          () -> measure("mission timeline", "tooltip + badge", Band.TIMELINE, missionTimeline()));
      then(
          () -> {
            closeTimelineTooltip();
            context.clock().seek(followed.mission().getInitialDate().shiftedBy(600.0));
          });
    }

    private void scriptManagementWindow() {
      then(
          () -> publish(new EventBus.UiNavigationEvent.OpenMissionManagement()),
          () -> {
            measure("management", "full page", Band.FREE_WINDOW, management());
            capture("1a-management-centred");
            reportBottomBand("1a, management as it opens");
          });
      then(
          () -> {
            Spatial window = management();
            Rect header = Rect.laidOut(partsFromTop(window).getFirst());
            window.move(0f, -HEIGHT, 0f);
            WindowDragHandler.clamp(window, WIDTH, HEIGHT, header.top() - header.bottom());
          },
          () -> {
            capture("1b-management-lowest");
            reportBottomBand("1b, management dragged as low as it goes");
          });
      then(
          () -> hover(management(), true),
          () -> measure("management", "every tooltip", Band.FREE_WINDOW, management()));
      then(
          () -> {
            hover(management(), false);
            click(management(), "DETAILS >");
          },
          () -> measure("management", "details", Band.FREE_WINDOW, management()));
      then(() -> context.hudSurfaces().dismissTopmost());
    }

    private void scriptScenarios() {
      for (ScenarioBrowserMode mode : ScenarioBrowserMode.values()) {
        String name = mode.name().toLowerCase(Locale.ROOT);
        then(
            () -> openScenarios(mode),
            () -> measure("scenarios", name + ", full page", Band.MODAL, modal()));
        then(
            () -> hover(modal(), true),
            () -> measure("scenarios", name + ", hovered", Band.MODAL, modal()));
        then(
            () -> {
              scenarios.close();
              scenarios = null;
            });
      }
    }

    private void scriptWizard() {
      then(
          () -> publish(new EventBus.UiNavigationEvent.OpenMissionWizard()),
          () -> measure("wizard", "mission", Band.MODAL, modal()));
      then(() -> click(modal(), "SITE"), () -> measure("wizard", "site", Band.MODAL, modal()));
      scriptListUnderDialog("site", "2b-list-and-dialog-site");
      then(
          () -> click(modal(), "PARAMETERS"),
          () -> measure("wizard", "parameters", Band.MODAL, modal()));
      then(
          () -> click(modal(), "planning"),
          () -> measure("wizard", "planning, no node", Band.MODAL, modal()));
      then(
          () -> emptyField(modal()).setText("120"),
          () -> measure("wizard", "planning, node typed", Band.MODAL, modal()));
      then(
          () -> click(modal(), "LAUNCHER"),
          () -> measure("wizard", "launcher", Band.MODAL, modal()));
      scriptListUnderDialog("launcher", "2a-list-and-dialog-launcher");
    }

    private void scriptListUnderDialog(String stepName, String image) {
      then(
          () -> openList = toggleList(modal()),
          () -> measure("wizard", stepName + ", list open", Band.MODAL, modal()));
      then(
          () -> context.hudSurfaces().dismissTopmost(),
          () -> {
            capture(image);
            reportListAgainstDialog(stepName);
          });
      then(
          () -> {
            context.hudSurfaces().dismissTopmost();
            toggleList(modal());
          });
    }

    // -------------------------------------------------------------------------------------------
    // Surfaces
    // -------------------------------------------------------------------------------------------

    private Spatial displayPanel() {
      return windowRoot(context.guiGraph().getMissionPanelNode(), HudWindow.MISSION_PANEL);
    }

    private Spatial management() {
      return windowRoot(context.guiGraph().getMissionPanelNode(), HudWindow.MISSION_MANAGEMENT);
    }

    private Spatial modal() {
      return childAt(context.guiGraph().getModalNode(), UiLayers.MODAL);
    }

    private Spatial dialog() {
      return childAt(context.guiGraph().getModalNode(), UiLayers.DIALOG);
    }

    private Spatial telemetry() {
      return windowRoot(context.guiGraph().getTelemetryNode(), HudWindow.TELEMETRY);
    }

    private static Spatial windowRoot(Node parent, String windowName) {
      for (Spatial child : parent.getChildren()) {
        Optional<Spatial> marked = HudWindowRoot.containing(child);
        if (marked.isPresent() && windowName.equals(HudWindowRoot.nameOf(marked.get()))) {
          return child;
        }
      }
      throw new IllegalStateException("no window " + windowName + " under " + parent.getName());
    }

    private Spatial capsule() {
      return bandOfHeight(TimelineWidget.CAPSULE_HEIGHT);
    }

    private Spatial missionTimeline() {
      return bandOfHeight(MissionTimelineWidget.HEIGHT);
    }

    /** The two bands and the toggle share one node and one depth: only their height tells them. */
    private Spatial bandOfHeight(float height) {
      for (Spatial child : context.guiGraph().getTimelineNode().getChildren()) {
        if (child.getControl(GuiControl.class).getPreferredSize().y == height) {
          return child;
        }
      }
      throw new IllegalStateException("no band of height " + height);
    }

    private static Spatial childAt(Node parent, float z) {
      for (Spatial child : parent.getChildren()) {
        if (child.getLocalTranslation().z == z && child.getControl(GuiControl.class) != null) {
          return child;
        }
      }
      throw new IllegalStateException("no surface at depth " + z + " under " + parent.getName());
    }

    private TextField dateField() {
      return all(capsule(), TextField.class).getFirst();
    }

    // -------------------------------------------------------------------------------------------
    // Gestures
    // -------------------------------------------------------------------------------------------

    private void publish(EventBus.UiNavigationEvent event) {
      context.eventBus().publishUiNavigation(event);
    }

    private static void hover(Spatial surface, boolean entering) {
      MouseMotionEvent event = new MouseMotionEvent(0, 0, 0, 0, 0, 0);
      for (Spatial target : all(surface, Spatial.class)) {
        MouseEventControl control = target.getControl(MouseEventControl.class);
        if (control == null) {
          continue;
        }
        if (entering) {
          control.mouseEntered(event, target, null);
        } else {
          control.mouseExited(event, target, null);
        }
      }
    }

    /** Clicks what carries this text: the button itself, or the nearest element that listens. */
    private static Spatial click(Spatial surface, String text) {
      for (Label label : all(surface, Label.class)) {
        if (!text.equals(label.getText())) {
          continue;
        }
        if (label instanceof Button button) {
          button.click();
          return button;
        }
        for (Spatial target = label; target != surface; target = target.getParent()) {
          if (target.getControl(MouseEventControl.class) != null) {
            click(target);
            return target;
          }
        }
      }
      throw new IllegalStateException("nothing to click reads \"" + text + '"');
    }

    private static void click(Spatial target) {
      MouseEventControl control = target.getControl(MouseEventControl.class);
      Vector3f at = target.getWorldTranslation();
      for (boolean pressed : new boolean[] {true, false}) {
        control.mouseButtonEvent(
            new MouseButtonEvent(MouseInput.BUTTON_LEFT, pressed, (int) at.x, (int) at.y),
            target,
            target);
      }
    }

    private static void runKey(TextField field, int keyCode) {
      KeyAction key = new KeyAction(keyCode);
      field.getActionMap().get(key).keyAction(null, key);
    }

    /** Clicks the date: the target is a transparent panel lying over the label, not the label. */
    private void enterDate() {
      String now = TimeConverter.formatDate(context.clock().now());
      Label date =
          all(capsule(), Label.class).stream()
              .filter(label -> now.equals(label.getText()))
              .findFirst()
              .orElseThrow();
      Spatial target =
          ((Node) capsule())
              .getChildren().stream()
                  .filter(child -> child.getControl(MouseEventControl.class) != null)
                  .filter(child -> !Rect.laidOut(child).intersection(Rect.laidOut(date)).isEmpty())
                  .findFirst()
                  .orElseThrow();
      click(target);
    }

    private void rejectDate() {
      TextField field = dateField();
      field.setText("not a date");
      runKey(field, KeyInput.KEY_RETURN);
    }

    /** Sweeps the track and stops where the tooltip lists the most transitions. */
    private void openLongestTooltip() {
      Spatial track = track();
      float left = track.getWorldTranslation().x;
      float busiest = left;
      int mostLabels = 0;
      for (int offset = 0; offset < MissionTimelineWidget.TRACK_WIDTH; offset += 2) {
        float x = left + offset;
        moveCursor(track, x);
        int labels = all(missionTimeline(), Label.class).size();
        if (labels > mostLabels) {
          mostLabels = labels;
          busiest = x;
        }
      }
      moveCursor(track, busiest);
    }

    private void closeTimelineTooltip() {
      Spatial track = track();
      track
          .getControl(CursorEventControl.class)
          .cursorExited(new CursorMotionEvent(guiViewPort, track, 0f, 0f, 0, 0, null), track, null);
    }

    private void moveCursor(Spatial track, float x) {
      track
          .getControl(CursorEventControl.class)
          .cursorMoved(new CursorMotionEvent(guiViewPort, track, x, 0f, 0, 0, null), track, null);
    }

    private Spatial track() {
      return all(missionTimeline(), Spatial.class).stream()
          .filter(spatial -> spatial.getControl(CursorEventControl.class) != null)
          .findFirst()
          .orElseThrow();
    }

    /** Opens or closes the list of the wizard step on screen; returns its element once open. */
    private static Spatial toggleList(Spatial wizard) {
      List<String> choices =
          new ArrayList<>(Payloads.all().stream().map(PayloadModel::displayName).toList());
      choices.add("Kourou - French Guiana");
      String shown =
          all(wizard, Label.class).stream()
              .map(Label::getText)
              .filter(choices::contains)
              .findFirst()
              .orElseThrow();
      Node owner = click(wizard, shown).getParent();
      return owner.getChild(owner.getQuantity() - 1);
    }

    private static TextField emptyField(Spatial surface) {
      return all(surface, TextField.class).stream()
          .filter(field -> field.getText().isEmpty())
          .findFirst()
          .orElseThrow();
    }

    private void openScenarios(ScenarioBrowserMode mode) {
      List<ScenarioBrowserWidget.Row> rows = new ArrayList<>();
      for (int i = 1; i <= 24; i++) {
        rows.add(
            new ScenarioBrowserWidget.Row(
                "scenario-" + i, String.format(Locale.ROOT, "2026-12-%02d 10:00", i), 1 + i % 5));
      }
      scenarios = new ScenarioBrowserWidget(mode);
      scenarios.attachTo(context.guiGraph().getModalNode());
      scenarios.setRows(rows, "scenario-2");
    }

    // -------------------------------------------------------------------------------------------
    // Readings
    // -------------------------------------------------------------------------------------------

    private void measure(String surface, String state, Band band, Spatial root) {
      List<Geometry> geometries = all(root, Geometry.class);
      if (geometries.isEmpty()) {
        throw new IllegalStateException(surface + " draws nothing in state " + state);
      }
      float base = root.getWorldTranslation().z;
      Comparator<Geometry> byDepth = Comparator.comparingDouble(g -> g.getWorldTranslation().z);
      Geometry lowest = geometries.stream().min(byDepth).orElseThrow();
      Geometry highest = geometries.stream().max(byDepth).orElseThrow();
      depths.add(
          new Depth(
              surface,
              state,
              band,
              base,
              lowest.getWorldTranslation().z - base,
              highest.getWorldTranslation().z - base,
              geometries.size(),
              pathTo(highest, root)));
      capture("states/" + (surface + '-' + state).replaceAll("[^a-z]+", "-"));
    }

    /** The elements that raise {@code leaf} above {@code root}, each with what it adds. */
    private static String pathTo(Spatial leaf, Spatial root) {
      List<String> path = new ArrayList<>();
      for (Spatial s = leaf; s != root; s = s.getParent()) {
        float z = s.getLocalTranslation().z;
        boolean named = s instanceof Label label && !label.getText().isBlank();
        if (z != 0f || named) {
          path.addFirst(
              String.format(
                  Locale.ROOT,
                  "%s%s %+.3f",
                  s.getClass().getSimpleName(),
                  named ? " \"" + ((Label) s).getText() + '"' : "",
                  z));
        }
      }
      return String.join(" > ", path);
    }

    private void reportBottomBand(String scene) {
      Rect whole = Rect.drawn(management());
      Rect footer = Rect.drawn(partsFromTop(management()).getLast());
      overlaps.add(String.format(Locale.ROOT, "%n%s%n", scene));
      overlaps.add(String.format(Locale.ROOT, "  management        %s%n", whole));
      overlaps.add(String.format(Locale.ROOT, "  its footer        %s%n", footer));
      Map<String, Spatial> bands = new TreeMap<>();
      bands.put("time capsule", capsule());
      bands.put("mission timeline", missionTimeline());
      for (Map.Entry<String, Spatial> band : bands.entrySet()) {
        Rect rect = Rect.drawn(band.getValue());
        overlaps.add(
            String.format(
                Locale.ROOT,
                "  %-17s %s%n    under management: %s%n    under its footer: %s%n",
                band.getKey(),
                rect,
                whole.intersection(rect),
                footer.intersection(rect)));
      }
    }

    /**
     * A window's direct parts, header first. Ordered by place, not by rank: the window's own
     * background is a child like the others and sits anywhere among them.
     */
    private static List<Spatial> partsFromTop(Spatial window) {
      return ((Node) window)
          .getChildren().stream()
              .filter(child -> child.getControl(GuiControl.class) != null)
              .sorted(Comparator.comparingDouble(child -> -child.getWorldTranslation().y))
              .toList();
    }

    private void reportListAgainstDialog(String stepName) {
      float[] list = depthRange(openList);
      float[] dialog = depthRange(dialog());
      String order;
      if (list[0] > dialog[1]) {
        order = "the whole list is drawn over the dialog";
      } else if (dialog[0] > list[1]) {
        order = "the whole dialog is drawn over the list";
      } else {
        order = "the two are interleaved";
      }
      Rect listRect = Rect.drawn(openList);
      Rect dialogRect = Rect.drawn(dialog());
      overlaps.add(
          String.format(
              Locale.ROOT,
              "%nlist against dialog, %s step%n"
                  + "  list    z %.3f..%.3f   %s%n"
                  + "  dialog  z %.3f..%.3f   %s%n"
                  + "  common  %s%n  %s%n",
              stepName,
              list[0],
              list[1],
              listRect,
              dialog[0],
              dialog[1],
              dialogRect,
              listRect.intersection(dialogRect),
              order));
    }

    private static float[] depthRange(Spatial surface) {
      float min = Float.POSITIVE_INFINITY;
      float max = Float.NEGATIVE_INFINITY;
      for (Geometry geometry : all(surface, Geometry.class)) {
        float z = geometry.getWorldTranslation().z;
        min = Math.min(min, z);
        max = Math.max(max, z);
      }
      return new float[] {min, max};
    }

    private static <T extends Spatial> List<T> all(Spatial root, Class<T> type) {
      List<T> found = new ArrayList<>();
      root.depthFirstTraversal(
          spatial -> {
            if (type.isInstance(spatial)) {
              found.add(type.cast(spatial));
            }
          });
      return found;
    }

    private String report() {
      StringBuilder text = new StringBuilder();
      text.append(
          String.format(
              Locale.ROOT,
              "%-17s %-22s %7s %8s %8s %6s  %s%n",
              "surface",
              "state",
              "base z",
              "min",
              "max",
              "geoms",
              "highest element"));
      for (Depth d : depths) {
        text.append(
            String.format(
                Locale.ROOT,
                "%-17s %-22s %7.1f %8.3f %8.3f %6d  %s%n",
                d.surface(),
                d.state(),
                d.base(),
                d.min(),
                d.max(),
                d.geometries(),
                d.highest()));
      }
      text.append(String.format(Locale.ROOT, "%nverdict by band%n"));
      Map<Band, List<Depth>> byBand = depths.stream().collect(Collectors.groupingBy(Depth::band));
      for (Band band : Band.values()) {
        Depth deepest =
            byBand.get(band).stream().max(Comparator.comparingDouble(Depth::inBand)).orElseThrow();
        text.append(
            String.format(
                Locale.ROOT,
                "  %-13s %8.3f of %3.0f  %s  (%s, %s)%n",
                band.label,
                deepest.inBand(),
                band.room,
                deepest.inBand() < band.room ? "holds" : "DOES NOT HOLD",
                deepest.surface(),
                deepest.state()));
      }
      return text.append(String.join("", overlaps)).toString();
    }

    /** Writes the last rendered frame, as a screen would show it. */
    private void capture(String name) {
      ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
      renderer.readFrameBufferWithFormat(frameBuffer, pixels, Image.Format.RGBA8);
      BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
      boolean uniform = true;
      for (int y = 0; y < HEIGHT; y++) {
        for (int x = 0; x < WIDTH; x++) {
          int i = (y * WIDTH + x) * 4;
          int rgb =
              srgb(pixels.get(i)) << 16 | srgb(pixels.get(i + 1)) << 8 | srgb(pixels.get(i + 2));
          image.setRGB(x, HEIGHT - 1 - y, rgb);
          uniform &= image.getRGB(x, HEIGHT - 1 - y) == image.getRGB(0, HEIGHT - 1);
        }
      }
      if (uniform) {
        throw new IllegalStateException("blank image: " + name);
      }
      try {
        ImageIO.write(image, "png", OUT.resolve(name + ".png").toFile());
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }

    /** The buffer holds linear light, which the window's own surface would have encoded. */
    private static int srgb(byte linear) {
      double v = (linear & 0xff) / 255.0;
      double encoded = v <= 0.0031308 ? 12.92 * v : 1.055 * Math.pow(v, 1 / 2.4) - 0.055;
      return (int) Math.round(encoded * 255);
    }

    // -------------------------------------------------------------------------------------------
    // Synthetic missions
    // -------------------------------------------------------------------------------------------

    /**
     * Nine missions: the first page of the management window then shows the six statuses over its
     * seven rows, with a second page behind, and the display panel has more ready missions than it
     * has rows. The first one is followed and selected; it is a geostationary one, the longest
     * stage chain there is to list.
     */
    private void registerMissions() {
      AbsoluteDate launch = context.clock().now();
      followed = ready("Geostationary relay", MissionType.GEO, launch);
      context.missionContext().addMission(followed);

      MissionEntry computing = mission("Polar survey", MissionType.LEO, launch);
      computing.mission().setStatus(MissionStatus.COMPUTING);
      MissionProgress progress = new MissionProgress();
      progress.start();
      computing.setProgress(progress);
      context.missionContext().addMission(computing);

      addWithStatus("Coastal imager", MissionStatus.DRAFT, launch);

      MissionEntry failed = mission("Heavy demonstrator", MissionType.LEO, launch);
      failed.mission().setStatus(MissionStatus.FAILED);
      failed.setLastError("The upper stage runs dry before the target orbit");
      context.missionContext().addMission(failed);

      addWithStatus("Night imager", MissionStatus.CREATING, launch);
      addWithStatus("Radar mapper", MissionStatus.UPDATING, launch);
      for (String name : List.of("Ocean altimeter", "Cloud profiler", "Ice monitor")) {
        context.missionContext().addMission(ready(name, MissionType.LEO, launch));
      }
      context.missionContext().setSelectedMissionId(followed.id());
      context.clock().seek(launch.shiftedBy(600.0));
    }

    private void addWithStatus(String name, MissionStatus status, AbsoluteDate launch) {
      MissionEntry entry = mission(name, MissionType.LEO, launch);
      entry.mission().setStatus(status);
      context.missionContext().addMission(entry);
    }

    private static MissionEntry mission(String name, MissionType type, AbsoluteDate launch) {
      Map<String, Object> values = new HashMap<>();
      values.put("MISSION_NAME", name);
      values.put("LAUNCH_SITE_NAME", "Kourou - French Guiana");
      values.put("LAUNCH_SITE_LAT", 5.23);
      values.put("LAUNCH_SITE_LONG", -52.77);
      values.put("LAUNCH_SITE_ALT", 0.0);
      values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
      values.put("PAYLOAD_TYPE", type == MissionType.GEO ? "GEO_SAT" : "EARTH_OBS_SAT");
      values.put("PAYLOAD_MASS", type == MissionType.GEO ? 2_000.0 : 10_000.0);
      values.put("LEO_PERIGEE_ALT", 400.0);
      values.put("LEO_APOGEE_ALT", 400.0);
      values.put("GTO_PARKING_ALT", 400.0);
      MissionEntry entry = new MissionEntry(MissionFactory.specFromWizardValues(values, type));
      entry.mission().setInitialDate(launch);
      entry.setScheduledDate(launch);
      return entry;
    }

    private static MissionEntry ready(String name, MissionType type, AbsoluteDate launch) {
      MissionEntry entry = mission(name, type, launch);
      Mission mission = entry.mission();
      entry.setEphemeris(ephemeris(mission, launch));
      OrbitElements orbit = new OrbitElements(6_778_137.0, 0.001, 0.0913, 393_000.0, 407_000.0);
      entry.setAchievedOrbit(new AchievedOrbit(orbit, orbit));
      List<StagePerformance> stages =
          mission.getStages().stream()
              .map(s -> new StagePerformance(s.getName(), 90_000, 80_000, 10_000, 850, 420))
              .toList();
      entry.setPerformanceReport(new MissionPerformanceReport(stages, 9_400, 900_000, 12_000));
      mission.setStatus(MissionStatus.READY);
      return entry;
    }

    /**
     * A circular flight through the mission's own stages. The first ones are short, as an ascent's
     * are, so their markers fall close enough to be grouped on the track.
     */
    private static MissionEphemeris ephemeris(Mission mission, AbsoluteDate launch) {
      double radius = 6_778_137.0;
      double rate = Math.sqrt(3.986004418e14 / (radius * radius * radius));
      int samples = 12;
      List<MissionEphemerisPoint> points = new ArrayList<>();
      double start = 0.0;
      int index = 0;
      for (MissionStage stage : mission.getStages()) {
        double duration = index < 4 ? 40.0 : 1_500.0;
        for (int k = 0; k < samples; k++) {
          double t = start + k * duration / samples;
          double angle = rate * t;
          points.add(
              new MissionEphemerisPoint(
                  launch.shiftedBy(t),
                  new Vector3D(radius * Math.cos(angle), radius * Math.sin(angle), 0.0),
                  new Vector3D(
                      -radius * rate * Math.sin(angle), radius * rate * Math.cos(angle), 0.0),
                  stage.getName(),
                  index % 2 == 0,
                  20_000.0,
                  400_000.0,
                  TrajectoryArc.earth()));
        }
        start += duration;
        index++;
      }
      return new MissionEphemeris(points);
    }
  }
}
