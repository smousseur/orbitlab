package com.smousseur.orbitlab.measure;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetEventListener;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamTexture;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.profile.AppProfiler;
import com.jme3.profile.AppStep;
import com.jme3.profile.SpStep;
import com.jme3.profile.VpStep;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.TextureUnitException;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.util.BufferUtils;
import com.smousseur.orbitlab.OrbitLabApplication;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.app.dataset.DatasetChecker;
import com.smousseur.orbitlab.app.view.AxisConvention;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.app.view.ViewMode;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.scene.PlanetRadius;
import com.smousseur.orbitlab.engine.view.JmeVectorAdapter;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.states.camera.CameraOrientation;
import com.smousseur.orbitlab.states.fx.LightningAppState;
import com.smousseur.orbitlab.states.mission.MissionRenderer;
import com.smousseur.orbitlab.states.mission.NoticeAppState;
import com.smousseur.orbitlab.states.scene.MeshCalibrationAppState;
import com.smousseur.orbitlab.ui.component.NoticeCard;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.opengl.GL11;
import org.orekit.bodies.CelestialBodyFactory;
import org.orekit.bodies.GeodeticPoint;
import org.orekit.bodies.OneAxisEllipsoid;
import org.orekit.frames.Frame;
import org.orekit.frames.TopocentricFrame;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;

/**
 * Throwaway probe: the Earth of the real application, from the viewpoints its new surface will
 * change, the bodies and the rocket it must leave alone, and what it costs: the card's time, the
 * memory of its textures, the time to read them and to send them.
 *
 * <p>Run alone, the application refusing to start twice in one JVM, with {@code
 * -Dorbitlab.probe.set=<name>} and {@code -Dorbitlab.probe.against=<name>}, see {@link ProbeAlbum}.
 * It needs more heap than the tests have, 2 GB. The user's folder is replaced by one of its own:
 * only the dataset is read from the real one.
 *
 * <p>Two environment variables shorten a run: {@code RND14_VIEWS}, a regular expression on the
 * names of the views to take, and {@code RND14_TIMES=no}, to leave the card's times out. A third,
 * {@code RND14_GRID=yes}, adds the Earth and the Moon under the calibration grid of the G key; a
 * fourth, {@code RND14_CLOUDS=yes}, the pictures the place of the clouds' shadow is read from; a
 * fifth, {@code RND14_NIGHT=yes}, those the light of the cities is read from; a sixth, {@code
 * RND14_RELIEF=yes}, those the light on the slopes and on the sea is read from.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Rnd14BaselineProbe {

  private static final String VIEWS = System.getenv().getOrDefault("RND14_VIEWS", ".*");
  private static final boolean TIMES = !"no".equals(System.getenv("RND14_TIMES"));
  private static final boolean GRID = "yes".equals(System.getenv("RND14_GRID"));
  private static final boolean CLOUDS = "yes".equals(System.getenv("RND14_CLOUDS"));
  private static final boolean NIGHT = "yes".equals(System.getenv("RND14_NIGHT"));
  private static final boolean RELIEF = "yes".equals(System.getenv("RND14_RELIEF"));

  private static final int WIDTH = 1280;
  private static final int HEIGHT = 720;

  @Test
  void lookAtTheEarth() throws Exception {
    useAFolderOfItsOwn();
    if (GRID) {
      System.setProperty("developer.keys", "true");
    }
    assertTrue(DatasetChecker.forThisBuild().check().ready(), "the dataset is not installed");
    ProbeAlbum album = ProbeAlbum.open("rnd14-l0", "vues");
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
    System.out.print(report);
    System.out.print(album.compare());
  }

  /** Before anything reads the user's home: the paths of the application are constants. */
  private static void useAFolderOfItsOwn() throws java.io.IOException {
    Path dataset = Path.of(System.getProperty("user.home"), ".orbitlab", "dataset");
    Path home = Path.of("build", "rnd14", "home-" + System.nanoTime()).toAbsolutePath();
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
      script.listenTo(assetManager);
      super.simpleInitApp();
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

  private record Shot(String name, AbsoluteDate date, Subject subject) {}

  private enum Phase {
    LOAD,
    COMPUTE,
    GO,
    AIM,
    SETTLE,
    ALONE,
    TIME,
    MEMORY
  }

  @SuppressWarnings("PMD.AvoidStringBufferField")
  private static final class Script extends BaseAppState {
    private static final String LAUNCH = "2027-03-20 16:00:00";
    private static final String ECLIPSE = "2024-04-08 18:17:00";
    private static final String WINTER = "2026-12-21 00:00:00";
    private static final String SUMMER = "2027-06-21 00:00:00";

    private static final double LATITUDE = 28.562;
    private static final double LONGITUDE = -80.577;
    private static final float ARRIVAL = Float.NaN;
    private static final float UPWARDS = -3.5f;
    private static final String WITH_GRID = "grille-";

    private static final double LOADING_SECONDS = 4;
    private static final double GOING_SECONDS = 30;

    /** Long enough for the bodies to be back in place after a jump of the clock. */
    private static final double AIMING_SECONDS = 1.5;

    private static final double SETTLING_SECONDS = 6;
    private static final int SAME_IN_A_ROW = 3;
    private static final double BETWEEN_READINGS = 0.25;
    private static final int WARM_UP = 60;
    private static final int TIMED = 200;
    private static final int MOST_BLOCKS = 8;

    /** Whole turns of taking the Earth's textures off the card and sending them again. */
    private static final int ROUNDS = 3;

    /** Enough frames for the driver to have given back, or taken, what it was told to. */
    private static final int BETWEEN_STEPS = 60;

    /** GL_GPU_MEMORY_INFO_CURRENT_AVAILABLE_VIDMEM_NVX, in kilobytes. */
    private static final int FREE_ON_THE_CARD = 0x9049;

    /**
     * What the stars cost (ms) with the card at full speed: the same drawing in every view, hence
     * the gauge of that speed, which the card lowers by itself when it has little to do.
     */
    private static final double STARS_AT_FULL_SPEED = 0.0262;

    private final ProbeAlbum album;
    private final CompletableFuture<String> done;
    private final StringBuilder notes = new StringBuilder();
    private final StringBuilder times = new StringBuilder();
    private final StringBuilder light = new StringBuilder();
    private final StringBuilder memory = new StringBuilder();
    private final StringBuilder loading = new StringBuilder();
    private final Map<String, Long> asked = new ConcurrentHashMap<>();
    private final long started = System.nanoTime();
    private boolean earthSeen;
    private boolean gridShown;
    private int round;
    private int freeBefore;
    private int freeWithout;
    private final List<Shot> shots = new ArrayList<>();
    private final Map<Geometry, CullHint> hidden = new HashMap<>();
    private GpuClock clock;
    private ApplicationContext context;
    private Phase phase = Phase.LOAD;
    private long since = System.nanoTime();
    private int frames;
    private int shot;
    private BufferedImage last;
    private final StringBuilder moving = new StringBuilder();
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

      shots.add(new Shot("temoin-systeme", launch, new Subject.Globe(null, 0f)));
      for (SolarSystemBody body :
          List.of(
              SolarSystemBody.MOON,
              SolarSystemBody.MARS,
              SolarSystemBody.JUPITER,
              SolarSystemBody.SATURN)) {
        String name = "temoin-" + body.name().toLowerCase(Locale.ROOT);
        shots.add(new Shot(name, launch, new Subject.Globe(body, 40f)));
      }

      SolarSystemBody earth = SolarSystemBody.EARTH;
      shots.add(new Shot("globe-jour", launch, new Subject.Globe(earth, 30f)));
      shots.add(new Shot("globe-croissant", launch, new Subject.Globe(earth, 130f)));
      shots.add(new Shot("globe-nuit", launch, new Subject.Globe(earth, 180f)));
      shots.add(new Shot("globe-eclipse", date(ECLIPSE), new Subject.Globe(earth, 0f)));
      if (GRID) {
        shots.add(new Shot(WITH_GRID + "terre", launch, new Subject.Globe(earth, 30f)));
        shots.add(
            new Shot(WITH_GRID + "lune", launch, new Subject.Globe(SolarSystemBody.MOON, 40f)));
      }

      if (RELIEF) {
        shots.add(new Shot("globe-jour-nu", launch, new Subject.Globe(earth, 30f)));
      }

      above("pacifique-nuit", 5, -150, 19_000, sinkingTo(-70, 5, -150, launch));
      above("europe-crepuscule", 45, 12, 10_900, sinkingTo(0, 45, 12, launch));
      above("nil-nuit", 27, 31, 7_900, sinkingTo(-40, 27, 31, launch));
      above("himalaya-soleil-bas", 29, 86, 7_900, sinkingTo(12, 29, 86, launch));
      if (CLOUDS) {
        above("jointure-180", 5, 180, 9_000, noonAfter(5, 180, launch));
        above("jointure-pole-nord", 88, 0, 8_500, noonAfter(88, 0, date(SUMMER)));
        above("jointure-pole-sud", -88, 0, 8_500, noonAfter(-88, 0, date(WINTER)));
        for (String place : List.of("matin", "soir", "midi-sud")) {
          for (String look : List.of("", "-sans-ombre", "-gris")) {
            String name = "nuages-" + place + look;
            switch (place) {
              case "matin" -> above(name, 0, -30, 7_100, sinkingTo(25, 0, -30, launch, -1));
              case "soir" -> above(name, 0, -30, 7_100, sinkingTo(25, 0, -30, launch, 1));
              default -> above(name, 48, -30, 7_100, noonAfter(48, -30, date(WINTER)));
            }
          }
        }
      }
      if (NIGHT) {
        for (int height : List.of(5, 1, -3, -7, -20)) {
          for (String look : List.of("", "-eteintes")) {
            above(
                "villes-caire" + height + look,
                30.12,
                31.35,
                7_100,
                sinkingTo(height, 30.12, 31.35, launch));
          }
        }
        for (String look : List.of("", "-eteintes", "-sans-voile")) {
          above("villes-xian" + look, 34.26, 108.92, 7_100, sinkingTo(-40, 34.26, 108.92, launch));
          above(
              "villes-dallas" + look, 32.89, -96.79, 7_100, sinkingTo(-40, 32.89, -96.79, launch));
        }
        above("nuit-jointure-180", 5, 180, 9_000, sinkingTo(-60, 5, 180, launch));
        above("nuit-jointure-nord", 66, 180, 7_900, sinkingTo(-15, 66, 180, launch));
        above("nuit-pole-nord", 88, 0, 8_500, sinkingTo(-22, 88, 0, date(WINTER)));
        above("nuit-pole-sud", -88, 0, 8_500, sinkingTo(-22, -88, 0, date(SUMMER)));
      }
      if (RELIEF) {
        above("himalaya-soleil-bas-nu", 29, 86, 7_900, sinkingTo(12, 29, 86, launch));
        for (String look : List.of("", "-nu", "-sans-soleil")) {
          above("relief-andes" + look, -22, -68, 7_300, sinkingTo(35, -22, -68, launch));
          above("relief-tibet" + look, 33, 92, 7_300, sinkingTo(35, 33, 92, launch));
          above("mer-crete" + look, 34.5, 25, 7_900, sinkingTo(60, 34.5, 25, date(SUMMER)));
          above("mer-pacifique" + look, 10, -135, 7_900, sinkingTo(60, 10, -135, launch));
        }
        above("cote-libye", 32.5, 22, 7_000, sinkingTo(78, 32.5, 22, date(SUMMER)));
        above("cote-bahamas", 24.5, -77.5, 7_000, sinkingTo(80, 24.5, -77.5, date(SUMMER)));
        above("cote-grands-lacs", 45, -84, 7_300, sinkingTo(65, 45, -84, date(SUMMER)));
        above("alpes-soir", 46, 9, 7_000, sinkingTo(10, 46, 9, launch));
        above("andes-couchant", -22, -68, 7_900, sinkingTo(1, -22, -68, launch));
      }
      above("antilles-reflet", 14, -62, 7_900, sinkingTo(74, 14, -62, noonAfter(14, -62, launch)));
      above("bahamas-jour", 25, -77, 7_900, sinkingTo(50, 25, -77, noonAfter(25, -77, launch)));
      above("ombre-lune", 25.128, -104.487, 8_100, date("2024-04-08 18:17:13"));
      above("ombre-lune-veille", 25.128, -104.487, 8_100, date("2024-04-07 18:17:13"));

      AbsoluteDate noon = noonAfter(LATITUDE, LONGITUDE, launch.shiftedBy(-30 * 3_600));
      AbsoluteDate dusk = sinkingTo(-6, LATITUDE, LONGITUDE, noon);
      add("pas-midi", noon, rocket, 150f, ARRIVAL);
      add("pas-crepuscule", dusk, rocket, 4f, UPWARDS);
      add("pas-nuit", sinkingTo(-30, LATITUDE, LONGITUDE, dusk), rocket, 4f, UPWARDS);
      AbsoluteDate inOrbit = climbingThrough(flight, 390_000);
      add("vol-400km-jour", inOrbitWith(flight, inOrbit, 40), rocket, 100f, ARRIVAL);
      add("vol-400km-aube", inOrbitWith(flight, inOrbit, -14), rocket, 2f, ARRIVAL);
      add("vol-400km-nuit", inOrbitWith(flight, inOrbit, -60), rocket, 100f, ARRIVAL);
    }

    private void above(String name, double lat, double lon, double distanceKm, AbsoluteDate at) {
      shots.add(new Shot(name, at, new Subject.Above(lat, lon, distanceKm)));
      notes.append(
          String.format(
              Locale.ROOT,
              "%-20s %s, Soleil a %.1f deg%n",
              name,
              at.toStringRfc3339(org.orekit.time.TimeScalesFactory.getUTC()),
              sunHeightAt(lat, lon, at)));
    }

    /** The first time after a date the Sun, seen from a place, goes down through a height. */
    private static AbsoluteDate sinkingTo(
        double heightDeg, double lat, double lon, AbsoluteDate from) {
      return sinkingTo(heightDeg, lat, lon, from, 1);
    }

    /** With -1, the last time before the date the Sun was rising through the height. */
    private static AbsoluteDate sinkingTo(
        double heightDeg, double lat, double lon, AbsoluteDate from, int way) {
      double before = sunHeightAt(lat, lon, from);
      for (int minute = 1; minute < 48 * 60; minute++) {
        AbsoluteDate at = from.shiftedBy(way * minute * 60.0);
        double height = sunHeightAt(lat, lon, at);
        if (before > heightDeg && height <= heightDeg) {
          return at;
        }
        before = height;
      }
      throw new IllegalStateException("the Sun never sinks through " + heightDeg);
    }

    private static AbsoluteDate noonAfter(double lat, double lon, AbsoluteDate from) {
      AbsoluteDate best = from;
      for (int minute = 0; minute < 24 * 60; minute += 2) {
        AbsoluteDate at = from.shiftedBy(minute * 60.0);
        if (sunHeightAt(lat, lon, at) > sunHeightAt(lat, lon, best)) {
          best = at;
        }
      }
      return best;
    }

    private static double sunHeightAt(double lat, double lon, AbsoluteDate date) {
      Vector3D sun = CelestialBodyFactory.getSun().getPosition(date, OrekitService.get().gcrf());
      return Math.toDegrees(place(lat, lon).getElevation(sun, OrekitService.get().gcrf(), date));
    }

    private static TopocentricFrame place(double lat, double lon) {
      OneAxisEllipsoid earth =
          new OneAxisEllipsoid(
              Constants.WGS84_EARTH_EQUATORIAL_RADIUS,
              Constants.WGS84_EARTH_FLATTENING,
              OrekitService.get().itrf());
      return new TopocentricFrame(
          earth, new GeodeticPoint(Math.toRadians(lat), Math.toRadians(lon), 0.0), "place");
    }

    private void add(
        String name,
        AbsoluteDate date,
        FollowedObject object,
        float awayFromSunDeg,
        float raisedDeg) {
      Subject subject = new Subject.Flight(object, awayFromSunDeg, raisedDeg);
      shots.add(new Shot(name, date, subject));
      notes.append(
          String.format(
              Locale.ROOT,
              "%-20s %s, Soleil a %.1f deg%n",
              name,
              date.toStringRfc3339(org.orekit.time.TimeScalesFactory.getUTC()),
              sunHeightFrom(object, date)));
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
      values.put("LAUNCH_DATE", LAUNCH);
      context
          .eventBus()
          .publishUiNavigation(
              new EventBus.UiNavigationEvent.CreateMission(MissionType.LEO, values));
    }

    private MissionEntry mission() {
      return context.missionContext().getMissions().iterator().next();
    }

    private void look(String name) {
      for (Geometry part : globe()) {
        if (part.getMaterial().getMaterialDef().getMaterialParam("CloudShadow") != null) {
          part.getMaterial()
              .setFloat("CloudShadow", name.matches("nuages-.*(ombre|gris)") ? 0f : 0.65f);
          part.getMaterial().setFloat("CloudWhite", name.endsWith("-gris") ? 0.44f : 0.88f);
          part.getMaterial()
              .setVector3(
                  "CityLight",
                  name.endsWith("-eteintes") ? new Vector3f() : new Vector3f(1f, 0.74f, 0.42f));
          part.getMaterial().setFloat("CloudOverCities", name.endsWith("-sans-voile") ? 0f : 0.85f);
          part.getMaterial().setFloat("ReliefGain", name.endsWith("-nu") ? 0f : 3f);
          part.getMaterial().setFloat("GlintWidth", name.endsWith("-nu") ? 1e8f : 0.05f);
          part.getMaterial()
              .setFloat(
                  "SunBrightness",
                  name.endsWith("-sans-soleil") ? 0f : LightningAppState.SUN_BRIGHTNESS);
        }
      }
    }

    private void go(Shot to) {
      look(to.name());
      if (to.name().startsWith(WITH_GRID) != gridShown) {
        getStateManager()
            .getState(MeshCalibrationAppState.class)
            .onAction("meshCalibration.toggle", true, 0f);
        gridShown = !gridShown;
      }
      context.clock().pause();
      context.clock().seek(to.date());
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

    private void aim(Shot to) {
      CameraOrientation wanted =
          switch (to.subject()) {
            case Subject.Globe globe when globe.body() == null -> CameraOrientation.defaults();
            case Subject.Globe globe -> aroundTheGlobe(globe);
            case Subject.Above above -> over(above);
            case Subject.Flight flight -> besideTheFlight(flight);
          };
      context.orbitCamera().setOrientation(wanted);
    }

    private CameraOrientation over(Subject.Above above) {
      context
          .focusView()
          .setCameraDistance(
              (float) (above.distanceKm() * 1_000 / RenderContext.SOLAR_METERS_PER_UNIT));
      Vector3D position =
          place(above.latitudeDeg(), above.longitudeDeg())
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
          watchTheEarthArrive();
          if (elapsed() > LOADING_SECONDS && isLoaded()) {
            weigh("application chargee");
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
          aim(shots.get(shot));
          if (elapsed() > AIMING_SECONDS) {
            last = null;
            same = 0;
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
        case SETTLE, ALONE, MEMORY -> {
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

    @Override
    public void postRender() {
      if (done.isDone() || context == null) {
        return;
      }
      switch (phase) {
        case SETTLE -> settle();
        case ALONE -> {
          if (frames < 3) {
            return;
          }
          album.add(shots.get(shot).name() + "-sans-globe", read());
          showTheEarth();
          readyToTime();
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
        case MEMORY -> weighTheTextures();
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
      }
      moving.setLength(0);
      album.add(name, now);
      if (shots.get(shot).subject() instanceof Subject.Flight || !name.startsWith("temoin-")) {
        readTheLight(name, now);
      }
      if ("pas-midi".equals(name) || "vol-400km-jour".equals(name)) {
        enter(Phase.ALONE);
      } else {
        readyToTime();
      }
    }

    private void readyToTime() {
      gui().setCullHint(CullHint.Never);
      if (!TIMES) {
        next();
        return;
      }
      clock.reset();
      enter(Phase.TIME);
    }

    private void next() {
      shot++;
      if (shot < shots.size()) {
        go(shots.get(shot));
        enter(Phase.GO);
        return;
      }
      weigh("apres toutes les vues");
      enter(Phase.MEMORY);
    }

    // -------------------------------------------------------------------------------------------
    // The Earth's textures: how long to read, how much room, how long to send
    // -------------------------------------------------------------------------------------------

    void listenTo(AssetManager assets) {
      assets.addAssetEventListener(
          new AssetEventListener() {
            @Override
            public void assetRequested(AssetKey key) {
              asked.putIfAbsent(key.getName(), System.nanoTime());
            }

            @Override
            public void assetLoaded(AssetKey key) {
              Long from = asked.get(key.getName());
              if (from != null
                  && (key.getName().contains("models/planets/earth/")
                      || key.getName().contains("textures/earth/"))) {
                long now = System.nanoTime();
                synchronized (loading) {
                  loading.append(
                      String.format(
                          Locale.ROOT,
                          "%-62s lu en %.0f ms, fini a %.2f s%n",
                          key.getName(),
                          (now - from) / 1e6,
                          (now - started) / 1e9));
                }
              }
            }

            @Override
            public void assetDependencyNotFound(AssetKey parent, AssetKey missing) {
              loading.append("introuvable : ").append(missing).append('\n');
            }
          });
    }

    private void watchTheEarthArrive() {
      if (!earthSeen && !globe().isEmpty()) {
        earthSeen = true;
        synchronized (loading) {
          loading.append(
              String.format(
                  Locale.ROOT, "Terre posee a %.2f s%n", (System.nanoTime() - started) / 1e9));
        }
      }
    }

    private List<Geometry> globe() {
      return InterfaceProbeApp.all(
          context.getPlanets().get(SolarSystemBody.EARTH).view().nearSpatial(), Geometry.class);
    }

    /** What the surface of the globe is made of: the tables of the air are not. */
    private Map<String, Texture> texturesOfTheGlobe() {
      Map<String, Texture> found = new TreeMap<>();
      for (Geometry part : globe()) {
        for (MatParam value : part.getMaterial().getParams()) {
          if (value instanceof MatParamTexture map && !map.getName().startsWith("Air")) {
            found.put(map.getName(), map.getTextureValue());
          }
        }
      }
      return found;
    }

    @SuppressWarnings("PMD.DoNotCallGarbageCollectionExplicitly")
    private void weigh(String when) {
      System.gc();
      Runtime heap = Runtime.getRuntime();
      long committed =
          ((com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean())
              .getCommittedVirtualMemorySize();
      memory.append(
          String.format(
              Locale.ROOT,
              "%-24s processus %.0f Mo, tas utilise %.0f Mo, libre sur la carte %.0f Mo%n",
              when,
              committed / 1e6,
              (heap.totalMemory() - heap.freeMemory()) / 1e6,
              freeOnTheCard() / 1e3 * 1.024));
    }

    private static int freeOnTheCard() {
      GL11.glFinish();
      return GL11.glGetInteger(FREE_ON_THE_CARD);
    }

    /** Takes the Earth's textures off the card, sends them again, and reads the room each time. */
    private void weighTheTextures() {
      Map<String, Texture> textures = texturesOfTheGlobe();
      if (frames == BETWEEN_STEPS) {
        freeBefore = freeOnTheCard();
        textures
            .values()
            .forEach(map -> getApplication().getRenderer().deleteImage(map.getImage()));
      } else if (frames == 2 * BETWEEN_STEPS) {
        freeWithout = freeOnTheCard();
        textures.forEach(this::send);
      } else if (frames == 3 * BETWEEN_STEPS) {
        int freeAfter = freeOnTheCard();
        memory.append(
            String.format(
                Locale.ROOT,
                "tour %d : %.1f Mo rendus, %.1f Mo repris%n",
                round + 1,
                (freeWithout - freeBefore) * 1.024 / 1e3,
                (freeWithout - freeAfter) * 1.024 / 1e3));
        round++;
        frames = 0;
        if (round == ROUNDS) {
          report();
        }
      }
    }

    private void send(String name, Texture map) {
      Image image = map.getImage();
      GL11.glFinish();
      long from = System.nanoTime();
      try {
        getApplication().getRenderer().setTexture(0, map);
      } catch (TextureUnitException refused) {
        throw new IllegalStateException(refused);
      }
      GL11.glFinish();
      double sent = (System.nanoTime() - from) / 1e6;
      long copy = 0;
      for (ByteBuffer data : image.getData()) {
        copy += data == null ? 0 : data.capacity();
      }
      memory.append(
          String.format(
              Locale.ROOT,
              "  %-12s %s %dx%d, envoi %.0f ms, copie en memoire vive %.1f Mo, texel %d bits%n",
              name,
              image.getFormat(),
              image.getWidth(),
              image.getHeight(),
              sent,
              copy / 1e6,
              bitsOfATexel()));
    }

    /** As the driver keeps it, which is not always as it was sent. */
    private static int bitsOfATexel() {
      int bits = 0;
      for (int part :
          new int[] {
            GL11.GL_TEXTURE_RED_SIZE,
            GL11.GL_TEXTURE_GREEN_SIZE,
            GL11.GL_TEXTURE_BLUE_SIZE,
            GL11.GL_TEXTURE_ALPHA_SIZE
          }) {
        bits += GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, part);
      }
      return bits;
    }

    private void hideTheEarth() {
      for (Geometry part : globe()) {
        if (!hidden.containsKey(part)) {
          hidden.put(part, part.getLocalCullHint());
          part.setCullHint(CullHint.Always);
        }
      }
    }

    private void showTheEarth() {
      hidden.forEach(Spatial::setCullHint);
      hidden.clear();
    }

    /** Set on the geometries once every state has run, or the views would show them again. */
    @Override
    public void render(RenderManager renderManager) {
      if (phase == Phase.ALONE || phase == Phase.MEMORY) {
        hideTheEarth();
      }
    }

    private void report() {
      done.complete(
          "GPU "
              + GL11.glGetString(GL11.GL_RENDERER)
              + ", "
              + WIDTH
              + "x"
              + HEIGHT
              + ", 4 echantillons, mediane de "
              + TIMED
              + " images\n\n"
              + GpuClock.header()
              + times
              + "\nLumiere du globe (niveaux sur 255, luminance puis rouge, vert, bleu)\n"
              + light
              + "\nChargement de la Terre\n"
              + loading
              + "\nMemoire\n"
              + memory
              + "\nNotes\n"
              + notes
              + "\n");
    }

    // -------------------------------------------------------------------------------------------
    // Reading
    // -------------------------------------------------------------------------------------------

    /** The levels of the pixels the globe covers, worked out from the camera and not the image. */
    private void readTheLight(String name, BufferedImage image) {
      Camera camera = context.nearCamera();
      Vector3f centre =
          context
              .getPlanets()
              .get(SolarSystemBody.EARTH)
              .view()
              .nearSpatial()
              .getWorldTranslation()
              .subtract(camera.getLocation());
      double distance = centre.length();
      double radius =
          PlanetRadius.radiusFor(SolarSystemBody.EARTH) / RenderContext.PLANET_METERS_PER_UNIT;
      double edge = Math.cos(0.995 * Math.asin(Math.min(1, radius / distance)));
      Vector3f towards = centre.normalize();
      float high = camera.getFrustumTop() / camera.getFrustumNear();
      float wide = camera.getFrustumRight() / camera.getFrustumNear();
      int[][] counts = new int[4][256];
      int pixels = 0;
      for (int y = 0; y < HEIGHT; y++) {
        for (int x = 0; x < WIDTH; x++) {
          Vector3f sight =
              camera
                  .getDirection()
                  .add(camera.getLeft().mult(-wide * (2f * (x + 0.5f) / WIDTH - 1)))
                  .addLocal(camera.getUp().mult(high * (1 - 2f * (y + 0.5f) / HEIGHT)))
                  .normalizeLocal();
          if (sight.dot(towards) > edge) {
            int rgb = image.getRGB(x, y);
            int red = rgb >> 16 & 0xFF;
            int green = rgb >> 8 & 0xFF;
            int blue = rgb & 0xFF;
            counts[0][(int) Math.round(0.2126 * red + 0.7152 * green + 0.0722 * blue)]++;
            counts[1][red]++;
            counts[2][green]++;
            counts[3][blue]++;
            pixels++;
          }
        }
      }
      light.append(
          String.format(
              Locale.ROOT,
              "%-20s %6d px, camera a %6.0f km, mediane %3d (%3d %3d %3d), 1 %% %3d, 99 %% %3d%n",
              name,
              pixels,
              distance * RenderContext.PLANET_METERS_PER_UNIT / 1_000,
              level(counts[0], pixels, 0.5),
              level(counts[1], pixels, 0.5),
              level(counts[2], pixels, 0.5),
              level(counts[3], pixels, 0.5),
              level(counts[0], pixels, 0.01),
              level(counts[0], pixels, 0.99)));
    }

    private static int level(int[] counts, int pixels, double part) {
      long seen = 0;
      for (int value = 0; value < counts.length; value++) {
        seen += counts[value];
        if (seen >= part * pixels) {
          return value;
        }
      }
      return counts.length - 1;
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
