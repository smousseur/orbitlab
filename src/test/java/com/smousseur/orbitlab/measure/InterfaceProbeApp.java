package com.smousseur.orbitlab.measure;

import com.jme3.app.SimpleApplication;
import com.jme3.bounding.BoundingBox;
import com.jme3.font.BitmapText;
import com.jme3.input.InputManager;
import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.util.BufferUtils;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.MouseEventControl;
import com.simsilica.lemur.focus.FocusNavigationFunctions;
import com.simsilica.lemur.style.BaseStyles;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.PayloadModel;
import com.smousseur.orbitlab.states.mission.AppMenuBarAppState;
import com.smousseur.orbitlab.states.mission.MissionDisplayPanelAppState;
import com.smousseur.orbitlab.states.mission.MissionPanelWidgetAppState;
import com.smousseur.orbitlab.states.mission.MissionWatchAppState;
import com.smousseur.orbitlab.states.mission.MissionWizardAppState;
import com.smousseur.orbitlab.states.mission.NoticeAppState;
import com.smousseur.orbitlab.states.mission.TelemetryWidgetAppState;
import com.smousseur.orbitlab.states.time.MissionTimelineAppState;
import com.smousseur.orbitlab.states.time.TimelineWidgetAppState;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.NoticeCard;
import com.smousseur.orbitlab.ui.component.NoticeQueue;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;

/**
 * The interface mounted off-screen on synthetic missions, and a script played on it one action at a
 * time: what the probes of the interface share.
 *
 * <p>The surfaces are mounted by the production app states and driven by the events a user would
 * cause, so each one stands where it stands in the application. A probe says what to play in {@link
 * #script()} and what it found in {@link #report()}; its images and its report go to its own
 * directory.
 */
abstract class InterfaceProbeApp extends SimpleApplication {

  static final int WIDTH = 1280;
  static final int HEIGHT = 720;

  /** What the clock reads when the interface opens: dates are on screen, and two runs compare. */
  static final String START = "2026-12-20T10:00:00Z";

  /** Frames left to Lemur between an action and its reading: layouts settle over several. */
  private static final int SETTLE_FRAMES = 6;

  /**
   * Time left as well, since nothing holds these frames back: Lemur looks for what is under the
   * pointer every 16.7 ms at most, and six of them can go by in less.
   */
  private static final long SETTLE_NANOS = 50_000_000L;

  /** Four channels of one float each: how the frame is read back. */
  private static final int PIXEL_BYTES = 4 * Float.BYTES;

  /** A screen rectangle in pixels, origin bottom-left as the GUI bucket counts. */
  record Rect(float left, float bottom, float right, float top) {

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

  ApplicationContext context;

  /** The mission the telemetry and the mission timeline follow. */
  MissionEntry followed;

  private final Path out;
  private final CompletableFuture<String> result = new CompletableFuture<>();
  private final List<Step> script = new ArrayList<>();

  private FrameBuffer frameBuffer;
  private int step;
  private int frame;
  private long actedAt;

  /**
   * @param out the directory the images and the report are written to
   */
  InterfaceProbeApp(Path out) {
    this.out = out;
  }

  /** Writes the actions to play, with {@link #then}. Runs once the interface is mounted. */
  abstract void script();

  /** What the script found, once it has been played. */
  abstract String report();

  /** Mounts the interface, plays the script, and writes the report. */
  final void play() throws Exception {
    Files.createDirectories(out);
    var offscreen = new AppSettings(true);
    offscreen.setResolution(WIDTH, HEIGHT);
    setSettings(offscreen);
    setShowSettings(false);
    start(JmeContext.Type.OffscreenSurface);
    String report;
    try {
      report = result.get(300, TimeUnit.SECONDS);
    } finally {
      // A window opened while another one closes crashes the whole JVM inside GLFW. A script that
      // threw took the render thread with it, and waiting for that one would never end.
      stop(!result.isCompletedExceptionally());
    }
    Files.writeString(out.resolve("report.txt"), report, StandardCharsets.UTF_8);
    System.out.print(report);
  }

  @Override
  public void simpleInitApp() {
    setDisplayFps(false);
    setDisplayStatView(false);
    flyCam.setEnabled(false);
    GuiGlobals.initialize(this);
    GuiGlobals.getInstance()
        .getInputMapper()
        .map(
            FocusNavigationFunctions.F_ACTIVATE, com.simsilica.lemur.input.Button.JOYSTICK_BUTTON3);
    OrekitService.get().initialize();
    BaseStyles.loadGlassStyle();
    GuiGlobals.getInstance().getStyles().setDefaultStyle("base");
    try {
      AssetFactory.init(assetManager);
    } catch (OrbitlabException alreadyInitialized) {
      // A previous probe of this JVM initialized it.
    }
    AppStyles.init(assetManager);

    // One sample: a multisampled buffer reads back black without any error. Sixteen bits a channel:
    // the buffer holds linear light, and eight would leave a dark skin some fifteen levels.
    frameBuffer = new FrameBuffer(WIDTH, HEIGHT, 1);
    frameBuffer.setDepthTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.Depth));
    frameBuffer.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.RGBA16F));
    viewPort.setBackgroundColor(new ColorRGBA(0.01f, 0.012f, 0.02f, 1f));
    viewPort.setOutputFrameBuffer(frameBuffer);
    guiViewPort.setOutputFrameBuffer(frameBuffer);

    context = new ApplicationContext(null, rootNode, guiNode);
    context.clock().pause();
    context.clock().seek(TimeConverter.parseUtcDate(START).orElseThrow());
    followed = SyntheticMissions.register(context);
    stateManager.attachAll(
        new TimelineWidgetAppState(context),
        new TelemetryWidgetAppState(context),
        new MissionTimelineAppState(context),
        new AppMenuBarAppState(context),
        new MissionDisplayPanelAppState(context),
        new MissionPanelWidgetAppState(context),
        new MissionWatchAppState(context),
        new MissionWizardAppState(context),
        new NoticeAppState(context));
    script();
  }

  @Override
  public void simpleUpdate(float tpf) {
    if (step >= script.size()) {
      return;
    }
    Step current = script.get(step);
    if (frame == 0) {
      current.action().run();
      actedAt = System.nanoTime();
    }
    if (frame < SETTLE_FRAMES || System.nanoTime() - actedAt < SETTLE_NANOS) {
      frame++;
      return;
    }
    current.reading().run();
    frame = 0;
    step++;
    if (step == script.size()) {
      result.complete(report());
    }
  }

  /** Replaces JME's own handler, which opens an error window and leaves the caller waiting. */
  @Override
  public void handleError(String message, Throwable error) {
    result.completeExceptionally(new IllegalStateException(message, error));
  }

  final void then(Runnable action, Runnable reading) {
    script.add(new Step(action, reading));
  }

  final void then(Runnable action) {
    then(action, () -> {});
  }

  /**
   * Opens the MISSIONS panel the way the user does, by the entry of the WINDOWS menu: the menu on
   * one step, its entry on the next. Nothing is clicked while the panel is open, since the entry
   * would close a panel in front.
   */
  final void openMissionPanel() {
    then(
        () -> {
          if (!context.hudWindows().isOpen(HudWindow.MISSION_PANEL)) {
            click(context.guiGraph().getMissionPanelNode(), "WINDOWS");
          }
        });
    then(
        () -> {
          if (!context.hudWindows().isOpen(HudWindow.MISSION_PANEL)) {
            click(menu(), "Missions");
          }
        });
  }

  /**
   * Closes every card on screen by its cross. Three passes, each a frame apart, so that the cards
   * waiting for a place come in and are closed too, up to nine in all.
   */
  final void closeNotices() {
    for (int pass = 0; pass < NoticeQueue.MAX_SHOWN; pass++) {
      then(() -> notices().forEach(InterfaceProbeApp::closeNotice));
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Surfaces
  // ---------------------------------------------------------------------------------------------

  /** The cards in the bottom right corner, from the top of the stack down to the newest. */
  List<NoticeCard> notices() {
    Spatial layer = context.guiGraph().getModalNode().getChild(NoticeAppState.NODE_NAME);
    if (layer == null) {
      return List.of();
    }
    List<NoticeCard> cards = all(layer, NoticeCard.class);
    cards.sort(Comparator.comparingDouble(card -> -card.getWorldTranslation().y));
    return cards;
  }

  /** Closes a card as a click on its cross does. */
  static void closeNotice(NoticeCard card) {
    Geometry cross =
        all(card, Geometry.class).stream()
            .filter(geometry -> "icon-close".equals(textureOf(geometry)))
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("a card without its cross"));
    for (Spatial target = cross; target != card; target = target.getParent()) {
      if (target.getControl(MouseEventControl.class) != null) {
        click(target);
        return;
      }
    }
    throw new IllegalStateException("the cross of a card does not listen");
  }

  Spatial displayPanel() {
    return windowRoot(context.guiGraph().getMissionPanelNode(), HudWindow.MISSION_PANEL);
  }

  Spatial management() {
    return windowRoot(context.guiGraph().getMissionPanelNode(), HudWindow.MISSION_MANAGEMENT);
  }

  Spatial menu() {
    return childAt(context.guiGraph().getMissionPanelNode(), UiLayers.MENU_DROPDOWN);
  }

  Spatial modal() {
    return childAt(context.guiGraph().getModalNode(), UiLayers.MODAL);
  }

  Spatial dialog() {
    return childAt(context.guiGraph().getModalNode(), UiLayers.DIALOG);
  }

  Spatial telemetry() {
    return windowRoot(context.guiGraph().getTelemetryNode(), HudWindow.TELEMETRY);
  }

  /** The capsule shares its node with the mission timeline, which alone is marked as a window. */
  Spatial capsule() {
    return context.guiGraph().getTimelineNode().getChildren().stream()
        .filter(child -> HudWindowRoot.containing(child).isEmpty())
        .findFirst()
        .orElseThrow();
  }

  Spatial missionTimeline() {
    return windowRoot(context.guiGraph().getTimelineNode(), HudWindow.MISSION_TIMELINE);
  }

  static Spatial windowRoot(Node parent, String windowName) {
    for (Spatial child : parent.getChildren()) {
      Optional<Spatial> marked = HudWindowRoot.containing(child);
      if (marked.isPresent() && windowName.equals(HudWindowRoot.nameOf(marked.get()))) {
        return child;
      }
    }
    throw new IllegalStateException("no window " + windowName + " under " + parent.getName());
  }

  static Spatial childAt(Node parent, float z) {
    for (Spatial child : parent.getChildren()) {
      if (child.getLocalTranslation().z == z && child.getControl(GuiControl.class) != null) {
        return child;
      }
    }
    throw new IllegalStateException("no surface at depth " + z + " under " + parent.getName());
  }

  // ---------------------------------------------------------------------------------------------
  // Gestures
  // ---------------------------------------------------------------------------------------------

  void publish(EventBus.UiNavigationEvent event) {
    context.eventBus().publishUiNavigation(event);
  }

  static void hover(Spatial surface, boolean entering) {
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
  static Spatial click(Spatial surface, String text) {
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

  static void click(Spatial target) {
    MouseEventControl control = target.getControl(MouseEventControl.class);
    Vector3f at = target.getWorldTranslation();
    for (boolean pressed : new boolean[] {true, false}) {
      control.mouseButtonEvent(
          new MouseButtonEvent(MouseInput.BUTTON_LEFT, pressed, (int) at.x, (int) at.y),
          target,
          target);
    }
  }

  /** Opens or closes the list of the wizard step on screen; returns its element once open. */
  static Spatial toggleList(Spatial wizard) {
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

  static TextField emptyField(Spatial surface) {
    return all(surface, TextField.class).stream()
        .filter(field -> field.getText().isEmpty())
        .findFirst()
        .orElseThrow();
  }

  static <T extends Spatial> List<T> all(Spatial root, Class<T> type) {
    List<T> found = new ArrayList<>();
    root.depthFirstTraversal(
        spatial -> {
          if (type.isInstance(spatial)) {
            found.add(type.cast(spatial));
          }
        });
    return found;
  }

  /**
   * Hands an event to the input manager as the window would. It refuses events outside the moment
   * it polls its devices, and an off-screen surface has none to poll.
   */
  @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
  final void asTheWindowWould(Runnable event) {
    try {
      Field permitted = InputManager.class.getDeclaredField("eventsPermitted");
      permitted.setAccessible(true);
      permitted.setBoolean(inputManager, true);
      event.run();
      permitted.setBoolean(inputManager, false);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Elements
  // ---------------------------------------------------------------------------------------------

  static BitmapText written(Spatial surface, String text) {
    return all(surface, BitmapText.class).stream()
        .filter(candidate -> text.equals(candidate.getText().strip()))
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("nothing reads \"" + text + '"'));
  }

  /** The element drawn with this texture that is nearest to a text. */
  static Geometry wearing(Spatial surface, String texture, String beside) {
    return all(surface, Geometry.class).stream()
        .filter(geometry -> texture.equals(textureOf(geometry)))
        .min(nearestTo(written(surface, beside)))
        .orElseThrow(() -> new IllegalStateException("nothing wears " + texture));
  }

  static Comparator<Spatial> nearestTo(Spatial target) {
    return Comparator.comparingDouble(
        other -> other.getWorldBound().getCenter().distance(target.getWorldBound().getCenter()));
  }

  static String textureOf(Geometry geometry) {
    return textureOf(geometry.getMaterial());
  }

  /** The name of the image a material draws, or an empty text when it draws none. */
  static String textureOf(Material material) {
    for (MatParam param : material.getParams()) {
      if (param.getValue() instanceof Texture texture && texture.getKey() != null) {
        String path = texture.getKey().getName();
        return path.substring(path.lastIndexOf('/') + 1).replace(".png", "");
      }
    }
    return "";
  }

  // ---------------------------------------------------------------------------------------------
  // Images
  // ---------------------------------------------------------------------------------------------

  /** The pixels an area of the screen covers, as an image counts them: from its top. */
  static Rectangle pixels(Rect rect) {
    int left = (int) Math.floor(rect.left());
    int top = (int) Math.floor(HEIGHT - rect.top());
    int right = (int) Math.ceil(rect.right());
    int bottom = (int) Math.ceil(HEIGHT - rect.bottom());
    return new Rectangle(left, top, right - left, bottom - top);
  }

  /** Writes the last rendered frame, as a screen would show it, and returns it. */
  final BufferedImage capture(String name) {
    ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * PIXEL_BYTES);
    renderer.readFrameBufferWithFormat(frameBuffer, pixels, Image.Format.RGBA32F);
    BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
    boolean uniform = true;
    for (int y = 0; y < HEIGHT; y++) {
      for (int x = 0; x < WIDTH; x++) {
        int i = (y * WIDTH + x) * PIXEL_BYTES;
        int rgb =
            srgb(pixels.getFloat(i)) << 16
                | srgb(pixels.getFloat(i + Float.BYTES)) << 8
                | srgb(pixels.getFloat(i + 2 * Float.BYTES));
        image.setRGB(x, HEIGHT - 1 - y, rgb);
        uniform &= image.getRGB(x, HEIGHT - 1 - y) == image.getRGB(0, HEIGHT - 1);
      }
    }
    if (uniform) {
      throw new IllegalStateException("blank image: " + name);
    }
    Path file = out.resolve(name + ".png");
    try {
      Files.createDirectories(file.getParent());
      ImageIO.write(image, "png", file.toFile());
      return image;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The buffer holds linear light, which the window's own surface would have encoded. */
  private static int srgb(float linear) {
    double v = Math.clamp(linear, 0f, 1f);
    double encoded = v <= 0.0031308 ? 12.92 * v : 1.055 * Math.pow(v, 1 / 2.4) - 0.055;
    return (int) Math.round(encoded * 255);
  }
}
