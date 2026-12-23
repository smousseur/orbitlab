package com.smousseur.orbitlab.measure;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.InputManager;
import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.VertexBuffer;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.component.IconComponent;
import com.smousseur.orbitlab.OrbitLabApplication;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.app.dataset.DatasetChecker;
import com.smousseur.orbitlab.app.view.ViewMode;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.scene.RibbonMeshBuilder;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.DebrisTrack;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.states.mission.MissionOrchestratorAppState;
import com.smousseur.orbitlab.states.scene.HoverAppState;
import java.lang.reflect.Field;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.RotationConvention;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.orekit.time.AbsoluteDate;

/**
 * Starts the whole application off-screen with three missions in flight, moves the cursor over the
 * planets, their orbits and the mission icons, and reads what lights up, what dims, what a click
 * does, and what the hover costs a frame.
 *
 * <p>A probe, not a test: run alone, with {@code -Dorbitlab.probe=true --tests '*Sel2HoverProbe*'},
 * since the application refuses to start twice in one JVM. It needs the dataset. The report goes to
 * {@code probe-images/sel2/<set>/report.txt}, the set being named by {@code -Dorbitlab.probe.set}.
 *
 * <p>The missions are synthetic, circular flights of 9 000 samples with two pieces each. The cursor
 * is moved by the events the window would send, so Lemur picks what is under it as it does in the
 * application.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Sel2HoverProbe {

  private static final int WIDTH = 1280;
  private static final int HEIGHT = 720;

  @Test
  void hover() throws Exception {
    assertTrue(DatasetChecker.forThisBuild().check().ready(), "the dataset is not installed");
    CompletableFuture<String> done = new CompletableFuture<>();
    OrbitLabApplication application = new ProbedApplication(new Script(done), done);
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
    Path out = Path.of("probe-images", "sel2", System.getProperty("orbitlab.probe.set", "current"));
    Files.createDirectories(out);
    Files.writeString(out.resolve("report.txt"), report, StandardCharsets.UTF_8);
    System.out.print(report);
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

  /** One action, what is waited for, how long the scene then settles, and what is read of it. */
  private record Step(Runnable action, BooleanSupplier until, float settle, Runnable reading) {}

  /** An icon of the scene: its container, the name over it, and its ring. */
  private record Icon(Container node, Label name, Label holder) {

    static Icon of(Container node) {
      return new Icon(node, (Label) node.getChild(0), (Label) node.getChild(1));
    }

    IconComponent ring() {
      return (IconComponent) holder.getIcon();
    }

    float size() {
      return ring().getIconSize().x;
    }

    float alpha() {
      return ring().getColor().a;
    }

    boolean isShown() {
      return node.getCullHint() != CullHint.Always;
    }

    /** Where the ring is drawn, from its quad. */
    Vector2f place() {
      Vector3f center =
          InterfaceProbeApp.all(node, Geometry.class).stream()
              .filter(part -> "white-dot".equals(InterfaceProbeApp.textureOf(part)))
              .findFirst()
              .orElseThrow()
              .getWorldBound()
              .getCenter();
      return new Vector2f(center.x, center.y);
    }

    boolean isOnScreen() {
      Vector2f at = place();
      return isShown() && at.x > 40 && at.x < WIDTH - 40 && at.y > 60 && at.y < HEIGHT - 60;
    }
  }

  private static final class Script extends BaseAppState {

    private static final String ALPHA = "Alpha";
    private static final String BRAVO = "Bravo";
    private static final String CHARLIE = "Charlie";
    private static final List<String> MISSIONS = List.of(ALPHA, BRAVO, CHARLIE);

    private static final String LAUNCH = "2026-12-20 10:00:00";
    private static final double IN_FLIGHT = 3_000;

    private static final int SAMPLES = 9_000;

    /** For the planets, their orbits and their textures to be there, in seconds. */
    private static final float LOADING = 12f;

    /** For Lemur to pick what is under the cursor and a fade to run to its end. */
    private static final float SETTLED = 1.2f;

    private static final float REST = 16f;
    private static final float LIT = 25f;

    private static final int COST_CALLS = 600;

    private final CompletableFuture<String> done;
    private final ProbeVerdicts verdicts = new ProbeVerdicts();
    private final List<Step> steps = new ArrayList<>();
    private final Map<String, Icon> icons = new LinkedHashMap<>();
    private final Map<SolarSystemBody, Material> ribbons = new LinkedHashMap<>();

    private ApplicationContext context;
    private int step;
    private boolean acted;
    private boolean reached;
    private float settled;
    private boolean toRead;

    /** What is looked at on every frame, between an action and its reading. */
    private Runnable eachFrame = () -> {};

    /** How far the ring watched has been from where it stood when the cursor came, in pixels. */
    private float farthest;

    private int framesIn;
    private int litOnFrame;

    private Vector2f cursor = new Vector2f();

    /** The mission icons usable in the Earth view: drawn, and apart from any other. */
    private String missionIcon;

    private String pieceIcon;
    private String planetIcon;

    Script(CompletableFuture<String> done) {
      this.done = done;
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    private void write() {
      then(
          () -> {
            clearTheScreen();
            context.clock().pause();
            context.clock().seek(date(LAUNCH).shiftedBy(IN_FLIGHT));
            MISSIONS.forEach(this::addMission);
          },
          () -> true,
          LOADING,
          this::findThePlanets);
      scriptSolarView();
      scriptEarthView();
      scriptFreeze();
      scriptClicks();
      scriptRemoval();
    }

    private void scriptSolarView() {
      String name = "solar-rest";
      then(
          () -> moveTo(emptyPoint()),
          () -> true,
          SETTLED,
          () -> {
            askLit(name, "none");
            verdicts.ask(
                name, "what is dimmed?", dimmedIcons() + "/" + dimmedOrbits(), "none/none", "kept");
            measureCost("solar view");
          });
      then(
          () -> moveTo(icons.get("Jupiter").place()),
          () -> true,
          SETTLED,
          () -> {
            askLit("solar-planet-icon", "Jupiter");
            askPlanetLook("solar-planet-icon", SolarSystemBody.JUPITER);
          });
      SolarSystemBody[] orbit = new SolarSystemBody[1];
      then(
          () -> {
            orbit[0] = clearestOrbit();
            verdicts.note("solar-orbit", "the orbit of " + orbit[0]);
            moveTo(pointOnTheOrbitOf(orbit[0]).orElseThrow());
          },
          () -> true,
          SETTLED,
          () -> {
            askLit("solar-orbit", orbit[0].displayName());
            askPlanetLook("solar-orbit", orbit[0]);
          });
      then(
          this::click,
          this::cameraHasArrived,
          SETTLED,
          () ->
              verdicts.ask(
                  "solar-orbit",
                  "where does a click on it fly to?",
                  String.valueOf(context.focusView().getBody()),
                  String.valueOf(orbit[0]),
                  "kept"));
    }

    private void scriptEarthView() {
      then(
          () -> {
            moveTo(new Vector2f(WIDTH / 2f, 80f));
            context.cameraTransition().requestPlanet(SolarSystemBody.EARTH);
          },
          this::cameraHasArrived,
          SETTLED,
          () -> {
            findTheMissions();
            icons.forEach(
                (key, icon) ->
                    verdicts.note(
                        "earth-icons",
                        key + (icon.isShown() ? " at " + icon.place() : " not drawn")));
            chooseTheIcons();
            verdicts.note(
                "earth-icons", "used: " + missionIcon + ", " + pieceIcon + ", " + planetIcon);
          });
      then(
          () -> moveTo(emptyPoint()),
          () -> true,
          SETTLED,
          () -> {
            askLit("earth-rest", "none");
            measureCost("Earth view, three missions");
          });
      scriptIconOfAMission("earth-mission-icon", () -> missionIcon);
      scriptIconOfAMission("earth-piece-icon", () -> pieceIcon);
      then(
          () -> enterAndWatch(icons.get(planetIcon)),
          () -> true,
          SETTLED,
          () -> {
            String name = "earth-planet-icon";
            askWhatWasWatched(name);
            askLit(name, planetIcon);
            verdicts.ask(
                name, "are the mission icons left as they are?", missionsAtFullAlpha(), true, "L2");
            verdicts.ask(
                name,
                "are the other planets dimmed by half?",
                planets().stream()
                    .filter(key -> !key.equals(planetIcon))
                    .allMatch(key -> near(icons.get(key).alpha(), 0.5f)),
                true,
                "kept");
          });
      then(
          () -> {
            context.displaySettings().setLabelsVisible(false);
            moveTo(emptyPoint());
          },
          () -> true,
          SETTLED,
          () ->
              verdicts.ask(
                  "earth-no-labels",
                  "is a name drawn at rest?",
                  !icons.get(missionIcon).name().getText().isEmpty(),
                  false,
                  "kept"));
      then(
          () -> moveTo(icons.get(missionIcon).place()),
          () -> true,
          SETTLED,
          () -> {
            verdicts.ask(
                "earth-no-labels",
                "is the name of a hovered mission drawn?",
                icons.get(missionIcon).name().getText(),
                missionIcon,
                "kept");
            context.displaySettings().setLabelsVisible(true);
          });
      then(() -> moveTo(emptyPoint()), () -> true, SETTLED, () -> askLit("earth-left", "none"));
    }

    /** The icon of an object lights up alone, its ring still, and nothing dims for it. */
    private void scriptIconOfAMission(String name, Supplier<String> key) {
      then(
          () -> enterAndWatch(icons.get(key.get())),
          () -> true,
          SETTLED,
          () -> {
            askLit(name, key.get());
            verdicts.ask(
                name,
                "what is dimmed?",
                dimmedIcons() + "/" + dimmedOrbits(),
                "none/none",
                "L2 dims the others");
            askWhatWasWatched(name);
          });
      then(() -> moveTo(emptyPoint()), () -> true, SETTLED, () -> askLit(name, "none"));
    }

    /** Puts the cursor on an icon, and follows its ring and its size on every frame from there. */
    private void enterAndWatch(Icon icon) {
      Vector2f before = icon.place();
      farthest = 0f;
      framesIn = 0;
      litOnFrame = 0;
      eachFrame =
          () -> {
            farthest = Math.max(farthest, icon.place().distance(before));
            if (!context.hoverState().isSceneUnderCursor() && litOnFrame == 0) {
              framesIn++;
              litOnFrame = icon.size() > REST ? framesIn : 0;
            }
          };
      moveTo(before);
    }

    private void askWhatWasWatched(String name) {
      eachFrame = () -> {};
      verdicts.ask(
          name, "does its ring stay in place while it grows?", farthest < 0.6f, true, "kept");
      verdicts.note(
          name,
          String.format(
              Locale.ROOT,
              "ring moved by %.2f px at most, lit on frame %d after the cursor entered",
              farthest,
              litOnFrame));
    }

    /** What sweeps under the cursor while the camera turns neither lights nor goes out. */
    private void scriptFreeze() {
      scriptFreezeOn("frozen-mission", () -> missionIcon);
      scriptFreezeOn("frozen-planet", () -> planetIcon);
    }

    private void scriptFreezeOn(String name, Supplier<String> key) {
      then(() -> moveTo(emptyPoint()));
      then(
          () -> {
            button(MouseInput.BUTTON_RIGHT, true);
          },
          () -> context.orbitCamera().isRotating(),
          0.1f,
          () -> {});
      then(
          () -> moveTo(icons.get(key.get()).place()),
          () -> true,
          SETTLED,
          () -> {
            verdicts.ask(
                name, "is the camera turning?", context.orbitCamera().isRotating(), true, "-");
            askLit(name + "-entered", "none");
          });
      then(
          () -> button(MouseInput.BUTTON_RIGHT, false),
          () -> true,
          SETTLED,
          () -> askLit(name + "-released", key.get()));
      then(() -> button(MouseInput.BUTTON_RIGHT, true));
      then(
          () -> moveTo(emptyPoint()), () -> true, SETTLED, () -> askLit(name + "-left", key.get()));
      then(
          () -> button(MouseInput.BUTTON_RIGHT, false),
          () -> true,
          SETTLED,
          () -> askLit(name + "-left-released", "none"));
    }

    private void scriptClicks() {
      scriptClickOn("click-piece", () -> pieceIcon);
      then(this::backToTheEarth, this::cameraHasArrived, SETTLED, () -> {});
      scriptClickOn("click-mission", () -> missionIcon);
      then(this::backToTheEarth, this::cameraHasArrived, SETTLED, () -> {});
      then(() -> moveTo(icons.get(planetIcon).place()));
      then(
          this::click,
          this::cameraHasArrived,
          SETTLED,
          () ->
              verdicts.ask(
                  "click-planet",
                  "where does a click on its icon fly to?",
                  context.focusView().getBody().displayName(),
                  planetIcon,
                  "kept"));
      then(this::backToTheEarth, this::cameraHasArrived, SETTLED, () -> {});
    }

    private void scriptClickOn(String name, Supplier<String> key) {
      then(() -> moveTo(icons.get(key.get()).place()));
      float[] during = new float[] {Float.POSITIVE_INFINITY};
      then(
          () -> {
            Icon icon = icons.get(key.get());
            eachFrame =
                () -> {
                  if (context.cameraTransition().isActive() && icon.isShown()) {
                    during[0] = Math.min(during[0], icon.size());
                  }
                };
            click();
          },
          this::cameraHasArrived,
          SETTLED,
          () -> {
            eachFrame = () -> {};
            verdicts.ask(name, "what does the camera follow?", followed(), key.get(), "kept");
            verdicts.ask(
                name,
                "does the icon stay lit during the flight?",
                near(during[0], LIT),
                true,
                "kept");
            verdicts.note(name, "smallest size while flying: " + during[0]);
          });
    }

    /**
     * A mission that goes away under the cursor leaves nothing of itself lit or designated, and the
     * hover goes on. An orbit may well pass where its icon was, and light up in its turn.
     */
    private void scriptRemoval() {
      then(
          () -> {
            chooseTheIcons();
            MissionEntry entry = entry(missionIcon);
            moveTo(icons.get(missionIcon).place());
            eachFrame =
                () -> {
                  if (near(icons.get(missionIcon).size(), LIT) && entry.isVisible()) {
                    entry.setVisible(false);
                  }
                };
          },
          () -> !entry(missionIcon).isVisible(),
          SETTLED,
          () -> {
            eachFrame = () -> {};
            verdicts.ask(
                "hidden-mission",
                "is its icon gone?",
                !icons.get(missionIcon).isShown(),
                true,
                "kept");
            verdicts.ask("hidden-mission", "is a mission designated?", aMission(), false, "kept");
            entry(missionIcon).setVisible(true);
          });
      then(() -> moveTo(emptyPoint()), () -> true, SETTLED, () -> askLit("shown-again", "none"));
      then(
          () -> moveTo(icons.get(missionIcon).place()),
          () -> true,
          SETTLED,
          () -> askLit("shown-again", missionIcon));
      then(
          () -> {
            context
                .eventBus()
                .publishMissionAction(entry(missionIcon).id(), EventBus.MissionAction.DELETE);
            icons.keySet().removeIf(key -> key.startsWith(missionIcon));
          },
          () -> context.missionRenderers().size() == MISSIONS.size() - 1,
          SETTLED,
          () ->
              verdicts.ask(
                  "deleted-mission", "is a mission designated?", aMission(), false, "kept"));
      then(
          () -> moveTo(emptyPoint()), () -> true, SETTLED, () -> askLit("deleted-mission", "none"));
      then(
          () -> {
            chooseTheIcons();
            moveTo(icons.get(missionIcon).place());
          },
          () -> true,
          SETTLED,
          () -> askLit("deleted-mission", missionIcon));
    }

    /** Whether the hover designates an object of a mission, whatever it calls it. */
    private boolean aMission() {
      String target = context.hoverState().target().map(String::valueOf).orElse("");
      return target.contains("mission");
    }

    // -------------------------------------------------------------------------------------------
    // Missions
    // -------------------------------------------------------------------------------------------

    /** Three flights apart from each other, two pieces trailing each at its own distance. */
    private void addMission(String name) {
      int index = MISSIONS.indexOf(name);
      AbsoluteDate launch = date(LAUNCH);
      MissionEntry entry = SyntheticMissions.mission(name, MissionType.LEO, launch);
      double radius = 9.0e6 + index * 3.0e6;
      double phase = Math.toRadians(20 + 120 * index);
      double tilt = Math.toRadians(25 * (index + 1));
      entry.mission().setStatus(MissionStatus.READY);
      List<String> stages =
          entry.mission().getStages().stream().map(stage -> stage.getName()).toList();
      entry.setEphemeris(flight(launch, radius, phase, tilt, stages));
      entry.setDebris(
          List.of(
              new DebrisTrack(
                  flight(
                      launch.shiftedBy(200),
                      radius + 1.0e6,
                      phase - Math.toRadians(25),
                      tilt,
                      List.of("Booster 1")),
                  StageRole.BOOSTER,
                  1),
              new DebrisTrack(
                  flight(
                      launch.shiftedBy(400),
                      radius + 1.6e6,
                      phase + Math.toRadians(25),
                      tilt,
                      List.of("Core")),
                  StageRole.CORE,
                  1)));
      context.missionContext().addMission(entry);
      entry.setVisible(true);
    }

    private static MissionEphemeris flight(
        AbsoluteDate start, double radius, double phase, double tilt, List<String> stages) {
      double rate = Math.sqrt(3.986004418e14 / (radius * radius * radius));
      double duration = 2 * Math.PI / rate;
      Rotation plane = new Rotation(Vector3D.PLUS_I, tilt, RotationConvention.VECTOR_OPERATOR);
      List<MissionEphemerisPoint> points = new ArrayList<>(SAMPLES);
      for (int i = 0; i < SAMPLES; i++) {
        double t = duration * i / SAMPLES;
        double angle = phase + rate * t;
        points.add(
            new MissionEphemerisPoint(
                start.shiftedBy(t),
                plane.applyTo(
                    new Vector3D(radius * Math.cos(angle), radius * Math.sin(angle), 0.0)),
                plane.applyTo(
                    new Vector3D(
                        -radius * rate * Math.sin(angle), radius * rate * Math.cos(angle), 0.0)),
                stages.get(Math.min(stages.size() - 1, i * stages.size() / SAMPLES)),
                false,
                20_000.0,
                radius - 6_378_137.0,
                TrajectoryArc.earth()));
      }
      return new MissionEphemeris(points);
    }

    private MissionEntry entry(String mission) {
      return context.missionContext().getMissions().stream()
          .filter(entry -> mission.equals(entry.mission().getName()))
          .findFirst()
          .orElseThrow();
    }

    // -------------------------------------------------------------------------------------------
    // Finding
    // -------------------------------------------------------------------------------------------

    private void findThePlanets() {
      for (Container node : iconNodes()) {
        Icon icon = Icon.of(node);
        icons.putIfAbsent(icon.name().getText(), icon);
      }
      for (SolarSystemBody body : context.config().orbitBodies()) {
        if (context.sceneGraph().orbits().orbitNode(body).getChild("OrbitLine-" + body.name())
            instanceof Geometry ribbon) {
          ribbons.put(body, ribbon.getMaterial());
        }
      }
      verdicts.note("setup", icons.size() + " icons, " + ribbons.size() + " orbits");
      icons.forEach(
          (key, icon) ->
              verdicts.note(
                  "solar-icons", key + (icon.isShown() ? " at " + icon.place() : " not drawn")));
    }

    /** The icons of a mission follow each other: its rocket's, then those of its pieces. */
    private void findTheMissions() {
      icons.keySet().removeIf(key -> !isPlanet(key));
      String mission = null;
      for (Container node : iconNodes()) {
        Icon icon = Icon.of(node);
        String name = icon.name().getText();
        if (MISSIONS.contains(name)) {
          mission = name;
          icons.put(name, icon);
        } else if (!isPlanet(name)) {
          icons.put(mission + "/" + name, icon);
        }
      }
    }

    private List<Container> iconNodes() {
      List<Container> nodes = new ArrayList<>();
      for (Spatial child : context.guiGraph().getPlanetBillboardsNode().getChildren()) {
        if (child instanceof Container node
            && node.getQuantity() >= 2
            && node.getChild(1) instanceof Label holder
            && holder.getIcon() instanceof IconComponent) {
          nodes.add(node);
        }
      }
      return nodes;
    }

    private static boolean isPlanet(String name) {
      return Arrays.stream(SolarSystemBody.values())
          .anyMatch(body -> body.displayName().equals(name));
    }

    private List<String> planets() {
      return icons.keySet().stream().filter(Script::isPlanet).toList();
    }

    private void chooseTheIcons() {
      List<String> usable = apart();
      missionIcon = usable.stream().filter(MISSIONS::contains).findFirst().orElseThrow();
      pieceIcon = usable.stream().filter(key -> key.contains("/")).findFirst().orElseThrow();
      planetIcon = usable.stream().filter(Script::isPlanet).findFirst().orElse(planetIcon);
    }

    /** The icons on screen that no other one comes near, whose hover is theirs alone. */
    private List<String> apart() {
      return icons.keySet().stream()
          .filter(key -> icons.get(key).isOnScreen())
          .filter(
              key ->
                  icons.keySet().stream()
                      .filter(other -> !other.equals(key) && icons.get(other).isShown())
                      .allMatch(
                          other -> icons.get(other).place().distance(icons.get(key).place()) > 60f))
          .toList();
    }

    /** A place of the scene with no icon and no orbit near it. */
    private Vector2f emptyPoint() {
      List<Vector2f> drawn = new ArrayList<>();
      ribbons.keySet().forEach(body -> drawn.addAll(onScreen(body)));
      return grid()
          .filter(point -> distanceToAnIcon(point) > 90f)
          .max(Comparator.comparingDouble(point -> nearest(point, drawn)))
          .orElseThrow();
    }

    private static Stream<Vector2f> grid() {
      List<Vector2f> points = new ArrayList<>();
      for (int x = 160; x <= WIDTH - 160; x += 40) {
        for (int y = 120; y <= HEIGHT - 120; y += 40) {
          points.add(new Vector2f(x, y));
        }
      }
      return points.stream();
    }

    /** The point of an orbit the farthest from the other ones, away from the icons. */
    private Optional<Vector2f> pointOnTheOrbitOf(SolarSystemBody wanted) {
      List<Vector2f> others = othersThan(wanted);
      return onScreen(wanted).stream()
          .filter(point -> point.x > 120 && point.x < WIDTH - 120)
          .filter(point -> point.y > 100 && point.y < HEIGHT - 100)
          .filter(point -> distanceToAnIcon(point) > 60f)
          .max(Comparator.comparingDouble(point -> nearest(point, others)));
    }

    /** The orbit that has the point the farthest from the other ones. */
    private SolarSystemBody clearestOrbit() {
      return ribbons.keySet().stream()
          .filter(body -> pointOnTheOrbitOf(body).isPresent())
          .max(
              Comparator.comparingDouble(
                  body -> nearest(pointOnTheOrbitOf(body).orElseThrow(), othersThan(body))))
          .orElseThrow();
    }

    private List<Vector2f> othersThan(SolarSystemBody wanted) {
      List<Vector2f> others = new ArrayList<>();
      ribbons.keySet().stream()
          .filter(body -> body != wanted)
          .forEach(body -> others.addAll(onScreen(body)));
      return others;
    }

    private double distanceToAnIcon(Vector2f point) {
      return icons.values().stream()
          .filter(Icon::isShown)
          .mapToDouble(icon -> icon.place().distance(point))
          .min()
          .orElse(Double.POSITIVE_INFINITY);
    }

    private static double nearest(Vector2f point, List<Vector2f> others) {
      return others.stream()
          .mapToDouble(other -> other.distance(point))
          .min()
          .orElse(Double.POSITIVE_INFINITY);
    }

    /** The points of an orbit that land on the screen, from its ribbon's own vertices. */
    private List<Vector2f> onScreen(SolarSystemBody body) {
      Geometry ribbon =
          (Geometry)
              context.sceneGraph().orbits().orbitNode(body).getChild("OrbitLine-" + body.name());
      Camera camera = getApplication().getCamera();
      FloatBuffer places = ribbon.getMesh().getFloatBuffer(VertexBuffer.Type.Position);
      List<Vector2f> points = new ArrayList<>();
      int stride = RibbonMeshBuilder.VERTICES_PER_POINT;
      for (int i = 0; i < ribbon.getVertexCount(); i += 8 * stride) {
        Vector3f place =
            ribbon.localToWorld(
                new Vector3f(places.get(3 * i), places.get(3 * i + 1), places.get(3 * i + 2)),
                null);
        if (camera.getDirection().dot(place.subtract(camera.getLocation())) <= 0f) {
          continue;
        }
        Vector3f screen = camera.getScreenCoordinates(place);
        if (screen.x >= 0 && screen.x < WIDTH && screen.y >= 0 && screen.y < HEIGHT) {
          points.add(new Vector2f(screen.x, screen.y));
        }
      }
      return points;
    }

    // -------------------------------------------------------------------------------------------
    // Gestures
    // -------------------------------------------------------------------------------------------

    private void clearTheScreen() {
      context.displaySettings().setTelemetryVisible(false);
      context.displaySettings().setMissionTimelineVisible(false);
      context.displaySettings().setTimelineVisible(false);
      context.displaySettings().setDebrisVisible(true);
      for (String window : List.of(HudWindow.MISSION_PANEL, HudWindow.MISSION_MANAGEMENT)) {
        if (context.hudWindows().isOpen(window)) {
          context.hudWindows().close(window);
        }
      }
    }

    private void backToTheEarth() {
      moveTo(new Vector2f(WIDTH / 2f, 80f));
      context.cameraTransition().requestPlanet(SolarSystemBody.EARTH);
    }

    private void moveTo(Vector2f point) {
      cursor = point.clone();
      asTheWindowWould(
          input ->
              input.onMouseMotionEvent(
                  new MouseMotionEvent((int) cursor.x, (int) cursor.y, 0, 0, 0, 0)));
    }

    private void button(int button, boolean pressed) {
      asTheWindowWould(
          input ->
              input.onMouseButtonEvent(
                  new MouseButtonEvent(button, pressed, (int) cursor.x, (int) cursor.y)));
    }

    private void click() {
      button(MouseInput.BUTTON_LEFT, true);
      button(MouseInput.BUTTON_LEFT, false);
    }

    /**
     * Hands an event to the input manager as the window would. It refuses events outside the moment
     * it polls its devices, and an off-screen surface has none to poll.
     */
    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    private void asTheWindowWould(Consumer<InputManager> event) {
      InputManager input = getApplication().getInputManager();
      try {
        Field permitted = InputManager.class.getDeclaredField("eventsPermitted");
        permitted.setAccessible(true);
        permitted.setBoolean(input, true);
        event.accept(input);
        permitted.setBoolean(input, false);
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    }

    // -------------------------------------------------------------------------------------------
    // Reading
    // -------------------------------------------------------------------------------------------

    private void askLit(String name, String wanted) {
      List<String> lit =
          icons.entrySet().stream()
              .filter(entry -> entry.getValue().isShown() && entry.getValue().size() > REST)
              .map(entry -> entry.getKey() + (near(entry.getValue().size(), LIT) ? "" : " partly"))
              .toList();
      verdicts.ask(name, "which icon is lit?", orNone(lit), wanted, "kept");
    }

    private void askPlanetLook(String name, SolarSystemBody body) {
      Material ribbon = ribbons.get(body);
      verdicts.ask(
          name,
          "how does its orbit look?",
          String.format(
              Locale.ROOT,
              "halo %.2f, white %.2f, alpha %.2f",
              ribbon.<Float>getParamValue("HaloAlpha"),
              ribbon.<Float>getParamValue("CoreWhite"),
              alphaOf(ribbon)),
          "halo 0.36, white 0.35, alpha 1.00",
          "kept");
      verdicts.ask(
          name,
          "are the others dimmed, icons by half and orbits to 35 %?",
          planets().stream()
                  .filter(key -> !key.equals(body.displayName()))
                  .allMatch(key -> near(icons.get(key).alpha(), 0.5f))
              && ribbons.entrySet().stream()
                  .filter(entry -> entry.getKey() != body)
                  .allMatch(entry -> near(alphaOf(entry.getValue()), 0.35f)),
          true,
          "kept");
    }

    private String dimmedIcons() {
      return orNone(
          icons.entrySet().stream()
              .filter(entry -> entry.getValue().alpha() < 0.999f)
              .map(Map.Entry::getKey)
              .toList());
    }

    private String dimmedOrbits() {
      return orNone(
          ribbons.entrySet().stream()
              .filter(entry -> alphaOf(entry.getValue()) < 0.999f)
              .map(entry -> entry.getKey().displayName())
              .toList());
    }

    private boolean missionsAtFullAlpha() {
      return icons.keySet().stream()
          .filter(key -> !isPlanet(key))
          .allMatch(key -> near(icons.get(key).alpha(), 1f));
    }

    private static float alphaOf(Material ribbon) {
      return ribbon.<ColorRGBA>getParamValue("Color").a;
    }

    private String followed() {
      FollowedObject object = context.focusView().getFocusedObject();
      if (context.focusView().getMode() != ViewMode.SPACECRAFT || object == null) {
        return "nothing, view " + context.focusView().getMode();
      }
      String mission =
          context.missionContext().findMission(object.mission()).orElseThrow().mission().getName();
      return object instanceof FollowedObject.Debris piece
          ? mission + "/" + FollowedObject.debrisLabel(piece.role(), piece.exemplar())
          : mission;
    }

    private static String orNone(List<String> names) {
      return names.isEmpty() ? "none" : String.join(", ", names);
    }

    private static boolean near(float found, float wanted) {
      return Math.abs(found - wanted) < 0.01f;
    }

    private boolean cameraHasArrived() {
      return !context.cameraTransition().isActive();
    }

    private static AbsoluteDate date(String text) {
      return TimeConverter.parseUtcDate(text).orElseThrow();
    }

    /** What one call of the hover costs, the cursor over the scene; the first batch only warms. */
    private void measureCost(String view) {
      HoverAppState hover = getState(HoverAppState.class);
      double[] millis = new double[COST_CALLS];
      for (int batch = 0; batch < 2; batch++) {
        for (int i = 0; i < COST_CALLS; i++) {
          long start = System.nanoTime();
          hover.update(0f);
          millis[i] = (System.nanoTime() - start) / 1e6;
        }
      }
      Arrays.sort(millis);
      verdicts.note(
          "cost",
          String.format(
              Locale.ROOT,
              "%s: median %.3f ms, p99 %.3f ms, max %.3f ms over %d calls; scene under the"
                  + " cursor: %s",
              view,
              millis[COST_CALLS / 2],
              millis[(int) (COST_CALLS * 0.99)],
              millis[COST_CALLS - 1],
              COST_CALLS,
              context.hoverState().isSceneUnderCursor()));
    }

    // -------------------------------------------------------------------------------------------
    // Playing
    // -------------------------------------------------------------------------------------------

    private void then(Runnable action, BooleanSupplier until, float settle, Runnable reading) {
      steps.add(new Step(action, until, settle, reading));
    }

    private void then(Runnable action) {
      then(action, () -> true, SETTLED, () -> {});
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
      if (context != null && acted) {
        eachFrame.run();
      }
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
