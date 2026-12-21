package com.smousseur.orbitlab.measure;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.collision.CollisionResults;
import com.jme3.math.Ray;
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
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.OrbitLabApplication;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.app.dataset.DatasetChecker;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.measure.InterfaceProbeApp.Rect;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Starts the whole application off-screen and shows the solar system, then the Earth with the Moon,
 * with and without the orbits and the names the SHOW menu hides; it reads whether the points stay
 * put and clickable, and whether a hovered point gets its name back.
 *
 * <p>A probe, not a test: run alone, with {@code -Dorbitlab.probe=true --tests '*Ui16ShowProbe*'},
 * since the application refuses to start twice in one JVM; and with {@code
 * -Dorbitlab.probe.set=<name> -Dorbitlab.probe.against=<name>} to keep the images and to compare
 * them, see {@link ProbeAlbum}. It needs the dataset, and fails without starting anything when it
 * is missing.
 *
 * <p>The options are set through the menu, as the user does, and only when the menu offers them:
 * before they exist, the probe takes the frames every option being on and answers "no" for the
 * rest. The clock is stopped, so that a frame taken twice is the same frame.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui16ShowProbe {

  private static final int WIDTH = 1280;
  private static final int HEIGHT = 720;

  @Test
  void showAndHide() throws Exception {
    assertTrue(DatasetChecker.forThisBuild().check().ready(), "the dataset is not installed");
    ProbeAlbum album = ProbeAlbum.open("ui16", "show");
    CompletableFuture<String> done = new CompletableFuture<>();
    OrbitLabApplication application = new ProbedApplication(new Script(album, done), done);
    var settings = new AppSettings(true);
    settings.setResolution(WIDTH, HEIGHT);
    application.setSettings(settings);
    application.setShowSettings(false);
    application.start(JmeContext.Type.OffscreenSurface);
    String report;
    try {
      report = done.get(300, TimeUnit.SECONDS);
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

    private static final String DATE = "2026-12-20 10:00:00";

    /** For the planets, their orbits and their textures to be there, in seconds. */
    private static final float LOADING = 12f;

    /** For a hover to have faded in or out, and a name to be put in its place. */
    private static final float SETTLED = 1.5f;

    private static final String ORBITS = "Orbits";
    private static final String LABELS = "Labels";
    private static final String EARTH = "Earth";

    /** Every how many pixels the area of a hidden name is tried with the mouse. */
    private static final int PICK_STEP = 2;

    private final ProbeAlbum album;
    private final CompletableFuture<String> done;
    private final ProbeVerdicts verdicts = new ProbeVerdicts();
    private final List<Step> steps = new ArrayList<>();
    private final Map<String, Boolean> offeredOptions = new HashMap<>();

    private ApplicationContext context;
    private int step;
    private boolean acted;
    private boolean reached;
    private float settled;
    private boolean toRead;

    /** The Earth's icon, kept while its name is hidden and can no longer be searched for. */
    private Spatial earthIcon;

    private Vector3f earthDot;
    private Rect earthName;
    private BufferedImage earthViewAllShown;

    Script(ProbeAlbum album, CompletableFuture<String> done) {
      this.album = album;
      this.done = done;
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    private void write() {
      then(this::stopTheClock, () -> true, LOADING, () -> {});
      scriptSolarSystem();
      scriptEarthView();
    }

    private void scriptSolarSystem() {
      then(
          () -> {},
          () -> true,
          0f,
          () -> {
            String name = "01-solar-system";
            capture(name);
            verdicts.ask(
                name,
                "does SHOW offer Orbits and Labels?",
                offers(ORBITS) && offers(LABELS),
                true,
                "L2");
            verdicts.note(name, namesDrawn() + " names drawn");
            earthIcon = iconNamed(EARTH);
            earthDot = earthIcon == null ? null : dotOf(earthIcon);
            earthName = earthIcon == null ? null : nameArea(earthIcon);
            verdicts.note(
                name, "the Earth's dot at " + at(earthDot) + ", its name at " + earthName);
          });
      thenIfOffered(
          ORBITS,
          "02-without-orbits",
          () -> {
            String name = "02-without-orbits";
            capture(name);
            verdicts.ask(
                name, "are the orbits hidden?", !orbitDrawn(SolarSystemBody.EARTH), true, "L2");
            verdicts.ask(
                name, "is the Earth's point still there?", iconNamed(EARTH) != null, true, "L2");
          });
      thenIfOffered(
          LABELS,
          "03-without-labels",
          () -> {
            String name = "03-without-labels";
            capture(name);
            verdicts.ask(name, "how many names are drawn?", namesDrawn(), "0", "L2");
            Vector3f dot = earthIcon == null ? null : dotOf(earthIcon);
            verdicts.ask(
                name,
                "how far has the Earth's dot moved?",
                px(distance(earthDot, dot)),
                "0.0 px",
                "L2");
            verdicts.ask(
                name,
                "how many points of the Earth's hidden name answer the mouse?",
                String.valueOf(pointsAnswering(earthIcon, earthName)),
                "0",
                "L2");
          });
      then(
          () -> {
            if (offeredAndOff(LABELS) && earthIcon != null) {
              InterfaceProbeApp.hover(earthIcon, true);
            }
          },
          () -> true,
          SETTLED,
          () -> {
            String name = "04-earth-hovered-without-labels";
            if (offeredAndOff(LABELS)) {
              capture(name);
            }
            verdicts.ask(
                name,
                "does the hovered Earth get its name back?",
                offeredAndOff(LABELS) && EARTH.equals(textOf(earthIcon)),
                true,
                "L2");
            verdicts.ask(
                name,
                "do the other names stay hidden?",
                offeredAndOff(LABELS) && "1".equals(namesDrawn()),
                true,
                "L2");
          });
      then(
          () -> {
            if (earthIcon != null) {
              InterfaceProbeApp.hover(earthIcon, false);
            }
          },
          () -> true,
          SETTLED,
          () ->
              verdicts.ask(
                  "04-earth-hovered-without-labels",
                  "does the name go again once the pointer has left?",
                  offeredAndOff(LABELS) && textOf(earthIcon).isEmpty(),
                  true,
                  "L2"));
      thenTurnBackOn(LABELS);
    }

    private void scriptEarthView() {
      then(
          () -> context.cameraTransition().requestPlanet(SolarSystemBody.EARTH),
          () -> !context.cameraTransition().isActive(),
          SETTLED,
          () -> {
            String name = "05-earth-view";
            earthViewAllShown = capture(name);
            verdicts.note(name, namesDrawn() + " names drawn");
          });
      thenIfOffered(
          ORBITS,
          "06-earth-view-without-orbits",
          () -> {
            String name = "06-earth-view-without-orbits";
            capture(name);
            verdicts.ask(
                name, "is the Moon's orbit hidden?", !orbitDrawn(SolarSystemBody.MOON), true, "L2");
          });
      thenIfOffered(
          LABELS,
          "07-earth-view-without-labels",
          () -> {
            String name = "07-earth-view-without-labels";
            capture(name);
            verdicts.ask(name, "how many names are drawn?", namesDrawn(), "0", "L2");
          });
      thenTurnBackOn(LABELS);
      then(
          () -> {},
          () -> true,
          SETTLED,
          () -> {
            String name = "08-earth-view-all-shown-again";
            BufferedImage again = capture(name);
            verdicts.ask(
                name,
                "pixels changed from 05, every option being on again",
                String.valueOf(differingPixels(earthViewAllShown, again)),
                "0",
                "L2");
          });
    }

    /**
     * Turns an option off from the menu and reads the frame, then leaves it off for the next steps;
     * does nothing when the menu does not offer the option.
     */
    private void thenIfOffered(String option, String situation, Runnable reading) {
      then(
          () -> toggle(option, false),
          () -> true,
          SETTLED,
          () -> {
            if (offeredAndOff(option)) {
              reading.run();
            } else {
              verdicts.ask(situation, "does SHOW offer " + option + "?", false, true, "L2");
            }
          });
      if (ORBITS.equals(option)) {
        thenTurnBackOn(ORBITS);
      }
    }

    private void thenTurnBackOn(String option) {
      then(() -> toggle(option, true), () -> true, SETTLED, () -> {});
    }

    // -------------------------------------------------------------------------------------------
    // Gestures
    // -------------------------------------------------------------------------------------------

    private void stopTheClock() {
      context.clock().pause();
      context.clock().seek(TimeConverter.parseUtcDate(DATE).orElseThrow());
    }

    /**
     * Opens SHOW, ticks or unticks an entry to the wanted state, and closes the menu again, so that
     * it is not in the frame.
     */
    private void toggle(String option, boolean on) {
      if (entry(option) != null && isTicked(option) != on) {
        InterfaceProbeApp.click(menuNode(), option);
      }
      closeTheMenu();
    }

    private void closeTheMenu() {
      if (isMenuOpen()) {
        context.hudSurfaces().dismissTopmost();
      }
    }

    /** The entry of SHOW that reads this, the menu being opened for it, or {@code null}. */
    private Button entry(String option) {
      if (!isMenuOpen()) {
        InterfaceProbeApp.click(titleOf("SHOW"));
      }
      return InterfaceProbeApp.all(menuNode(), Button.class).stream()
          .filter(button -> option.equals(button.getText()))
          .findFirst()
          .orElse(null);
    }

    private boolean offers(String option) {
      boolean offered = entry(option) != null;
      closeTheMenu();
      return offered;
    }

    private boolean offeredAndOff(String option) {
      return switch (option) {
        case ORBITS -> isOffered(ORBITS) && !orbitsOn();
        case LABELS -> isOffered(LABELS) && !labelsOn();
        default -> false;
      };
    }

    private boolean isOffered(String option) {
      return offeredOptions.computeIfAbsent(option, this::offers);
    }

    /** Whether the option is on, read back from the application's own settings. */
    private boolean isTicked(String option) {
      return switch (option) {
        case ORBITS -> orbitsOn();
        case LABELS -> labelsOn();
        default -> throw new IllegalArgumentException(option);
      };
    }

    private boolean orbitsOn() {
      return setting("isOrbitsVisible");
    }

    private boolean labelsOn() {
      return setting("isLabelsVisible");
    }

    /**
     * Reads a display setting by its name: the probe is compiled before the settings exist, and
     * reads them as on until then, which is what the application shows.
     */
    private boolean setting(String getter) {
      try {
        return (Boolean)
            context
                .displaySettings()
                .getClass()
                .getMethod(getter)
                .invoke(context.displaySettings());
      } catch (NoSuchMethodException e) {
        return true;
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    }

    // -------------------------------------------------------------------------------------------
    // Reading
    // -------------------------------------------------------------------------------------------

    private Node menuParent() {
      return context.guiGraph().getMissionPanelNode();
    }

    private Button titleOf(String text) {
      return InterfaceProbeApp.all(menuParent(), Button.class).stream()
          .filter(button -> text.equals(button.getText()))
          .filter(button -> button.getLocalTranslation().z == UiLayers.MENU_TITLE)
          .findFirst()
          .orElseThrow();
    }

    private boolean isMenuOpen() {
      return menuParent().getChildren().stream()
          .anyMatch(child -> child.getLocalTranslation().z == UiLayers.MENU_DROPDOWN);
    }

    private Spatial menuNode() {
      return InterfaceProbeApp.childAt(menuParent(), UiLayers.MENU_DROPDOWN);
    }

    /** The icons of the scene: a container with a name and a dot, which listens to the mouse. */
    private List<Spatial> icons() {
      return InterfaceProbeApp.all(context.guiGraph().getPlanetBillboardsNode(), Spatial.class)
          .stream()
          .filter(spatial -> spatial.getControl(MouseEventControl.class) != null)
          .filter(spatial -> spatial.getCullHint() != CullHint.Always)
          .filter(Script::isOnScreen)
          .toList();
    }

    private Spatial iconNamed(String name) {
      return icons().stream().filter(icon -> name.equals(textOf(icon))).findFirst().orElse(null);
    }

    /** The name an icon shows: the text of its first label, empty when it shows none. */
    private static String textOf(Spatial icon) {
      if (icon == null) {
        return "";
      }
      return InterfaceProbeApp.all(icon, Label.class).stream()
          .map(Label::getText)
          .filter(text -> !text.isEmpty())
          .findFirst()
          .orElse("");
    }

    private String namesDrawn() {
      return String.valueOf(icons().stream().filter(icon -> !textOf(icon).isEmpty()).count());
    }

    private static boolean isOnScreen(Spatial icon) {
      Vector3f at = icon.getWorldTranslation();
      return at.x > 0 && at.x < WIDTH && at.y > 0 && at.y < HEIGHT;
    }

    /** The centre of an icon's dot, where the point is drawn. */
    private static Vector3f dotOf(Spatial icon) {
      return InterfaceProbeApp.all(icon, Geometry.class).stream()
          .filter(part -> InterfaceProbeApp.textureOf(part).contains("white-dot"))
          .findFirst()
          .map(dot -> dot.getWorldBound().getCenter().clone())
          .orElse(null);
    }

    /** Where an icon's name is drawn, while it is drawn. */
    private static Rect nameArea(Spatial icon) {
      for (Label label : InterfaceProbeApp.all(icon, Label.class)) {
        if (!label.getText().isEmpty()) {
          Vector3f top = label.getWorldTranslation();
          Vector3f size = label.getSize();
          return new Rect(top.x, top.y - size.y, top.x + size.x, top.y);
        }
      }
      return null;
    }

    /** How many points of an area a ray from the screen meets the icon at, as the mouse would. */
    private static int pointsAnswering(Spatial icon, Rect area) {
      if (icon == null || area == null) {
        return -1;
      }
      int answering = 0;
      int columns = (int) ((area.right() - area.left()) / PICK_STEP);
      int rows = (int) ((area.top() - area.bottom()) / PICK_STEP);
      for (int i = 0; i <= columns; i++) {
        for (int j = 0; j <= rows; j++) {
          float x = area.left() + i * PICK_STEP;
          float y = area.bottom() + j * PICK_STEP;
          CollisionResults results = new CollisionResults();
          icon.collideWith(new Ray(new Vector3f(x, y, 1000f), new Vector3f(0f, 0f, -1f)), results);
          if (results.size() > 0) {
            answering++;
          }
        }
      }
      return answering;
    }

    private boolean orbitDrawn(SolarSystemBody body) {
      Node node = context.sceneGraph().orbits().orbitNode(body);
      return node.getCullHint() != CullHint.Always;
    }

    private static float distance(Vector3f one, Vector3f other) {
      return one == null || other == null ? Float.NaN : one.distance(other);
    }

    private static String px(float value) {
      return Float.isNaN(value) ? "unknown" : String.format(Locale.ROOT, "%.1f px", value);
    }

    private static String at(Vector3f point) {
      return point == null
          ? "nowhere"
          : String.format(Locale.ROOT, "(%.1f, %.1f)", point.x, point.y);
    }

    private static int differingPixels(BufferedImage one, BufferedImage other) {
      if (one == null || other == null) {
        return -1;
      }
      int pixels = 0;
      for (int y = 0; y < one.getHeight(); y++) {
        for (int x = 0; x < one.getWidth(); x++) {
          if (one.getRGB(x, y) != other.getRGB(x, y)) {
            pixels++;
          }
        }
      }
      return pixels;
    }

    /** Writes the frame just rendered, which the window would have shown as it is. */
    private BufferedImage capture(String name) {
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
      return image;
    }

    // -------------------------------------------------------------------------------------------
    // Playing
    // -------------------------------------------------------------------------------------------

    private void then(Runnable action, BooleanSupplier until, float settle, Runnable reading) {
      steps.add(new Step(action, until, settle, reading));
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
