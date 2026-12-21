package com.smousseur.orbitlab.measure;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.VertexBuffer;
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
import com.smousseur.orbitlab.app.view.AxisConvention;
import com.smousseur.orbitlab.app.view.ViewMode;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.scene.graph.SceneGraph;
import com.smousseur.orbitlab.engine.scene.planet.GroundCorrection;
import com.smousseur.orbitlab.engine.view.JmeVectorAdapter;
import com.smousseur.orbitlab.measure.InterfaceProbeApp.Rect;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import com.smousseur.orbitlab.states.camera.CameraOrientation;
import com.smousseur.orbitlab.states.mission.MissionOrchestratorAppState;
import com.smousseur.orbitlab.states.mission.NoticeAppState;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.NoticeCard;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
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
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.orekit.time.AbsoluteDate;

/**
 * Starts the whole application off-screen, computes four missions and watches three from the footer
 * of the mission management window and the last from the card that says it is ready, and reads what
 * is drawn of them: once watched, around the launch, how many clicks it takes to reach the rocket,
 * and what the camera then does beside it.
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
    private static final String FROM_THE_CARD = "From the card";

    private static final String FIRST_LAUNCH = "2026-12-20 10:00:00";
    private static final String SECOND_LAUNCH = "2026-12-20 10:15:00";
    private static final String TOMORROW_LAUNCH = "2026-12-21 10:00:00";

    /** For the planets, their orbits and their textures to be there, in seconds. */
    private static final float LOADING = 12f;

    /** For a window to be laid out, or an icon to be put in its place. */
    private static final float SETTLED = 1f;

    /** For a mesh to be loaded and a hover to have faded as well. */
    private static final float DRAWN = 4f;

    /** How long "Watch" is given to bring the camera beside the rocket, in seconds. */
    private static final double WATCHED = 30;

    private static final double DAY = 86_400;

    private static final Rect SCREEN = new Rect(0, 0, WIDTH, HEIGHT);

    /** The moves of the mouse as the camera names them. */
    private static final String MOUSE_RIGHT = "orbitcam.mouseX+";

    private static final String MOUSE_DOWN = "orbitcam.mouseY+";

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

    /**
     * How low the camera has been over the ground since this was last reset, in metres. The ground
     * is not known on the few frames that follow a jump of the clock.
     */
    private double lowestCamera;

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
      scriptPad();
      scriptFlight();
      scriptComputeAgain();
      scriptFromTheCard();
    }

    /** From the whole solar system, where the application starts, with the clock in its flight. */
    private void scriptFirst() {
      scriptComputation(FIRST, FIRST_LAUNCH, () -> clockAt(FIRST_LAUNCH, 120));
      then(
          () -> {},
          () -> true,
          0f,
          () ->
              verdicts.ask(
                  "01-first-computed",
                  "does a card announce the mission ready, with \"Watch\"?",
                  card(FIRST + " is ready").flatMap(Script::watchOn).isPresent(),
                  true,
                  "L5"));
      scriptWatch(FIRST, "01-first-computed", () -> true, () -> {});
    }

    /** From the Earth, while the first one is followed. */
    private void scriptSecond() {
      then(this::backToTheEarth, this::cameraIsStill, SETTLED, () -> {});
      scriptComputation(SECOND, SECOND_LAUNCH, () -> clockAt(SECOND_LAUNCH, 300));
      scriptWatch(SECOND, "02-second-computed", () -> true, () -> {});
    }

    /**
     * From the Earth, with a launch that is still to come: "Watch" plays it from just before. The
     * clock is stopped once the rocket has left, at the date the previous lot's image was taken.
     */
    private void scriptTomorrow() {
      then(this::backToTheEarth, this::cameraIsStill, SETTLED, () -> {});
      scriptComputation(TOMORROW, TOMORROW_LAUNCH, () -> clockAt(SECOND_LAUNCH, 300));
      scriptWatch(
          TOMORROW,
          "03-tomorrow-computed",
          () -> context.clock().now().durationFrom(date(TOMORROW_LAUNCH)) > 1,
          () -> clockAt(TOMORROW_LAUNCH, 1));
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

    /** The launch itself, then what the camera does around a rocket on its pad. */
    private void scriptPad() {
      then(
          () -> clockAt(TOMORROW_LAUNCH, -DAY),
          () -> true,
          DRAWN,
          () -> {
            String name = "07-one-day-before";
            capture(name);
            verdicts.ask(name, "is it there a day before already?", isDrawn(TOMORROW), true, "L3");
            Rect rocket = rocketOnScreen(TOMORROW);
            verdicts.ask(
                name,
                "does it stand upright, whole on the screen?",
                isDrawn(TOMORROW)
                    && SCREEN.intersection(rocket).equals(rocket)
                    && rocket.top() - rocket.bottom() > 3 * (rocket.right() - rocket.left()),
                true,
                "L3");
            verdicts.note(name, "the rocket covers " + rocket);
          });
      Rect[] before = new Rect[1];
      then(
          () -> clockAt(TOMORROW_LAUNCH, -0.02),
          () -> true,
          SETTLED,
          () -> before[0] = isDrawn(TOMORROW) ? rocketOnScreen(TOMORROW) : null);
      then(
          () -> clockAt(TOMORROW_LAUNCH, 0.02),
          () -> true,
          SETTLED,
          () -> {
            String name = "05-one-second-after";
            Rect after = rocketOnScreen(TOMORROW);
            verdicts.ask(
                name,
                "does it go through its launch without a jump?",
                before[0] != null && farthestSide(before[0], after) < 3f,
                true,
                "L3");
            verdicts.note(name, "from " + before[0] + " to " + after);
          });
      then(
          () -> {
            clockAt(TOMORROW_LAUNCH, -6);
            backToTheEarth();
          },
          this::cameraIsStill,
          SETTLED,
          this::goRoundTheEarth);
      then(
          () -> {
            lowestCamera = Double.POSITIVE_INFINITY;
            follow(TOMORROW);
          },
          this::cameraIsStill,
          DRAWN,
          () -> {
            String name = "08-from-the-far-side";
            capture(name);
            verdicts.ask(
                name, "does the camera fly there over the ground?", lowestCamera > 0, true, "L3");
            verdicts.note(
                name, String.format(Locale.ROOT, "lowest: %.0f m over the ground", lowestCamera));
          });
      then(
          () -> {
            lowestCamera = Double.POSITIVE_INFINITY;
            for (int i = 0; i < 20; i++) {
              drag(MOUSE_DOWN, 0.02f);
            }
          },
          () -> true,
          SETTLED,
          () -> {
            String name = "09-pushed-to-the-ground";
            capture(name);
            verdicts.ask(name, "does the ground stop the mouse?", lowestCamera > 0, true, "L3");
            verdicts.note(name, placeOfTheCamera());
          });
    }

    /** The same camera, left alone beside the rocket that climbs, then around the satellite. */
    private void scriptFlight() {
      Vector3D[] put = new Vector3D[1];
      then(
          () -> {
            clockAt(TOMORROW_LAUNCH, 20);
            drag(MOUSE_RIGHT, 0.08f);
            drag(MOUSE_DOWN, -0.03f);
          },
          () -> true,
          SETTLED,
          () -> {
            capture("10-put-aside");
            put[0] = cameraAroundTheRocket(TOMORROW);
          });
      then(
          () -> clockAt(TOMORROW_LAUNCH, 110),
          () -> true,
          DRAWN,
          () -> {
            String name = "11-ninety-seconds-later";
            capture(name);
            Vector3D now = cameraAroundTheRocket(TOMORROW);
            verdicts.ask(
                name,
                "is the camera still where it was put beside it?",
                now.distance(put[0]) < 5,
                true,
                "L3");
            verdicts.note(name, "ahead, up, right, in metres: " + put[0] + " then " + now);
          });
      then(
          () -> {
            AbsoluteDate end = entry(TOMORROW).getEphemeris().orElseThrow().endDate();
            context.clock().seek(end.shiftedBy(-60));
            backToTheEarth();
          },
          this::cameraIsStill,
          SETTLED,
          () -> follow(TOMORROW));
      then(
          () -> {},
          this::cameraIsStill,
          DRAWN,
          () -> {
            String name = "12-in-orbit";
            capture(name);
            Rect satellite = rocketOnScreen(TOMORROW);
            float size =
                Math.max(
                    satellite.right() - satellite.left(), satellite.top() - satellite.bottom());
            float horizon = heightOfTheHorizonOnScreen();
            verdicts.ask(
                name,
                "do both the satellite and the Earth show?",
                size > 60 && horizon > 0 && horizon < HEIGHT,
                true,
                "L3");
            verdicts.note(
                name,
                String.format(
                    Locale.ROOT,
                    "the satellite covers %.0f px, the horizon is at %.0f px of %d; %s",
                    size,
                    horizon,
                    HEIGHT,
                    placeOfTheCamera()));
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

    /** From the Earth, with "Watch" clicked on the card that says the mission is ready. */
    private void scriptFromTheCard() {
      String name = "13-watched-from-the-card";
      then(this::backToTheEarth, this::cameraIsStill, SETTLED, () -> {});
      scriptComputation(FROM_THE_CARD, SECOND_LAUNCH, () -> clockAt(SECOND_LAUNCH, 300));
      then(
          () -> {
            Optional<Button> watch = card(FROM_THE_CARD + " is ready").flatMap(Script::watchOn);
            clicks.add(watch.isPresent() ? "\"Watch\" on the card" : "no card to click");
            watch.ifPresent(Button::click);
          },
          atMost(WATCHED, () -> isFollowed(FROM_THE_CARD) && cameraIsStill()),
          0f,
          () -> {});
      then(
          () -> {},
          this::cameraIsStill,
          DRAWN,
          () -> {
            capture(name);
            verdicts.ask(
                name,
                "does \"Watch\" on the card bring the camera to the rocket?",
                isFollowed(FROM_THE_CARD) && isDrawn(FROM_THE_CARD),
                true,
                "L5");
            verdicts.note(
                name,
                "clicks: "
                    + String.join(", ", clicks)
                    + "; cards left: "
                    + card(FROM_THE_CARD + " is ready").isPresent());
          });
    }

    /**
     * Creates a mission and computes it from the footer, then puts the clock where the user is
     * supposed to have left it meanwhile.
     */
    private void scriptComputation(String mission, String launch, Runnable clock) {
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
          () -> clickFooter("Compute"),
          () -> has(entry(mission), MissionStatus.READY) && isComputed(mission),
          SETTLED,
          clock);
    }

    /**
     * Watches a computed mission from the footer, waits for the camera to be beside it and the
     * clock to have got where it is wanted, then reads what is drawn and how many clicks it took.
     */
    private void scriptWatch(
        String mission, String name, BooleanSupplier clockThere, Runnable clock) {
      String[] clockOnArrival = new String[1];
      then(
          () -> clickFooter("Watch"),
          atMost(
              WATCHED, () -> isFollowed(mission) && cameraIsStill() && clockThere.getAsBoolean()),
          0f,
          () -> {
            clockOnArrival[0] = clockAgainst(mission);
            clock.run();
          });
      then(
          () -> {},
          this::cameraIsStill,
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
                    + entry(mission).isVisible()
                    + "; clock on arrival: "
                    + clockOnArrival[0]);
            boolean there = isFollowed(mission) && isDrawn(mission);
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
      publish(new EventBus.UiNavigationEvent.CreateMission(MissionType.LEO, values));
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

    /** Puts the camera at the antipodes: the Earth then stands between it and the rocket. */
    private void goRoundTheEarth() {
      CameraOrientation here = context.orbitCamera().orientation();
      context
          .orbitCamera()
          .setOrientation(new CameraOrientation(here.yawRad() + (float) Math.PI, -here.pitchRad()));
    }

    /** What a click on a rocket does, from where its icon cannot be seen. */
    private void follow(String mission) {
      context.focusController().select(new FollowedObject.Primary(entry(mission).id()));
    }

    /** Moves the camera as the mouse does with its right button held. */
    private void drag(String direction, float amount) {
      context.orbitCamera().onAction("orbitcam.mmb", true, 0f);
      context.orbitCamera().onAnalog(direction, amount, 0f);
    }

    private void clickLightning(String mission) {
      press(
          "the lightning",
          inRow(window(HudWindow.MISSION_MANAGEMENT), mission, "icon-action-compute-white"));
    }

    /** The main button of the footer of the mission management window. */
    private void clickFooter(String step) {
      press(
          '"' + step + '"',
          button(window(HudWindow.MISSION_MANAGEMENT), button -> step.equals(button.getText())));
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

    /** Whether the camera follows the rocket of a mission. */
    private boolean isFollowed(String mission) {
      return context.focusView().getMode() == ViewMode.SPACECRAFT
          && entry(mission).id().equals(context.focusView().getFocusedMission());
    }

    /** Whether the clock plays, and where it stands against the mission's departure. */
    private String clockAgainst(String mission) {
      AbsoluteDate departure = entry(mission).getEphemeris().orElseThrow().startDate();
      return String.format(
          Locale.ROOT,
          "%s at departure %+.1f s",
          context.clock().isPlaying() ? "playing" : "stopped",
          context.clock().now().durationFrom(departure));
    }

    /** A wait that gives up after so many seconds, so that what never comes is reported. */
    private static BooleanSupplier atMost(double seconds, BooleanSupplier condition) {
      long[] since = new long[1];
      return () -> {
        if (since[0] == 0) {
          since[0] = System.nanoTime();
        }
        return condition.getAsBoolean() || System.nanoTime() - since[0] > seconds * 1e9;
      };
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

    /** Where the camera is from the centre of the Earth, in metres, while it is around it. */
    private Vector3D cameraFromTheEarth() {
      Vector3f camera =
          context
              .nearCamera()
              .getLocation()
              .subtract(context.sceneGraph().nearFrame().getLocalTranslation());
      return AxisConvention.ICRF_TO_JME_Y_UP
          .jmeToIcrf(JmeVectorAdapter.toVector3D(camera))
          .scalarMultiply(1_000);
    }

    /** Where the camera is from what it turns about: ahead of the rocket, up, and on its right. */
    private Vector3D cameraAroundTheRocket(String mission) {
      MissionEphemerisPoint flown =
          entry(mission).getEphemeris().orElseThrow().displayPointAt(context.clock().now());
      Vector3D up = flown.position().normalize();
      Vector3D right = Vector3D.crossProduct(flown.velocity(), up).normalize();
      Vector3f offset =
          getApplication()
              .getCamera()
              .getLocation()
              .subtract(context.orbitCamera().pivotWorldPosition());
      Vector3D icrf =
          AxisConvention.ICRF_TO_JME_Y_UP
              .jmeToIcrf(JmeVectorAdapter.toVector3D(offset))
              .scalarMultiply(1e9);
      return new Vector3D(
          icrf.dotProduct(Vector3D.crossProduct(up, right)),
          icrf.dotProduct(up),
          icrf.dotProduct(right));
    }

    /** How high on the screen the horizon is, straight ahead of the camera, in pixels. */
    private float heightOfTheHorizonOnScreen() {
      Vector3D place = cameraFromTheEarth();
      Vector3D up = AxisConvention.ICRF_TO_JME_Y_UP.icrfToJme(place).normalize();
      Vector3D sight = JmeVectorAdapter.toVector3D(context.nearCamera().getDirection());
      Vector3D level = sight.subtract(up.scalarMultiply(sight.dotProduct(up))).normalize();
      double dip = Math.acos(Math.min(1, 6_378_137.0 / place.getNorm()));
      Vector3D horizon = new Vector3D(Math.cos(dip), level, -Math.sin(dip), up);
      return context
          .nearCamera()
          .getScreenCoordinates(
              context
                  .nearCamera()
                  .getLocation()
                  .add(JmeVectorAdapter.toVector3f(horizon.scalarMultiply(100))))
          .y;
    }

    /** What the mesh of a rocket, or what is left of it, covers on the screen. */
    private Rect rocketOnScreen(String mission) {
      String anchor = SceneGraph.NEAR_PLANET_ANCHOR_PREFIX + "mission-" + entry(mission).id();
      Spatial rocket = context.sceneGraph().getNearRoot().getChild(anchor);
      float left = Float.POSITIVE_INFINITY;
      float bottom = Float.POSITIVE_INFINITY;
      float right = Float.NEGATIVE_INFINITY;
      float top = Float.NEGATIVE_INFINITY;
      for (Geometry part : InterfaceProbeApp.all(rocket, Geometry.class)) {
        if (!isOfTheMeshOf(part, rocket)) {
          continue;
        }
        FloatBuffer places = part.getMesh().getFloatBuffer(VertexBuffer.Type.Position);
        for (int i = 0; i < part.getVertexCount(); i++) {
          Vector3f place =
              new Vector3f(places.get(3 * i), places.get(3 * i + 1), places.get(3 * i + 2));
          Vector3f onScreen =
              context.nearCamera().getScreenCoordinates(part.localToWorld(place, place));
          left = Math.min(left, onScreen.x);
          bottom = Math.min(bottom, onScreen.y);
          right = Math.max(right, onScreen.x);
          top = Math.max(top, onScreen.y);
        }
      }
      return new Rect(left, bottom, right, top);
    }

    /** Its flames, its plasma and the pieces it has released hang from it too. */
    private static boolean isOfTheMeshOf(Geometry part, Spatial rocket) {
      boolean ofAMesh = false;
      for (Spatial node = part; node != rocket && node != null; node = node.getParent()) {
        String name = String.valueOf(node.getName());
        if (name.startsWith(SceneGraph.NEAR_PLANET_ANCHOR_PREFIX)
            || name.toLowerCase(Locale.ROOT).contains("plume")
            || name.toLowerCase(Locale.ROOT).contains("reentry")) {
          return false;
        }
        ofAMesh = ofAMesh || name.startsWith("ModelBucket-");
      }
      return ofAMesh;
    }

    private static float farthestSide(Rect one, Rect other) {
      return Math.max(
          Math.max(Math.abs(one.left() - other.left()), Math.abs(one.right() - other.right())),
          Math.max(Math.abs(one.bottom() - other.bottom()), Math.abs(one.top() - other.top())));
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

    /** The card whose title reads this, among those of the bottom right corner. */
    private Optional<NoticeCard> card(String title) {
      Spatial layer = context.guiGraph().getModalNode().getChild(NoticeAppState.NODE_NAME);
      if (layer == null) {
        return Optional.empty();
      }
      return InterfaceProbeApp.all(layer, NoticeCard.class).stream()
          .filter(
              card ->
                  InterfaceProbeApp.all(card, Label.class).stream()
                      .anyMatch(label -> title.equals(label.getText())))
          .findFirst();
    }

    private static Optional<Button> watchOn(NoticeCard card) {
      return InterfaceProbeApp.all(card, Button.class).stream()
          .filter(button -> "Watch".equals(button.getText()))
          .findFirst();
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
      if (context.focusView().renderCentreBody() == SolarSystemBody.EARTH) {
        GroundCorrection.at(context.clock().now())
            .map(ground -> ground.heightAbove(cameraFromTheEarth()))
            .ifPresent(height -> lowestCamera = Math.min(lowestCamera, height));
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
