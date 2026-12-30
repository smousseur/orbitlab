package com.smousseur.orbitlab.measure;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.font.BitmapText;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.profile.AppProfiler;
import com.jme3.profile.AppStep;
import com.jme3.profile.SpStep;
import com.jme3.profile.VpStep;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.util.BufferUtils;
import com.smousseur.orbitlab.OrbitLabApplication;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.app.dataset.DatasetChecker;
import com.smousseur.orbitlab.app.view.AxisConvention;
import com.smousseur.orbitlab.app.view.FocusView;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.app.view.ViewMode;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.scene.PlanetRadius;
import com.smousseur.orbitlab.engine.scene.body.EclipseGeometry;
import com.smousseur.orbitlab.engine.scene.hover.HoverSubject;
import com.smousseur.orbitlab.engine.view.JmeVectorAdapter;
import com.smousseur.orbitlab.measure.InterfaceProbeApp.Rect;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.DebrisTrack;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.states.camera.CameraOrientation;
import com.smousseur.orbitlab.states.fx.AtmosphereAppState;
import com.smousseur.orbitlab.states.mission.MissionRenderer;
import com.smousseur.orbitlab.states.mission.NoticeAppState;
import com.smousseur.orbitlab.ui.component.NoticeCard;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.RotationConvention;
import org.hipparchus.geometry.euclidean.threed.RotationOrder;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.orekit.bodies.CelestialBodyFactory;
import org.orekit.bodies.GeodeticPoint;
import org.orekit.bodies.OneAxisEllipsoid;
import org.orekit.frames.Frame;
import org.orekit.frames.TopocentricFrame;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;

/**
 * Throwaway probe: the real application seen from the viewpoints the atmosphere will change, and
 * from those it must leave alone, with what each frame costs.
 *
 * <p>Run alone, the application refusing to start twice in one JVM, with {@code
 * -Dorbitlab.probe.set=<name>} and {@code -Dorbitlab.probe.against=<name>}, see {@link ProbeAlbum}.
 * It needs more heap than the tests have, 2 GB. The user's folder is replaced by one of its own:
 * only the dataset is read from the real one.
 *
 * <p>Three environment variables shorten a run: {@code FX7_VIEWS}, a regular expression on the
 * names of the views to take; {@code FX7_TIMES=no}, to leave the card's times out; {@code
 * FX7_AIR=no}, to start without the state that draws the air. A fourth, {@code
 * FX7_SITE=latitude,longitude}, launches from somewhere else: from under a total eclipse.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Fx7BaselineProbe {

  private static final String VIEWS = System.getenv().getOrDefault("FX7_VIEWS", ".*");
  private static final boolean TIMES = !"no".equals(System.getenv("FX7_TIMES"));
  private static final boolean AIR = !"no".equals(System.getenv("FX7_AIR"));

  private static final String[] SITE =
      System.getenv().getOrDefault("FX7_SITE", "28.562,-80.577").split(",");

  private static final int WIDTH = 1280;
  private static final int HEIGHT = 720;

  @Test
  void lookAtTheSky() throws Exception {
    useAFolderOfItsOwn();
    assertTrue(DatasetChecker.forThisBuild().check().ready(), "the dataset is not installed");
    ProbeAlbum album = ProbeAlbum.open("fx7-l0", "vues");
    CompletableFuture<String> done = new CompletableFuture<>();
    Script script = new Script(album, done);
    OrbitLabApplication application = new Probed(script, done);
    var settings = new AppSettings(true);
    settings.setResolution(WIDTH, HEIGHT);
    settings.setSamples(4);
    settings.setFrameRate(-1);
    settings.setVSync(false);
    application.setSettings(settings);
    application.setShowSettings(false);
    application.start(JmeContext.Type.OffscreenSurface);
    String report;
    try {
      report = done.get(1_500, TimeUnit.SECONDS);
    } finally {
      application.stop(!done.isCompletedExceptionally());
    }
    Files.writeString(album.directory().resolve("rapport.txt"), report, StandardCharsets.UTF_8);
    Files.writeString(
        album.directory().resolve("textes.csv"), script.texts.toString(), StandardCharsets.UTF_8);
    System.out.print(report);
    System.out.print(album.compare());
  }

  /** Before anything reads the user's home: the paths of the application are constants. */
  private static void useAFolderOfItsOwn() throws java.io.IOException {
    Path dataset = Path.of(System.getProperty("user.home"), ".orbitlab", "dataset");
    Path home = Path.of("build", "fx7", "home-" + System.nanoTime()).toAbsolutePath();
    Files.createDirectories(home.resolve(".orbitlab"));
    System.setProperty("user.home", home.toString());
    System.setProperty(
        "dataset.path", home.resolve(".orbitlab").relativize(dataset.toAbsolutePath()).toString());
  }

  private static final class Probed extends OrbitLabApplication {
    private final Script script;
    private final CompletableFuture<String> done;

    Probed(Script script, CompletableFuture<String> done) {
      this.script = script;
      this.done = done;
    }

    @Override
    public void simpleInitApp() {
      super.simpleInitApp();
      if (!AIR) {
        stateManager.detach(stateManager.getState(AtmosphereAppState.class));
      }
      stateManager.attach(script);
    }

    @Override
    public void handleError(String message, Throwable error) {
      done.completeExceptionally(new IllegalStateException(message, error));
    }
  }

  /** What the camera is put on. */
  private sealed interface Subject {
    /** A body, or the whole solar system for {@code null}. */
    record Globe(SolarSystemBody body, float phaseDeg) implements Subject {}

    /**
     * The Sun, seen from behind a body.
     *
     * @param asideDeg how far from the centre of the body, or {@code NaN} for its very edge
     */
    record SunBehind(SolarSystemBody body, float asideDeg) implements Subject {}

    /**
     * A place of the Earth, seen from straight above.
     *
     * @param distanceKm from the centre of the Earth
     */
    record Above(double latitudeDeg, double longitudeDeg, double distanceKm) implements Subject {}

    /**
     * An object of the mission.
     *
     * @param awayFromSunDeg how far to the side of the Sun the camera looks
     * @param raisedDeg how high the camera stands over the object, or {@code NaN} for where the
     *     application puts it on arrival
     */
    record Flight(FollowedObject object, float awayFromSunDeg, float raisedDeg)
        implements Subject {}
  }

  private record Shot(String name, AbsoluteDate date, Subject subject, boolean flame) {}

  private enum Phase {
    LOAD,
    COMPUTE,
    GO,
    AIM,
    SETTLE,
    AIRLESS,
    BARE,
    SCREEN,
    TIME
  }

  @SuppressWarnings("PMD.AvoidStringBufferField")
  private static final class Script extends BaseAppState {
    private static final String LAUNCH = "2027-03-20 16:00:00";
    private static final String ECLIPSE = "2024-04-08 18:17:00";

    /** The same eclipse, partial over the pad, and the day before at the same hour. */
    private static final String ECLIPSE_AT_THE_PAD = "2024-04-08 19:03:00";

    private static final double LATITUDE = Double.parseDouble(SITE[0]);
    private static final double LONGITUDE = Double.parseDouble(SITE[1]);
    private static final float ARRIVAL = Float.NaN;
    private static final float UPWARDS = -3.5f;

    /** From under the object, whose flame is then in front of the sky and not of the sea. */
    private static final float FROM_BELOW = -30f;

    /**
     * The satellite is small and its plasma is not: from where it is seen, the plasma fills all.
     */
    private static final String TOO_CLOSE = "plasma-satellite";

    private static final float STEP_BACK = 4f;

    /** From where the Earth is hardly more than an icon, and the Sun half its width aside. */
    private static final String FROM_AFAR = "disque-de-loin";

    private static final double AFAR_KM = 800_000;
    private static final double MANY_TURNS_DAYS = 3;

    private static final Map<String, Float> STEPS_BACK =
        Map.of(
            "trace-ciel",
            300f,
            "trace-ciel-survol",
            300f,
            "trace-ciel-efface",
            300f,
            "trace-mer",
            4_000f,
            "trace-orbite",
            12_000f,
            "trace-orbite-survol",
            12_000f);

    private static final double LOADING_SECONDS = 4;
    private static final double GOING_SECONDS = 30;

    /** Long enough for the bodies to be back in place after a jump of the clock. */
    private static final double AIMING_SECONDS = 2;

    private static final double SETTLING_SECONDS = 15;
    private static final int SAME_IN_A_ROW = 3;
    private static final String CAMERA = "camera";
    private static final double BETWEEN_READINGS = 0.5;
    private static final int WARM_UP = 60;
    private static final int TIMED = 200;
    private static final int MOST_BLOCKS = 8;

    /**
     * What the stars cost (ms) with the card at full speed: the same drawing in every view, hence
     * the gauge of that speed, which the card lowers by itself when it has little to do.
     */
    private static final double STARS_AT_FULL_SPEED = 0.0262;

    private final ProbeAlbum album;
    private final CompletableFuture<String> done;
    private final StringBuilder texts = new StringBuilder("vue;zone;texte;contraste\n");
    private final StringBuilder notes = new StringBuilder();
    private final StringBuilder times = new StringBuilder();
    private final StringBuilder flames = new StringBuilder();
    private final StringBuilder readable = new StringBuilder();
    private final List<Shot> shots = new ArrayList<>();
    private final Map<Geometry, CullHint> hidden = new HashMap<>();
    private float besideTheRocket = Float.NaN;
    private GpuClock clock;
    private ApplicationContext context;
    private Phase phase = Phase.LOAD;
    private long since = System.nanoTime();
    private int frames;
    private int shot;
    private BufferedImage last;
    private BufferedImage scene;
    private final StringBuilder moving = new StringBuilder();
    private final Map<String, Set<String>> poses = new TreeMap<>();
    private long lastRead;
    private long lastFrame = System.nanoTime();
    private double slowest;
    private int same;

    Script(ProbeAlbum album, CompletableFuture<String> done) {
      this.album = album;
      this.done = done;
    }

    // -------------------------------------------------------------------------------------------
    // What is looked at
    // -------------------------------------------------------------------------------------------

    private void chooseTheShots() {
      MissionEntry entry = mission();
      MissionEphemeris flight = entry.getEphemeris().orElseThrow();
      FollowedObject rocket = new FollowedObject.Primary(entry.id());
      AbsoluteDate launch = date(LAUNCH);

      shots.add(new Shot("temoin-systeme", launch, new Subject.Globe(null, 0f), false));
      for (SolarSystemBody body :
          List.of(
              SolarSystemBody.SUN,
              SolarSystemBody.MOON,
              SolarSystemBody.MARS,
              SolarSystemBody.SATURN)) {
        String name = "temoin-" + body.name().toLowerCase(Locale.ROOT);
        shots.add(new Shot(name, launch, new Subject.Globe(body, 40f), false));
      }
      SolarSystemBody earth = SolarSystemBody.EARTH;
      shots.add(new Shot("globe-jour", launch, new Subject.Globe(earth, 30f), false));
      shots.add(new Shot("globe-croissant", launch, new Subject.Globe(earth, 130f), false));
      shots.add(new Shot("globe-nuit", launch, new Subject.Globe(earth, 180f), false));
      shots.add(new Shot("globe-eclipse", date(ECLIPSE), new Subject.Globe(earth, 0f), false));

      AbsoluteDate noon = noonBefore(launch);
      AbsoluteDate afternoon = padWhenTheSunSinksTo(15.0, noon);
      AbsoluteDate sunset = padWhenTheSunSinksTo(3.0, afternoon);
      AbsoluteDate dusk = padWhenTheSunSinksTo(-6.0, sunset);
      AbsoluteDate night = padWhenTheSunSinksTo(-30.0, dusk);
      add("pas-midi", noon, rocket, 150f, ARRIVAL, false);
      add("pas-midi-ciel", noon, rocket, 150f, UPWARDS, false);
      add("pas-soleil-15deg", afternoon, rocket, 4f, UPWARDS, false);
      add("pas-couchant", sunset, rocket, 4f, UPWARDS, false);
      add("pas-crepuscule", dusk, rocket, 4f, UPWARDS, false);
      add("pas-nuit", night, rocket, 4f, UPWARDS, false);
      for (int height : new int[] {12, 8, 6, 4, 2, 0, -2, -4, -5, -7, -8, -9, -11, -13, -16, -20}) {
        AbsoluteDate then = padWhenTheSunSinksTo(height, afternoon);
        String evening = String.format(Locale.ROOT, "%+03d", height);
        add("soir" + evening, then, rocket, 4f, UPWARDS, false);
        add("dos" + evening, then, rocket, 170f, UPWARDS, false);
      }

      AbsoluteDate low = climbingThrough(flight, 1_500);
      add("panache-ciel-001km", low, rocket, 100f, FROM_BELOW, true);
      AbsoluteDate high = climbingThrough(flight, 10_000);
      add("panache-ciel-010km", high, rocket, 100f, FROM_BELOW, true);
      AbsoluteDate higher = climbingThrough(flight, 45_000);
      add("panache-ciel-045km", higher, rocket, 100f, FROM_BELOW, true);
      add("trace-ciel", climbingThrough(flight, 10_000), rocket, 100f, -15f, false);
      add("trace-ciel-survol", climbingThrough(flight, 10_000), rocket, 100f, -15f, false);
      add("trace-ciel-efface", climbingThrough(flight, 10_000), rocket, 100f, -15f, false);
      add("trace-mer", climbingThrough(flight, 100_000), rocket, 100f, 35f, false);
      add("trace-orbite", inOrbitWith(flight, inOrbitAt(flight), -60), rocket, 100f, 4f, false);
      AbsoluteDate dark = inOrbitWith(flight, inOrbitAt(flight), -60);
      add("trace-orbite-survol", dark, rocket, 100f, 4f, false);
      add("noms-midi", noon, rocket, 0f, -45f, false);
      add("vol-010km-soleil", high, rocket, 0f, -50f, true);
      add("vol-010km", climbingThrough(flight, 10_000), rocket, 100f, ARRIVAL, true);
      add("vol-050km", climbingThrough(flight, 50_000), rocket, 100f, ARRIVAL, true);
      add("vol-100km", climbingThrough(flight, 100_000), rocket, 100f, ARRIVAL, true);
      AbsoluteDate inOrbit = climbingThrough(flight, 390_000);
      add("vol-400km-jour", inOrbitWith(flight, inOrbit, 40), rocket, 100f, ARRIVAL, false);
      add("vol-400km-aube", inOrbitWith(flight, inOrbit, -14), rocket, 2f, ARRIVAL, false);
      add("vol-400km-nuit", inOrbitWith(flight, inOrbit, -60), rocket, 100f, ARRIVAL, false);
      for (int km : new int[] {2, 5, 15, 20, 25, 30, 40, 60, 70, 80, 90}) {
        AbsoluteDate then = climbingThrough(flight, km * 1_000.0);
        add(String.format(Locale.ROOT, "montee-%03dkm", km), then, rocket, 100f, ARRIVAL, true);
      }
      describe(flight);
      addTheFalls(entry, flight, rocket);
      addTheSun(flight, rocket, afternoon);
      AbsoluteDate eclipse = date(ECLIPSE_AT_THE_PAD);
      add("pas-eclipse", eclipse, rocket, 150f, UPWARDS, false);
      add("pas-eclipse-veille", eclipse.shiftedBy(-86_400), rocket, 150f, UPWARDS, false);
      notes.append(
          String.format(
              Locale.ROOT, "part du Soleil visible du pas : %.4f%n", sunLeftAtThePad(eclipse)));
      shots.add(
          new Shot(
              "ombre-lune",
              date("2024-04-08 18:17:13"),
              new Subject.Above(25.128, -104.487, 8_100),
              false));
      shots.add(
          new Shot(
              "ombre-lune-veille",
              date("2024-04-07 18:17:13"),
              new Subject.Above(25.128, -104.487, 8_100),
              false));
      AbsoluteDate turned = launch.shiftedBy(MANY_TURNS_DAYS * 86_400 - 60);
      shots.add(new Shot("tours-jour", turned, new Subject.Globe(earth, 30f), false));
      shots.add(new Shot("tours-nuit", turned, new Subject.Globe(earth, 180f), false));
    }

    /** The Sun's disc: over every body, at every height over the pad, in orbit, and eclipsed. */
    private void addTheSun(MissionEphemeris flight, FollowedObject rocket, AbsoluteDate afternoon) {
      AbsoluteDate launch = date(LAUNCH);
      for (SolarSystemBody body : SolarSystemBody.values()) {
        if (body != SolarSystemBody.SUN) {
          String name = body.name().toLowerCase(Locale.ROOT);
          shots.add(new Shot("disque-" + name, launch, new Subject.SunBehind(body, 24f), false));
        }
      }
      for (SolarSystemBody body : List.of(SolarSystemBody.MOON, SolarSystemBody.EARTH)) {
        String name = body.name().toLowerCase(Locale.ROOT);
        Subject edge = new Subject.SunBehind(body, Float.NaN);
        shots.add(new Shot("disque-bord-" + name, launch, edge, false));
        Subject behind = new Subject.SunBehind(body, 1f);
        shots.add(new Shot("disque-cache-" + name, launch, behind, false));
      }
      Subject farFromTheEarth = new Subject.SunBehind(SolarSystemBody.EARTH, 10f);
      shots.add(new Shot(FROM_AFAR, launch, farFromTheEarth, false));
      AbsoluteDate shadowed = date("2025-03-14 06:58:00");
      Subject moon = new Subject.SunBehind(SolarSystemBody.MOON, 24f);
      shots.add(new Shot("disque-moon-eclipse", shadowed, moon, false));
      for (int height : new int[] {30, 10, 5, 2, 1, 0}) {
        AbsoluteDate then = height == 30 ? thirtyBefore(afternoon) : sinkingTo(height, afternoon);
        String name = String.format(Locale.ROOT, "disque-sol%+03d", height);
        add(name, then, rocket, 3f, (float) -sunHeightAtThePad(then), false);
      }
      AbsoluteDate inOrbit = inOrbitAt(flight);
      add("disque-orbite", inOrbitWith(flight, inOrbit, 40), rocket, 3f, -40f, false);
      add("disque-fusee", inOrbitWith(flight, inOrbit, 40), rocket, 0f, -40f, false);
      add("disque-aube", inOrbitWith(flight, inOrbit, -19.3), rocket, 3f, 19.3f, false);
      // Total over the north of Spain, the Sun ten degrees high: any higher, it is out of the
      // picture, the camera hardly looking up from the pad. To be seen with FX7_SITE=42.6,-5.57.
      for (String time : new String[] {"18:00:00", "18:20:00", "18:28:20", "18:29:20"}) {
        AbsoluteDate then = date("2026-08-12 " + time);
        String name = "disque-eclipse-" + time.substring(0, 5).replace(":", "h");
        add(name, then, rocket, 3f, (float) -sunHeightAtThePad(then), false);
      }
    }

    private static AbsoluteDate sinkingTo(int height, AbsoluteDate afternoon) {
      return padWhenTheSunSinksTo(height, afternoon);
    }

    private static AbsoluteDate thirtyBefore(AbsoluteDate afternoon) {
      return padWhenTheSunSinksTo(30, afternoon.shiftedBy(-3 * 3_600));
    }

    /** Some forty turns of a low orbit whose plane drifts, drawn side by side a pixel apart. */
    private static MissionEphemeris manyTurns(AbsoluteDate launch) {
      double radius = 6_778_137.0;
      double rate = Math.sqrt(3.986004418e14 / (radius * radius * radius));
      double drift = Math.toRadians(-7.5) / 86_400;
      List<MissionEphemerisPoint> points = new ArrayList<>();
      for (double t = 0; t < MANY_TURNS_DAYS * 86_400; t += 120) {
        Rotation plane =
            new Rotation(
                RotationOrder.ZXZ,
                RotationConvention.VECTOR_OPERATOR,
                drift * t,
                Math.toRadians(28.5),
                rate * t);
        points.add(
            new MissionEphemerisPoint(
                launch.shiftedBy(t),
                plane.applyTo(new Vector3D(radius, 0, 0)),
                plane.applyTo(new Vector3D(0, radius * rate, 0)),
                "Coasting",
                false,
                10_000.0,
                400_000.0,
                TrajectoryArc.earth()));
      }
      return new MissionEphemeris(points);
    }

    private void add(
        String name,
        AbsoluteDate date,
        FollowedObject object,
        float awayFromSunDeg,
        float raisedDeg,
        boolean flame) {
      Subject subject = new Subject.Flight(object, awayFromSunDeg, raisedDeg);
      shots.add(new Shot(name, date, subject, flame));
      notes.append(
          String.format(
              Locale.ROOT,
              "%-20s %s, Soleil a %.1f deg%n",
              name,
              date.toStringRfc3339(org.orekit.time.TimeScalesFactory.getUTC()),
              sunHeightFrom(object, date)));
    }

    /** The hottest instant of each piece that falls, and of the payload brought down on purpose. */
    private void addTheFalls(MissionEntry entry, MissionEphemeris flight, FollowedObject rocket) {
      for (DebrisTrack piece : entry.getDebris()) {
        FollowedObject object =
            new FollowedObject.Debris(entry.id(), piece.role(), piece.exemplarIndex());
        if (piece.exemplarIndex() > 1 || piece.ephemeris().lastPoint().altitudeMeters() > 1_000) {
          continue;
        }
        MissionEphemerisPoint hottest = hottest(piece.ephemeris(), piece.ephemeris().startDate());
        String name = "plasma-" + piece.role().name().toLowerCase(Locale.ROOT);
        note(name, hottest);
        add(name, hottest.time(), object, 100f, 10f, true);
        add(name + "-ciel", hottest.time(), object, 100f, FROM_BELOW, true);
      }
      if (flight.lastPoint().altitudeMeters() < 1_000) {
        MissionEphemerisPoint hottest = hottest(flight, flight.endDate().shiftedBy(-2_400));
        note(TOO_CLOSE, hottest);
        add(TOO_CLOSE, hottest.time(), rocket, 100f, 10f, true);
      }
    }

    private void note(String name, MissionEphemerisPoint point) {
      notes.append(
          String.format(
              Locale.ROOT,
              "%-20s %.0f km, %.0f m/s dans l'air%n",
              name,
              point.altitudeMeters() / 1_000,
              speedInTheAir(point)));
    }

    private static MissionEphemerisPoint hottest(MissionEphemeris flight, AbsoluteDate from) {
      return flight.allPoints().stream()
          .filter(point -> point.time().compareTo(from) >= 0)
          .max(java.util.Comparator.comparingDouble(Script::heating))
          .orElseThrow();
    }

    /** Heat flux up to a factor: the square root of the density, times the cube of the speed. */
    private static double heating(MissionEphemerisPoint point) {
      return Math.exp(-point.altitudeMeters() / 14_400.0) * Math.pow(speedInTheAir(point), 3);
    }

    private static double speedInTheAir(MissionEphemerisPoint point) {
      Vector3D spin = new Vector3D(0, 0, Constants.WGS84_EARTH_ANGULAR_VELOCITY);
      return point.velocity().subtract(Vector3D.crossProduct(spin, point.position())).getNorm();
    }

    private void describe(MissionEphemeris flight) {
      String stage = "";
      for (MissionEphemerisPoint point : flight.allPoints()) {
        String now = point.stageName() + (point.propulsive() ? " (moteur)" : "");
        if (!now.equals(stage)) {
          notes.append(
              String.format(
                  Locale.ROOT,
                  "  T%+7.0f s %7.1f km  %s%n",
                  point.time().durationFrom(flight.startDate()),
                  point.altitudeMeters() / 1_000,
                  now));
          stage = now;
        }
      }
      notes.append(
          String.format(
              Locale.ROOT,
              "  T%+7.0f s fin a %.1f km%n",
              flight.endDate().durationFrom(flight.startDate()),
              flight.lastPoint().altitudeMeters() / 1_000));
    }

    private static AbsoluteDate inOrbitAt(MissionEphemeris flight) {
      return climbingThrough(flight, 390_000);
    }

    private static AbsoluteDate climbingThrough(MissionEphemeris flight, double altitude) {
      List<MissionEphemerisPoint> points = flight.allPoints();
      for (int i = 1; i < points.size(); i++) {
        double before = points.get(i - 1).altitudeMeters();
        double after = points.get(i).altitudeMeters();
        if (before < altitude && after >= altitude) {
          double span = points.get(i).time().durationFrom(points.get(i - 1).time());
          return points.get(i - 1).time().shiftedBy(span * (altitude - before) / (after - before));
        }
      }
      throw new IllegalStateException("never at " + altitude);
    }

    /** The first time after a date the Sun rises through a height, seen from the flight. */
    private static AbsoluteDate inOrbitWith(
        MissionEphemeris flight, AbsoluteDate from, double heightDeg) {
      AbsoluteDate end = flight.endDate();
      double before = sunHeight(flight.displayPointAt(from).position(), from);
      for (AbsoluteDate at = from.shiftedBy(5); at.compareTo(end) < 0; at = at.shiftedBy(5)) {
        double height = sunHeight(flight.displayPointAt(at).position(), at);
        if (before < heightDeg && height >= heightDeg) {
          return at;
        }
        before = height;
      }
      throw new IllegalStateException("the Sun never rises through " + heightDeg);
    }

    private double sunHeightFrom(FollowedObject object, AbsoluteDate date) {
      MissionEphemeris flight = context.missionContext().ephemerisOf(object).orElseThrow();
      return sunHeight(MissionRenderer.renderedPointOf(flight, date).position(), date);
    }

    private static double sunHeight(Vector3D place, AbsoluteDate date) {
      Vector3D sun = CelestialBodyFactory.getSun().getPosition(date, OrekitService.get().gcrf());
      return Math.toDegrees(
          Math.asin(sun.subtract(place).normalize().dotProduct(place.normalize())));
    }

    /** How much of the Sun the Moon leaves, worked out from Orekit's own positions. */
    private static double sunLeftAtThePad(AbsoluteDate date) {
      Frame gcrf = OrekitService.get().gcrf();
      Vector3D place = pad().getPosition(date, gcrf);
      Vector3D toTheMoon = CelestialBodyFactory.getMoon().getPosition(date, gcrf).subtract(place);
      Vector3D toTheSun = CelestialBodyFactory.getSun().getPosition(date, gcrf).subtract(place);
      return EclipseGeometry.illuminationFraction(
          EclipseGeometry.separationRadians(toTheMoon, toTheSun),
          EclipseGeometry.angularRadius(
              PlanetRadius.radiusFor(SolarSystemBody.MOON), toTheMoon.getNorm()),
          EclipseGeometry.sunApparentRadius(toTheSun.getNorm()));
    }

    private static TopocentricFrame pad() {
      OneAxisEllipsoid earth =
          new OneAxisEllipsoid(
              Constants.WGS84_EARTH_EQUATORIAL_RADIUS,
              Constants.WGS84_EARTH_FLATTENING,
              OrekitService.get().itrf());
      return new TopocentricFrame(
          earth,
          new GeodeticPoint(Math.toRadians(LATITUDE), Math.toRadians(LONGITUDE), 3.0),
          "pad");
    }

    private static double sunHeightAtThePad(AbsoluteDate date) {
      Vector3D sun = CelestialBodyFactory.getSun().getPosition(date, OrekitService.get().gcrf());
      return Math.toDegrees(pad().getElevation(sun, OrekitService.get().gcrf(), date));
    }

    private static AbsoluteDate noonBefore(AbsoluteDate launch) {
      AbsoluteDate best = launch.shiftedBy(-26 * 3_600);
      for (int minute = -26 * 60; minute < -4 * 60; minute += 2) {
        AbsoluteDate at = launch.shiftedBy(minute * 60.0);
        if (sunHeightAtThePad(at) > sunHeightAtThePad(best)) {
          best = at;
        }
      }
      return best;
    }

    private static AbsoluteDate padWhenTheSunSinksTo(double heightDeg, AbsoluteDate from) {
      AbsoluteDate at = from;
      while (sunHeightAtThePad(at) > heightDeg) {
        at = at.shiftedBy(20);
      }
      return at;
    }

    // -------------------------------------------------------------------------------------------
    // Going there
    // -------------------------------------------------------------------------------------------

    private void createTheMission() {
      Map<String, Object> values = new HashMap<>();
      values.put("MISSION_NAME", "Atmosphere");
      values.put("LAUNCH_SITE_NAME", "Cape Canaveral - USA");
      values.put("LAUNCH_SITE_LAT", LATITUDE);
      values.put("LAUNCH_SITE_LONG", LONGITUDE);
      values.put("LAUNCH_SITE_ALT", 3.0);
      values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
      values.put("PAYLOAD_TYPE", "EARTH_OBS_SAT");
      values.put("PAYLOAD_MASS", 10_000.0);
      values.put("LEO_PERIGEE_ALT", 400.0);
      values.put("LEO_APOGEE_ALT", 400.0);
      values.put("DEORBIT", "true");
      values.put("LAUNCH_DATE", LAUNCH);
      context
          .eventBus()
          .publishUiNavigation(
              new EventBus.UiNavigationEvent.CreateMission(MissionType.LEO, values));
    }

    private MissionEntry mission() {
      return context.missionContext().getMissions().iterator().next();
    }

    private void go(Shot to) {
      context.clock().pause();
      context.clock().seek(to.date());
      if (to.name().startsWith("tours")) {
        mission().setEphemeris(manyTurns(date(LAUNCH)));
      }
      if (to.subject() instanceof Subject.Flight flight) {
        context
            .displaySettings()
            .setDebrisVisible(flight.object() instanceof FollowedObject.Debris);
      }
    }

    private boolean isThere(Shot to) {
      if (context.cameraTransition().isActive()) {
        return false;
      }
      ViewMode mode = context.focusView().getMode();
      return switch (to.subject()) {
        case Subject.Globe globe when globe.body() == null -> {
          if (mode != ViewMode.SOLAR) {
            context.cameraTransition().requestSolar();
          }
          yield mode == ViewMode.SOLAR;
        }
        case Subject.SunBehind behind -> {
          boolean there = context.focusView().isFocused(behind.body());
          if (!there) {
            context.cameraTransition().requestPlanet(behind.body());
          }
          yield there;
        }
        case Subject.Above above -> {
          boolean there = context.focusView().isFocused(SolarSystemBody.EARTH);
          if (!there) {
            context.cameraTransition().requestPlanet(SolarSystemBody.EARTH);
          }
          yield there;
        }
        case Subject.Globe globe -> {
          boolean there = context.focusView().isFocused(globe.body());
          if (!there) {
            context.cameraTransition().requestPlanet(globe.body());
          }
          yield there;
        }
        case Subject.Flight flight -> {
          boolean there =
              mode == ViewMode.SPACECRAFT
                  && flight.object().equals(context.focusView().getFocusedObject());
          if (!there && mode == ViewMode.SPACECRAFT
              || context.focusView().isFocused(SolarSystemBody.EARTH)) {
            context.focusController().select(flight.object());
          } else if (!there) {
            context.cameraTransition().requestPlanet(SolarSystemBody.EARTH);
          }
          yield there;
        }
      };
    }

    /**
     * As the cursor on an icon does: the one of the rocket, or another, which dims the rocket's.
     */
    private void hover(String name) {
      if (frames != 1) {
        return;
      }
      context.hoverState().iconUnderCursor().ifPresent(context.hoverState()::iconExited);
      if (name.endsWith("-survol")) {
        context
            .hoverState()
            .iconEntered(new HoverSubject.Craft(new FollowedObject.Primary(mission().id())));
      } else if (name.endsWith("-efface")) {
        context.hoverState().iconEntered(new HoverSubject.Body(SolarSystemBody.MARS));
      }
    }

    /**
     * The trajectory is only drawn from where the rocket is no more than an icon. The distance
     * stays from one view to the next, hence the way back.
     */
    private void stepBackToTheTrace(String name) {
      if (frames != 1) {
        return;
      }
      FocusView view = context.focusView();
      if (name.startsWith("trace") && Float.isNaN(besideTheRocket)) {
        besideTheRocket = view.getCameraDistance();
      }
      if (name.startsWith("trace")) {
        view.setCameraDistance(STEPS_BACK.get(name) * besideTheRocket);
      } else if (!Float.isNaN(besideTheRocket)) {
        view.setCameraDistance(besideTheRocket);
        besideTheRocket = Float.NaN;
      }
    }

    private void aim(Shot to) {
      CameraOrientation wanted =
          switch (to.subject()) {
            case Subject.Globe globe when globe.body() == null -> CameraOrientation.defaults();
            case Subject.Globe globe -> aroundTheGlobe(globe);
            case Subject.SunBehind behind -> behind(behind);
            case Subject.Above above -> over(above);
            case Subject.Flight flight -> besideTheFlight(flight);
          };
      context.orbitCamera().setOrientation(wanted);
    }

    private CameraOrientation behind(Subject.SunBehind behind) {
      Vector3f towardsTheSun = toTheSunFrom(behind.body());
      Vector3f aside = level(Vector3f.UNIT_Y.cross(towardsTheSun), towardsTheSun);
      float distance = context.nearCamera().getLocation().length();
      double radius = PlanetRadius.radiusFor(behind.body()) / 1_000;
      float turn =
          Float.isNaN(behind.asideDeg())
              ? (float) Math.asin(radius / distance)
              : behind.asideDeg() * FastMath.DEG_TO_RAD;
      return CameraOrientation.fromOffsetDirection(
          towardsTheSun.mult(-FastMath.cos(turn)).add(aside.mult(FastMath.sin(turn))));
    }

    /** Where the Sun is to be drawn, from the far scene and its camera: how wide, and where. */
    private String whereTheSunIs() {
      Vector3f sun =
          context.getPlanets().get(SolarSystemBody.SUN).view().spatial().getWorldTranslation();
      Camera camera = getApplication().getCamera();
      Vector3f sight = sun.subtract(camera.getLocation());
      double apparent =
          EclipseGeometry.sunApparentRadius(sight.length() * RenderContext.SOLAR_METERS_PER_UNIT);
      double halfField = camera.getFrustumTop() / camera.getFrustumNear();
      Vector3f place = camera.getScreenCoordinates(sun);
      return String.format(
          Locale.ROOT,
          "Soleil en %.1f, %.1f, large de %.2f px, a %.3f deg du centre, camera a %.1f km",
          place.x,
          HEIGHT - place.y,
          2 * Math.tan(apparent) * HEIGHT / 2 / halfField,
          Math.toDegrees(
              Math.acos(Math.clamp(sight.normalize().dot(camera.getDirection()), -1f, 1f))),
          context.nearCamera().getLocation().length());
    }

    private CameraOrientation over(Subject.Above above) {
      context
          .focusView()
          .setCameraDistance(
              (float) (above.distanceKm() * 1_000 / RenderContext.SOLAR_METERS_PER_UNIT));
      GeodeticPoint place =
          new GeodeticPoint(
              Math.toRadians(above.latitudeDeg()), Math.toRadians(above.longitudeDeg()), 0.0);
      Vector3D position =
          new TopocentricFrame(pad().getParentShape(), place, "place")
              .getPosition(context.clock().now(), OrekitService.get().gcrf());
      return CameraOrientation.fromOffsetDirection(world(position.normalize()));
    }

    private CameraOrientation aroundTheGlobe(Subject.Globe globe) {
      if (globe.body() == SolarSystemBody.SUN) {
        return CameraOrientation.defaults();
      }
      CameraOrientation facing = CameraOrientation.fromOffsetDirection(toTheSunFrom(globe.body()));
      return new CameraOrientation(
          facing.yawRad() + globe.phaseDeg() * FastMath.DEG_TO_RAD,
          CameraOrientation.defaults().pitchRad());
    }

    /**
     * Computed rather than read off the scene, which takes a moment to follow a clock that jumps by
     * three years, and whose bodies are not placed to the last bit from one launch to the next.
     */
    private Vector3f toTheSunFrom(SolarSystemBody body) {
      AbsoluteDate now = context.clock().now();
      Frame gcrf = OrekitService.get().gcrf();
      Vector3D sun = OrekitService.get().body(SolarSystemBody.SUN).getPosition(now, gcrf);
      return world(sun.subtract(OrekitService.get().body(body).getPosition(now, gcrf)).normalize());
    }

    /** The orientation is counted in the frame of the place: ahead, up, and to the right. */
    private CameraOrientation besideTheFlight(Subject.Flight flight) {
      MissionEphemeris ephemeris =
          context.missionContext().ephemerisOf(flight.object()).orElseThrow();
      MissionEphemerisPoint point =
          MissionRenderer.renderedPointOf(ephemeris, context.clock().now());
      Vector3f up = world(point.position().normalize());
      Vector3f ahead = level(world(point.velocity().normalize()), up);
      Vector3f right = ahead.cross(up);
      Vector3f towardsTheSun = level(toTheSunFrom(SolarSystemBody.EARTH), up);
      Vector3f aside = up.cross(towardsTheSun);
      float turn = flight.awayFromSunDeg() * FastMath.DEG_TO_RAD;
      Vector3f sight = towardsTheSun.mult(FastMath.cos(turn)).add(aside.mult(FastMath.sin(turn)));
      double ground = Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
      double dip = Math.acos(ground / (ground + Math.max(0.0, point.altitudeMeters())));
      float raised =
          Float.isNaN(flight.raisedDeg())
              ? (float) dip + 5f * FastMath.DEG_TO_RAD
              : flight.raisedDeg() * FastMath.DEG_TO_RAD;
      Vector3f offset = sight.mult(-FastMath.cos(raised)).add(up.mult(FastMath.sin(raised)));
      return CameraOrientation.fromOffsetDirection(
          new Vector3f(offset.dot(ahead), offset.dot(up), offset.dot(right)));
    }

    private static Vector3f world(Vector3D icrf) {
      return JmeVectorAdapter.toVector3f(AxisConvention.ICRF_TO_JME_Y_UP.icrfToJme(icrf));
    }

    private static Vector3f level(Vector3f direction, Vector3f up) {
      return direction.subtract(up.mult(direction.dot(up))).normalizeLocal();
    }

    // -------------------------------------------------------------------------------------------
    // Playing
    // -------------------------------------------------------------------------------------------

    private void enter(Phase next) {
      phase = next;
      since = System.nanoTime();
      frames = 0;
    }

    private double elapsed() {
      return (System.nanoTime() - since) / 1e9;
    }

    @Override
    public void update(float tpf) {
      if (done.isDone()) {
        return;
      }
      frames++;
      if (phase == Phase.GO || phase == Phase.AIM) {
        slowest = Math.max(slowest, (System.nanoTime() - lastFrame) / 1e6);
      }
      lastFrame = System.nanoTime();
      if (context == null) {
        context = contextOfTheApplication();
        clock = new GpuClock(getApplication().getRenderManager());
        getApplication().setAppProfiler(clock);
      }
      switch (phase) {
        case LOAD -> {
          if (elapsed() > LOADING_SECONDS && isLoaded()) {
            context.clock().pause();
            context.clock().seek(date(LAUNCH));
            createTheMission();
            enter(Phase.COMPUTE);
          }
        }
        case COMPUTE -> compute();
        case GO -> {
          closeTheNotices();
          if (isThere(shots.get(shot))) {
            enter(Phase.AIM);
          } else if (elapsed() > GOING_SECONDS) {
            throw new IllegalStateException("never reached " + shots.get(shot).name());
          }
        }
        case AIM -> {
          if (frames == 1 && TOO_CLOSE.equals(shots.get(shot).name())) {
            FocusView view = context.focusView();
            view.setCameraDistance(STEP_BACK * view.getCameraDistance());
          }
          if (frames == 1 && FROM_AFAR.equals(shots.get(shot).name())) {
            context
                .focusView()
                .setCameraDistance((float) (AFAR_KM * 1_000 / RenderContext.SOLAR_METERS_PER_UNIT));
          }
          stepBackToTheTrace(shots.get(shot).name());
          hover(shots.get(shot).name());
          aim(shots.get(shot));
          if (elapsed() > AIMING_SECONDS) {
            last = null;
            same = 0;
            poses.clear();
            gui().setCullHint(CullHint.Always);
            notes.append(
                String.format(
                    Locale.ROOT,
                    "%-20s image la plus lente en y allant : %.0f ms%n",
                    shots.get(shot).name(),
                    slowest));
            slowest = 0;
            enter(Phase.SETTLE);
          }
        }
        case SETTLE, AIRLESS, BARE, SCREEN -> {
          // Read once drawn, in postRender.
        }
        case TIME -> clock.keep(frames > WARM_UP);
      }
    }

    /** Every globe has its model: what is drawn from here on does not change by itself. */
    private boolean isLoaded() {
      return context.getPlanets().values().stream()
          .allMatch(
              planet ->
                  InterfaceProbeApp.all(planet.view().nearSpatial(), Geometry.class).stream()
                      .anyMatch(part -> !"Corona".equals(part.getName())));
    }

    private void compute() {
      if (context.missionContext().getMissions().isEmpty()) {
        return;
      }
      MissionStatus status = mission().mission().getStatus();
      if (status == MissionStatus.DRAFT && frames > 5) {
        context.eventBus().publishMissionAction(mission().id(), EventBus.MissionAction.OPTIMIZE);
        frames = -10_000;
      }
      if (status == MissionStatus.FAILED) {
        throw new IllegalStateException("the mission failed: " + mission().getLastError());
      }
      if (status == MissionStatus.READY && mission().getEphemeris().isPresent()) {
        notes.append(String.format(Locale.ROOT, "mission calculee en %.1f s%n", elapsed()));
        if (!mission().isVisible()) {
          mission().setVisible(true);
        }
        chooseTheShots();
        shots.removeIf(taken -> !taken.name().matches(VIEWS));
        go(shots.getFirst());
        enter(Phase.GO);
      }
    }

    /** Set on the geometries once every state has run, or the views would show them again. */
    @Override
    public void render(RenderManager renderManager) {
      if (phase != Phase.BARE) {
        return;
      }
      for (Node root :
          List.of(context.sceneGraph().getNearRoot(), context.sceneGraph().getFarRoot())) {
        for (Geometry part : InterfaceProbeApp.all(root, Geometry.class)) {
          if (isAFlame(part) && !hidden.containsKey(part)) {
            hidden.put(part, part.getLocalCullHint());
            part.setCullHint(CullHint.Always);
          }
        }
      }
    }

    private static boolean isAFlame(Spatial part) {
      for (Spatial at = part; at != null; at = at.getParent()) {
        String name = String.valueOf(at.getName()).toLowerCase(Locale.ROOT);
        if (name.contains("plume") || name.contains("reentry") || name.contains("volume")) {
          return true;
        }
      }
      return false;
    }

    @Override
    public void postRender() {
      if (done.isDone() || context == null) {
        return;
      }
      switch (phase) {
        case SETTLE -> settle();
        case AIRLESS -> {
          if (frames < 3) {
            return;
          }
          notes.append(
              String.format(
                  Locale.ROOT,
                  "%-20s sans l'etat du ciel : %s%n",
                  shots.get(shot).name(),
                  whereItMoves(scene, read())));
          air().setEnabled(true);
          gui().setCullHint(CullHint.Never);
          enter(Phase.SCREEN);
        }
        case BARE -> {
          if (frames < 3) {
            return;
          }
          readTheFlame(shots.get(shot).name(), read());
          hidden.forEach(Spatial::setCullHint);
          hidden.clear();
          gui().setCullHint(CullHint.Never);
          enter(Phase.SCREEN);
        }
        case SCREEN -> {
          if (frames < 20) {
            return;
          }
          String name = shots.get(shot).name();
          BufferedImage screen = read();
          album.add(name + "-ecran", screen);
          readTheTexts(name, screen);
          if (!TIMES) {
            next();
            return;
          }
          clock.reset();
          enter(Phase.TIME);
        }
        case TIME -> {
          if (clock.kept() < TIMED) {
            return;
          }
          clock.endABlock();
          if (clock.starsOfTheBest() <= STARS_AT_FULL_SPEED || clock.blocks() >= MOST_BLOCKS) {
            times.append(clock.line(shots.get(shot).name()));
            clock.keep(false);
            next();
          }
        }
        default -> {
          // Nothing to read on the way.
        }
      }
    }

    private void settle() {
      if ((System.nanoTime() - lastRead) / 1e9 < BETWEEN_READINGS) {
        return;
      }
      lastRead = System.nanoTime();
      readThePoses();
      BufferedImage now = read();
      int moved = last == null ? -1 : different(last, now);
      if (moved > 0) {
        moving.setLength(0);
        moving.append(whereItMoves(last, now));
      }
      same = moved == 0 ? same + 1 : 0;
      last = now;
      boolean late = elapsed() > SETTLING_SECONDS;
      if (same < SAME_IN_A_ROW - 1 && !late) {
        return;
      }
      String name = shots.get(shot).name();
      if (late) {
        notes.append(name).append(" : bouge encore, ").append(moving).append('\n');
        long changing = poses.values().stream().filter(values -> values.size() > 1).count();
        notes.append(
            String.format(
                Locale.ROOT,
                "    poses qui changent : %d sur %d, camera %s%n",
                changing,
                poses.size(),
                poses.get(CAMERA).size() == 1 ? "fixe" : "mobile"));
      }
      moving.setLength(0);
      scene = now;
      album.add(name, now);
      if (name.startsWith("disque-")) {
        notes.append(String.format(Locale.ROOT, "%-20s %s%n", name, whereTheSunIs()));
      }
      if (AIR && (name.startsWith("temoin-") || name.startsWith("disque-"))) {
        air().setEnabled(false);
        enter(Phase.AIRLESS);
      } else if (shots.get(shot).flame()) {
        enter(Phase.BARE);
      } else {
        gui().setCullHint(CullHint.Never);
        enter(Phase.SCREEN);
      }
    }

    private AtmosphereAppState air() {
      return getStateManager().getState(AtmosphereAppState.class);
    }

    /** Every value the poses take while the clock is stopped: one each, if nothing moves. */
    private void readThePoses() {
      Camera near = context.nearCamera();
      poses
          .computeIfAbsent(CAMERA, key -> new HashSet<>())
          .add(near.getRotation() + " " + near.getLocation());
      for (Geometry part :
          InterfaceProbeApp.all(context.sceneGraph().getNearRoot(), Geometry.class)) {
        if (isHidden(part)) {
          continue;
        }
        String name = part.getParent().getName() + "/" + part.getName();
        poses
            .computeIfAbsent(name + ", orientation", key -> new HashSet<>())
            .add(part.getWorldRotation().toString());
        poses
            .computeIfAbsent(name + ", position", key -> new HashSet<>())
            .add(part.getWorldTranslation().toString());
      }
    }

    private void next() {
      shot++;
      if (shot < shots.size()) {
        go(shots.get(shot));
        enter(Phase.GO);
        return;
      }
      done.complete(
          "GPU "
              + org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER)
              + ", "
              + WIDTH
              + "x"
              + HEIGHT
              + ", 4 echantillons, mediane de "
              + TIMED
              + " images\n\n"
              + GpuClock.header()
              + times
              + "\nFlammes et plasma\n"
              + flames
              + "\nTextes\n"
              + readable
              + "\nNotes\n"
              + notes
              + "\n");
    }

    // -------------------------------------------------------------------------------------------
    // Reading
    // -------------------------------------------------------------------------------------------

    /** How far the flame stands out from what is behind it: the same frame, without it. */
    private void readTheFlame(String name, BufferedImage without) {
      int pixels = 0;
      long gain = 0;
      double brightest = 1;
      for (int y = 0; y < HEIGHT; y++) {
        for (int x = 0; x < WIDTH; x++) {
          int with = scene.getRGB(x, y);
          int bare = without.getRGB(x, y);
          int change = greatestChange(with, bare);
          if (change >= 8) {
            pixels++;
            gain += change;
            brightest = Math.max(brightest, PixelReading.ratio(with, bare));
          }
        }
      }
      flames.append(
          String.format(
              Locale.ROOT,
              "%-20s %7d pixels, ecart moyen %5.1f / 255, contraste max %5.1f%n",
              name,
              pixels,
              pixels == 0 ? 0.0 : (double) gain / pixels,
              brightest));
    }

    /**
     * Texts laid straight on the sky are read against the scene behind them; those of a window
     * against the window, which lets some of the scene through.
     */
    private void readTheTexts(String name, BufferedImage screen) {
      Node sky = context.guiGraph().getPlanetBillboardsNode();
      List<Double> onTheSky = new ArrayList<>();
      List<Double> inWindows = new ArrayList<>();
      for (BitmapText text : InterfaceProbeApp.all(gui(), BitmapText.class)) {
        String written = text.getText().strip().replace('\n', ' ').replace(';', ',');
        if (written.isEmpty() || isHidden(text) || text.getWorldBound() == null) {
          continue;
        }
        Rectangle area =
            InterfaceProbeApp.pixels(Rect.drawn(text))
                .intersection(new Rectangle(0, 0, WIDTH, HEIGHT));
        if (area.isEmpty()) {
          continue;
        }
        boolean isOnTheSky = text.hasAncestor(sky);
        double ratio =
            isOnTheSky
                ? againstTheScene(screen, area)
                : PixelReading.contrast(screen, area).ratio();
        (isOnTheSky ? onTheSky : inWindows).add(ratio);
        texts.append(
            String.format(
                Locale.ROOT,
                "%s;%s;%s;%.2f%n",
                name,
                isOnTheSky ? "ciel" : "fenetre",
                written,
                ratio));
      }
      readable.append(
          String.format(
              Locale.ROOT,
              "%-20s ciel : %s | fenetres : %s%n",
              name,
              spread(onTheSky),
              spread(inWindows)));
    }

    private double againstTheScene(BufferedImage screen, Rectangle area) {
      double best = 1;
      for (int y = area.y; y < area.y + area.height; y++) {
        for (int x = area.x; x < area.x + area.width; x++) {
          best = Math.max(best, PixelReading.ratio(screen.getRGB(x, y), scene.getRGB(x, y)));
        }
      }
      return best;
    }

    private static String spread(List<Double> ratios) {
      if (ratios.isEmpty()) {
        return "aucun";
      }
      double[] sorted = ratios.stream().mapToDouble(Double::doubleValue).sorted().toArray();
      return String.format(
          Locale.ROOT,
          "%2d textes, contraste min %4.1f, median %4.1f",
          sorted.length,
          sorted[0],
          sorted[sorted.length / 2]);
    }

    private static boolean isHidden(Spatial spatial) {
      for (Spatial at = spatial; at != null; at = at.getParent()) {
        if (at.getLocalCullHint() == CullHint.Always) {
          return true;
        }
      }
      return false;
    }

    private static int different(BufferedImage one, BufferedImage other) {
      int count = 0;
      for (int y = 0; y < HEIGHT; y++) {
        for (int x = 0; x < WIDTH; x++) {
          if (one.getRGB(x, y) != other.getRGB(x, y)) {
            count++;
          }
        }
      }
      return count;
    }

    private static String whereItMoves(BufferedImage one, BufferedImage other) {
      Rectangle where = null;
      int greatest = 0;
      for (int y = 0; y < HEIGHT; y++) {
        for (int x = 0; x < WIDTH; x++) {
          int change = greatestChange(one.getRGB(x, y), other.getRGB(x, y));
          if (change > 0) {
            Rectangle pixel = new Rectangle(x, y, 1, 1);
            where = where == null ? pixel : where.union(pixel);
            greatest = Math.max(greatest, change);
          }
        }
      }
      return where == null
          ? "rien"
          : String.format(
              Locale.ROOT,
              "%d px de %d max dans %d..%d x %d..%d",
              different(one, other),
              greatest,
              where.x,
              where.x + where.width,
              where.y,
              where.y + where.height);
    }

    private static int greatestChange(int one, int other) {
      int red = Math.abs((one >> 16 & 0xFF) - (other >> 16 & 0xFF));
      int green = Math.abs((one >> 8 & 0xFF) - (other >> 8 & 0xFF));
      int blue = Math.abs((one & 0xFF) - (other & 0xFF));
      return Math.max(red, Math.max(green, blue));
    }

    private BufferedImage read() {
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
      BufferUtils.destroyDirectBuffer(pixels);
      return image;
    }

    private Node gui() {
      return ((OrbitLabApplication) getApplication()).getGuiNode();
    }

    private void closeTheNotices() {
      Spatial layer = context.guiGraph().getModalNode().getChild(NoticeAppState.NODE_NAME);
      if (layer != null) {
        InterfaceProbeApp.all(layer, NoticeCard.class).forEach(InterfaceProbeApp::closeNotice);
      }
    }

    private static AbsoluteDate date(String text) {
      return TimeConverter.parseUtcDate(text).orElseThrow();
    }

    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    private ApplicationContext contextOfTheApplication() {
      try {
        Field field = OrbitLabApplication.class.getDeclaredField("simulation");
        field.setAccessible(true);
        return (ApplicationContext) field.get(getApplication());
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    }

    @Override
    protected void initialize(Application app) {
      // Nothing to prepare.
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

  /**
   * What the graphics card spends on each part of a frame. Only one query runs at a time on the
   * card, so the parts follow one another and their sum is the frame. Read eight frames later, for
   * the reading not to wait.
   */
  private static final class GpuClock implements AppProfiler {
    private enum Part {
      ETOILES,
      LOIN,
      PRES_OPAQUE,
      PRES_CIEL,
      PRES_AUTRE,
      EFFETS,
      INTERFACE
    }

    private static final int RING = 8;
    private static final int QUERIES = 48;

    private final RenderManager renderManager;
    private final int[][] queries = new int[RING][];
    private final Part[][] asked = new Part[RING][QUERIES];
    private final int[] count = new int[RING];
    private final boolean[] kept = new boolean[RING];
    private final List<double[]> frames = new ArrayList<>();
    private final List<Double> periods = new ArrayList<>();
    private double[] best;
    private int blocks;
    private Part open;
    private boolean inTheNearView;
    private boolean keep;
    private int frame;
    private long began;

    GpuClock(RenderManager renderManager) {
      this.renderManager = renderManager;
    }

    void keep(boolean keep) {
      this.keep = keep;
    }

    int kept() {
      return frames.size();
    }

    int blocks() {
      return blocks;
    }

    double starsOfTheBest() {
      return best[Part.ETOILES.ordinal()];
    }

    /** Keeps the medians of the block when the card was faster than in every one before. */
    void endABlock() {
      int parts = Part.values().length;
      double[] medians = new double[parts + 2];
      for (int i = 0; i < parts; i++) {
        int part = i;
        medians[i] = median(frames.stream().mapToDouble(f -> f[part]).toArray());
      }
      medians[parts] = median(frames.stream().mapToDouble(f -> Arrays.stream(f).sum()).toArray());
      medians[parts + 1] = median(periods.stream().mapToDouble(Double::doubleValue).toArray());
      if (best == null || medians[Part.ETOILES.ordinal()] < starsOfTheBest()) {
        best = medians;
      }
      blocks++;
      frames.clear();
      periods.clear();
    }

    void reset() {
      best = null;
      blocks = 0;
      frames.clear();
      periods.clear();
      Arrays.fill(kept, false);
      keep = false;
    }

    static String header() {
      StringBuilder line =
          new StringBuilder(String.format(Locale.ROOT, "%-20s %8s", "vue (ms GPU)", "TOTAL"));
      for (Part part : Part.values()) {
        line.append(String.format(Locale.ROOT, " %11s", part.name().toLowerCase(Locale.ROOT)));
      }
      return line.append(String.format(Locale.ROOT, " %11s %6s%n", "image_cpu", "blocs"))
          .toString();
    }

    String line(String name) {
      int parts = Part.values().length;
      StringBuilder line =
          new StringBuilder(String.format(Locale.ROOT, "%-20s %8.3f", name, best[parts]));
      for (int i = 0; i < parts; i++) {
        line.append(String.format(Locale.ROOT, " %11.3f", best[i]));
      }
      return line.append(String.format(Locale.ROOT, " %11.3f %6d%n", best[parts + 1], blocks))
          .toString();
    }

    private static double median(double[] values) {
      Arrays.sort(values);
      return values.length == 0 ? Double.NaN : values[values.length / 2];
    }

    @Override
    public void appStep(AppStep step) {
      turnTo(null);
      if (step != AppStep.BeginFrame) {
        return;
      }
      long now = System.nanoTime();
      if (keep) {
        periods.add((now - began) / 1e6);
      }
      began = now;
      frame++;
      int slot = frame % RING;
      if (kept[slot]) {
        double[] spent = new double[Part.values().length];
        for (int i = 0; i < count[slot]; i++) {
          spent[asked[slot][i].ordinal()] +=
              renderManager.getRenderer().getProfilingTime(queries[slot][i]) / 1e6;
        }
        frames.add(spent);
      }
      kept[slot] = keep;
      count[slot] = 0;
    }

    @Override
    public void appSubStep(String... additionalInfo) {
      // Every state would cut the frame here for nothing.
    }

    @Override
    public void vpStep(VpStep step, ViewPort vp, RenderQueue.Bucket bucket) {
      inTheNearView = "NearView".equals(vp.getName());
      if (step == VpStep.EndRender) {
        turnTo(null);
        return;
      }
      turnTo(
          switch (vp.getName()) {
            case "SkyView" -> Part.ETOILES;
            case "NearView" -> partOfTheNearView(step, bucket);
            case "GuiPost", "Gui Default" -> Part.INTERFACE;
            default -> Part.LOIN;
          });
    }

    private Part partOfTheNearView(VpStep step, RenderQueue.Bucket bucket) {
      if (renderManager.getForcedTechnique() != null || step == VpStep.PostFrame) {
        return Part.EFFETS;
      }
      if (step != VpStep.RenderBucket) {
        return Part.PRES_AUTRE;
      }
      return switch (bucket) {
        case Opaque -> Part.PRES_OPAQUE;
        case Sky -> Part.PRES_CIEL;
        default -> Part.PRES_AUTRE;
      };
    }

    @Override
    public void spStep(SpStep step, String... additionalInfo) {
      if (inTheNearView && step == SpStep.ProcPostFrame) {
        turnTo(Part.EFFETS);
      }
    }

    private void turnTo(Part part) {
      if (part == open) {
        return;
      }
      Renderer renderer = renderManager.getRenderer();
      if (open != null) {
        renderer.stopProfiling();
      }
      int slot = frame % RING;
      open = kept[slot] ? part : null;
      if (open == null) {
        return;
      }
      if (queries[slot] == null) {
        queries[slot] = renderer.generateProfilingTasks(QUERIES);
      }
      if (count[slot] == QUERIES) {
        throw new IllegalStateException("a frame in more than " + QUERIES + " parts");
      }
      renderer.startProfiling(queries[slot][count[slot]]);
      asked[slot][count[slot]++] = part;
    }
  }
}
