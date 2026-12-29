package com.smousseur.orbitlab.states.camera;

import com.jme3.app.SimpleApplication;
import com.jme3.light.AmbientLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.app.view.ViewMode;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.HoverConfig;
import com.smousseur.orbitlab.engine.OrbitCameraConfig;
import com.smousseur.orbitlab.engine.scene.mesh.EllipsoidGlobe;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryPolyline;
import com.smousseur.orbitlab.states.mission.MissionTrajectoryRenderer;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.orekit.time.AbsoluteDate;

/**
 * Probe: a mission's trace drawn over the globe, seen from a satellite. The production globe, the
 * production ribbon and the production near plane are rendered off screen, and each image is
 * compared with one whose near plane stands far enough for its depth to be exact.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class RibbonOverGlobeProbeTest {

  private static final int WIDTH = 1280;
  private static final int HEIGHT = 720;
  private static final double EARTH_RADIUS_KM = 6_378.137;
  private static final double MU_KM = 398_600.4418;
  private static final AbsoluteDate T0 = AbsoluteDate.J2000_EPOCH;
  private static final Path OUT = Path.of("build", "ribbon-over-globe");

  /**
   * One view: where the satellite is, how far the camera stands from it, and where the camera looks
   * from, turned about the vertical.
   */
  private record View(
      String name, double satelliteRadiusKm, float cameraKm, float nearKm, float exactNearKm) {}

  private record Trace(String name, double altitudeKm, double inclinationDeg) {}

  @Test
  void ribbonsOverTheGlobe() throws Exception {
    Files.createDirectories(OUT);
    Probe probe = new Probe(System.getProperty("orbitlab.probe.set", "current"));
    var settings = new AppSettings(true);
    settings.setResolution(WIDTH, HEIGHT);
    probe.setSettings(settings);
    probe.setShowSettings(false);
    probe.start(JmeContext.Type.OffscreenSurface);
    String report;
    try {
      report = probe.result.get(180, TimeUnit.SECONDS);
    } finally {
      probe.stop(!probe.result.isCompletedExceptionally());
    }
    Files.writeString(OUT.resolve("report-" + probe.set + ".txt"), report, StandardCharsets.UTF_8);
    System.out.print(report);
  }

  private static final class Probe extends SimpleApplication {
    private final String set;
    private final CompletableFuture<String> result = new CompletableFuture<>();

    @SuppressWarnings("PMD.AvoidStringBufferField")
    private final StringBuilder report = new StringBuilder();

    private final List<Runnable> steps = new ArrayList<>();
    private final Node nearFrame = new Node("nearFrame");
    private final Node orbits = new Node("orbits");
    private FrameBuffer frameBuffer;
    private Geometry satellite;
    private int step;
    private int frame;
    private BufferedImage exact;
    private boolean hideTraces;
    private int bareSatellite;

    Probe(String set) {
      this.set = set;
    }

    @Override
    public void handleError(String message, Throwable error) {
      result.completeExceptionally(new IllegalStateException(message, error));
    }

    @Override
    public void simpleInitApp() {
      setDisplayFps(false);
      setDisplayStatView(false);
      flyCam.setEnabled(false);
      OrekitService.get().initialize();
      try {
        AssetFactory.init(assetManager);
      } catch (OrbitlabException alreadyInitialized) {
        // A previous probe of this JVM initialized it.
      }
      frameBuffer = new FrameBuffer(WIDTH, HEIGHT, 1);
      frameBuffer.setDepthTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.Depth24));
      frameBuffer.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.RGBA8));
      viewPort.setBackgroundColor(ColorRGBA.Black);
      viewPort.setOutputFrameBuffer(frameBuffer);

      Geometry globe = new Geometry("globe", EllipsoidGlobe.earth().toMesh());
      Material red = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
      red.setBoolean("UseMaterialColors", true);
      red.setColor("Ambient", ColorRGBA.Red);
      red.setColor("Diffuse", ColorRGBA.Red);
      globe.setMaterial(red);
      AssetFactory.get().applyLambert(globe, 0.3f);
      globe.getMaterial().setColor("Ambient", ColorRGBA.Red);
      globe.setLocalScale((float) EARTH_RADIUS_KM);
      // The mesh has its pole on +Z, the world on +Y.
      globe.setLocalRotation(new Quaternion().fromAngleAxis(-FastMath.HALF_PI, Vector3f.UNIT_X));
      nearFrame.attachChild(globe);
      nearFrame.attachChild(orbits);
      rootNode.attachChild(nearFrame);
      AmbientLight light = new AmbientLight(ColorRGBA.White);
      rootNode.addLight(light);
      rootNode.addLight(
          new com.jme3.light.DirectionalLight(
              new Vector3f(-1f, -0.3f, 0.2f).normalizeLocal(), ColorRGBA.White));

      satellite = new Geometry("satellite", new Box(0.0015f, 0.0015f, 0.0015f));
      satellite.setMaterial(AssetFactory.get().material(ColorRGBA.Green));
      rootNode.attachChild(satellite);

      List<View> views =
          List.of(
              satelliteView("GEO, 40 m from the satellite", 42_164.0, 0.040f),
              satelliteView("GPS, 40 m from the satellite", 26_560.0, 0.040f),
              satelliteView("1500 km, 40 m from the satellite", 7_878.0, 0.040f),
              satelliteView("GEO, 2 km from the satellite", 42_164.0, 2.0f),
              new View(
                  "500 km, 350 m from a launcher",
                  6_878.0,
                  0.350f,
                  NearCameraSyncAppState.nearPlane(ViewMode.SPACECRAFT, 0.350f),
                  20f),
              new View(
                  "Earth view, 20 000 km from its centre",
                  0.0,
                  20_000f,
                  NearCameraSyncAppState.nearPlane(ViewMode.PLANET, 20_000f),
                  500f),
              new View(
                  "Earth view, 400 000 km from its centre",
                  0.0,
                  400_000f,
                  NearCameraSyncAppState.nearPlane(ViewMode.PLANET, 400_000f),
                  300_000f));
      List<Trace> traces =
          List.of(
              new Trace("400 km i=0", 400, 0),
              new Trace("400 km i=51.6", 400, 51.6),
              new Trace("400 km i=98", 400, 98),
              new Trace("200 km i=28.5", 200, 28.5),
              new Trace("1200 km i=60", 1_200, 60),
              new Trace("12000 km i=30", 12_000, 30));
      report.append(
          String.format(
              Locale.ROOT,
              "set %s%n%-38s %-16s %9s %10s %8s %8s %8s%n",
              set,
              "view",
              "trace",
              "near m",
              "step km",
              "seen",
              "lost",
              "wrong"));
      for (View view : views) {
        for (Trace trace : traces) {
          if (view.satelliteRadiusKm() > 0
              && view.satelliteRadiusKm() < EARTH_RADIUS_KM + trace.altitudeKm()) {
            continue;
          }
          add(view, trace);
        }
      }
    }

    private static View satelliteView(String name, double radiusKm, float cameraKm) {
      return new View(
          name,
          radiusKm,
          cameraKm,
          NearCameraSyncAppState.nearPlaneToASatellite(cameraKm),
          (float) ((radiusKm - EARTH_RADIUS_KM) * 0.1));
    }

    private void add(View view, Trace trace) {
      steps.add(() -> show(view, trace, view.exactNearKm(), false));
      steps.add(() -> exact = read());
      steps.add(
          () -> {
            hideTraces = true;
            show(view, trace, view.nearKm(), true);
            hideTraces = false;
          });
      steps.add(() -> bareSatellite = satellitePixels(read()));
      steps.add(() -> show(view, trace, view.nearKm(), true));
      steps.add(() -> compare(view, trace, read()));
    }

    private void show(View view, Trace trace, float near, boolean production) {
      Vector3f at = new Vector3f((float) view.satelliteRadiusKm(), 0f, 0f);
      nearFrame.setLocalTranslation(at.negate());
      // A little off the line to the centre, as a camera held by hand is.
      Vector3f back = new Vector3f(1f, 0.03f, 0.05f).normalizeLocal().multLocal(view.cameraKm());
      cam.setLocation(back);
      cam.lookAt(at.negate(), Vector3f.UNIT_Y);
      float fov =
          FarFrustum.of(
                  OrbitCameraConfig.defaultForSystemRadius(10_000f),
                  view.cameraKm() / 1e6f,
                  50_000f)
              .fovDegrees();
      cam.setFrustumPerspective(
          Math.max(fov, fovHolding(view)),
          (float) WIDTH / HEIGHT,
          near,
          NearCameraSyncAppState.FAR_MIN);
      satellite.setCullHint(
          production && view.satelliteRadiusKm() > 0
              ? com.jme3.scene.Spatial.CullHint.Never
              : com.jme3.scene.Spatial.CullHint.Always);

      orbits.detachAllChildren();
      MissionTrajectoryRenderer renderer =
          new MissionTrajectoryRenderer("probe", ColorRGBA.Blue, HoverConfig.defaults());
      renderer.initialize(orbits);
      TrajectoryPolyline trail = trail(trace);
      Vector3D tip = trail.positionAt(trail.size() - 1, SolarSystemBody.EARTH);
      renderer.update(
          trail,
          trail.size() - 1,
          tip,
          tip,
          Vector3D.ZERO,
          0.0,
          RenderContext.planet(SolarSystemBody.EARTH),
          trail.timeAt(trail.size() - 1));
      if (!production) {
        // The image compared with owes nothing to the shader's own sum: depth test alone.
        for (com.jme3.scene.Spatial drawn : orbits.getChildren()) {
          Material material = ((Geometry) drawn).getMaterial();
          if (material.getParam("GlobeRadius") != null) {
            material.clearParam("GlobeRadius");
          }
        }
      }
      orbits.setCullHint(
          hideTraces
              ? com.jme3.scene.Spatial.CullHint.Always
              : com.jme3.scene.Spatial.CullHint.Inherit);
    }

    private static int satellitePixels(BufferedImage image) {
      int count = 0;
      for (int y = 0; y < HEIGHT; y++) {
        for (int x = 0; x < WIDTH; x++) {
          count += (image.getRGB(x, y) >> 8 & 0xff) > 128 ? 1 : 0;
        }
      }
      return count;
    }

    /** Wide enough to hold the globe and what turns low about it. */
    private static float fovHolding(View view) {
      double distance = Math.max(view.satelliteRadiusKm(), view.cameraKm());
      return (float) (2.0 * Math.toDegrees(Math.atan(Math.min(1.0, 8_000.0 / distance))));
    }

    private void compare(View view, Trace trace, BufferedImage drawn) {
      int seen = 0;
      int lost = 0;
      int wrong = 0;
      int hiddenBySatellite = 0;
      for (int y = 0; y < HEIGHT; y++) {
        for (int x = 0; x < WIDTH; x++) {
          int now = drawn.getRGB(x, y);
          if ((now >> 8 & 0xff) > 128) {
            hiddenBySatellite++;
            continue;
          }
          boolean expected = isTrace(exact.getRGB(x, y));
          boolean found = isTrace(now);
          seen += expected ? 1 : 0;
          lost += expected && !found ? 1 : 0;
          wrong += found && !expected ? 1 : 0;
        }
      }
      double globe = Math.max(view.satelliteRadiusKm(), view.cameraKm()) - EARTH_RADIUS_KM;
      report.append(
          String.format(
              Locale.ROOT,
              "%-38s %-16s %9.0f %10.3f %8d %7.2f%% %7.2f%%   over the satellite %d of %d px%n",
              view.name(),
              trace.name(),
              view.nearKm() * 1000f,
              Math.pow(2, -24) * globe * globe / view.nearKm(),
              seen,
              100.0 * lost / Math.max(1, seen),
              100.0 * wrong / Math.max(1, seen),
              bareSatellite - hiddenBySatellite,
              bareSatellite));
      write(exact, view, trace, "exact");
      write(drawn, view, trace, set);
    }

    private static boolean isTrace(int rgb) {
      return (rgb & 0xff) > 90;
    }

    private static void write(BufferedImage image, View view, Trace trace, String suffix) {
      String name = (view.name() + " " + trace.name()).replaceAll("[^A-Za-z0-9]+", "-");
      try {
        ImageIO.write(image, "png", OUT.resolve(name + "-" + suffix + ".png").toFile());
      } catch (java.io.IOException e) {
        throw new java.io.UncheckedIOException(e);
      }
    }

    private static TrajectoryPolyline trail(Trace trace) {
      double radius = EARTH_RADIUS_KM + trace.altitudeKm();
      double rate = Math.sqrt(MU_KM / (radius * radius * radius));
      double inclination = Math.toRadians(trace.inclinationDeg());
      List<MissionEphemerisPoint> points = new ArrayList<>();
      int turns = 6;
      int perTurn = 360;
      for (int i = 0; i <= turns * perTurn; i++) {
        double angle = 2.0 * Math.PI * i / perTurn;
        double node = Math.toRadians(-0.35 * i / perTurn);
        double u = Math.cos(angle);
        double v = Math.sin(angle) * Math.cos(inclination);
        Vector3D position =
            new Vector3D(
                    u * Math.cos(node) - v * Math.sin(node),
                    u * Math.sin(node) + v * Math.cos(node),
                    Math.sin(angle) * Math.sin(inclination))
                .scalarMultiply(radius * 1000.0);
        points.add(
            new MissionEphemerisPoint(
                T0.shiftedBy(angle / rate),
                position,
                new Vector3D(0, 7_500, 0),
                "Phase " + i / 170,
                i / 170 % 2 == 0,
                1_000.0,
                trace.altitudeKm() * 1000.0,
                TrajectoryArc.earth()));
      }
      return new MissionEphemeris(points).displayTrail();
    }

    private BufferedImage read() {
      ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
      renderer.readFrameBufferWithFormat(frameBuffer, pixels, Image.Format.RGBA8);
      BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
      for (int y = 0; y < HEIGHT; y++) {
        for (int x = 0; x < WIDTH; x++) {
          int i = (y * WIDTH + x) * 4;
          image.setRGB(
              x,
              HEIGHT - 1 - y,
              (pixels.get(i) & 0xff) << 16
                  | (pixels.get(i + 1) & 0xff) << 8
                  | pixels.get(i + 2) & 0xff);
        }
      }
      return image;
    }

    @Override
    public void simpleUpdate(float tpf) {
      if (step >= steps.size()) {
        return;
      }
      if (frame < 2) {
        frame++;
        return;
      }
      frame = 0;
      steps.get(step++).run();
      if (step == steps.size()) {
        result.complete(report.toString());
      }
    }
  }
}
