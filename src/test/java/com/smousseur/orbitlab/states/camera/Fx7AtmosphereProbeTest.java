package com.smousseur.orbitlab.states.camera;

import com.jme3.app.SimpleApplication;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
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
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.view.ViewMode;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.OrbitCameraConfig;
import com.smousseur.orbitlab.engine.scene.GlobeSubstitution;
import com.smousseur.orbitlab.engine.scene.spacecraft.LauncherAssets;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.states.fx.PostFxAppState;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** Throwaway probe (FX-7): what a sky computed per pixel looks like and costs on the real GPU. */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Fx7AtmosphereProbeTest {

  private static final String SET = System.getProperty("orbitlab.probe.set", "current");
  private static final int WIDTH = "grand".equals(SET) ? 1856 : 1280;
  private static final int HEIGHT = "grand".equals(SET) ? 1044 : 720;
  private static final float RG = 6_378.137f;
  private static final float RT = 6_478.137f;
  private static final float STRETCH = 1f / (1f - 1f / 298.257223563f) - 1f;
  private static final float ROCKET_KM = (float) (Launchers.FALCON_HEAVY.heightMeters() / 1000.0);
  private static final int SETTLE = 30;
  private static final int TIMED = 150;
  private static final int RING = 8;
  private static final Path OUT =
      Path.of("probe-images", "current".equals(SET) ? "fx7" : "fx7-" + SET);

  /** Camera against a rocket ({@code altitudeKm >= 0}) or against the whole Earth. */
  private record View(
      String name, float altitudeKm, float elevationDeg, float sunDeg, float sunAzimuthDeg) {}

  private record Variant(String name, int steps, int lightSteps, boolean tables) {}

  private static final Variant BEFORE = new Variant("avant", 0, 0, false);

  private static final List<Variant> VARIANTS =
      "teinte".equals(SET)
          ? List.of(
              BEFORE,
              new Variant("adapte", 16, 0, true),
              new Variant("adapte-teinte", 16, 0, true),
              new Variant("T128", 128, 0, true))
          : "expo".equals(SET)
              ? List.of(
                  BEFORE,
                  new Variant("fixe1", 16, 0, true),
                  new Variant("fixe3", 16, 0, true),
                  new Variant("adapte", 16, 0, true),
                  new Variant("T128", 128, 0, true))
              : !"current".equals(SET)
                  ? List.of(
                      BEFORE, new Variant("T16", 16, 0, true), new Variant("T128", 128, 0, true))
                  : List.of(
                      BEFORE,
                      new Variant("T8", 8, 0, true),
                      new Variant("T16", 16, 0, true),
                      new Variant("T32", 32, 0, true),
                      new Variant("T128", 128, 0, true),
                      new Variant("S16x8", 16, 8, false));

  private static final float ARRIVAL = Float.NaN;

  private static final List<View> VIEWS =
      "teinte".equals(SET)
          ? List.of(
              new View("soleil20", 0f, -3.5f, 20f, 140f),
              new View("soleil5", 0f, -3.5f, 5f, 140f),
              new View("soleil1", 0f, -3.5f, 1f, 140f),
              new View("30km-soleil1", 30f, ARRIVAL, 1f, 140f))
          : "globe".equals(SET)
              ? List.of(
                  new View("croissant-a", -25_000f, 0f, -40f, 30f),
                  new View("jour-a", -25_000f, 0f, 60f, 30f),
                  new View("croissant-b", -25_000f, 0f, -40f, 30f),
                  new View("quartier", -25_000f, 0f, 0f, 30f),
                  new View("jour-b", -25_000f, 0f, 60f, 30f),
                  new View("nuit", -25_000f, 0f, -89f, 30f))
              : List.of(
                  new View("sol-midi", 0f, ARRIVAL, 50f, 150f),
                  new View("sol-midi-ciel", 0f, -3.5f, 50f, 150f),
                  new View("sol-couchant", 0f, -3.5f, 3f, 4f),
                  new View("sol-crepuscule", 0f, -3.5f, -6f, 4f),
                  new View("sol-nuit", 0f, -3.5f, -30f, 4f),
                  new View("5km-plein-ciel", 5f, -60f, 40f, 90f),
                  new View("10km", 10f, ARRIVAL, 40f, 100f),
                  new View("50km", 50f, ARRIVAL, 40f, 100f),
                  new View("100km", 100f, ARRIVAL, 40f, 100f),
                  new View("400km", 400f, ARRIVAL, 40f, 100f),
                  new View("400km-aube", 400f, ARRIVAL, -14f, 2f),
                  new View("globe-jour", -25_000f, 0f, 60f, 30f),
                  new View("globe-croissant", -25_000f, 0f, -40f, 30f));

  @Test
  void theSky() throws Exception {
    Files.createDirectories(OUT);
    Probe probe = new Probe();
    var settings = new AppSettings(true);
    settings.setResolution(WIDTH, HEIGHT);
    settings.setSamples(4);
    settings.setFrameRate(-1);
    settings.setVSync(false);
    probe.setSettings(settings);
    probe.setShowSettings(false);
    probe.start(JmeContext.Type.OffscreenSurface);
    String report = probe.result.get(500, TimeUnit.SECONDS);
    Files.writeString(OUT.resolve("rapport.txt"), report, StandardCharsets.UTF_8);
    System.out.print(report);
  }

  private static final class Probe extends SimpleApplication {
    private final CompletableFuture<String> result = new CompletableFuture<>();
    private final float[][][] millis = new float[VIEWS.size() * VARIANTS.size()][2][TIMED];
    private final BufferedImage[] images = new BufferedImage[VIEWS.size() * VARIANTS.size()];
    private final Node pole = new Node("pole");
    private Camera skyCam;
    private Camera nearCam;
    private Spatial rocket;
    private Geometry globe;
    private Geometry sky;
    private Material plainGlobe;
    private DirectionalLight sun;
    private Texture2D transmittance;
    private Texture2D multi;
    private double tablesMs;
    private Timer timer;
    private int frame;
    private int capture = -1;

    @Override
    public void handleError(String message, Throwable error) {
      result.completeExceptionally(new IllegalStateException(message, error));
      stop();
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
      renderer.setDefaultAnisotropicFilter(8);
      long start = System.nanoTime();
      Tables tables = new Tables();
      transmittance = tables.transmittance();
      multi = tables.multiple();
      tablesMs = (System.nanoTime() - start) / 1e6;

      ApplicationContext context = new ApplicationContext(null, rootNode, guiNode);
      var graph = context.sceneGraph();
      viewPort.detachScene(rootNode);
      viewPort.attachScene(graph.getFarRoot());
      skyCam = cam.clone();
      ViewPort skyView = renderManager.createPreView("SkyView", skyCam);
      skyView.setClearFlags(true, true, true);
      skyView.attachScene(graph.getSkyRoot());
      viewPort.setClearFlags(false, true, true);
      nearCam = cam.clone();
      ViewPort nearView = renderManager.createPostView("NearView", nearCam);
      nearView.setClearFlags(false, true, false);
      nearView.attachScene(graph.getNearRoot());
      stateManager.attach(new PostFxAppState(context, nearView, skyView, viewPort));
      graph
          .getSkyRoot()
          .attachChild(
              AssetFactory.get()
                  .createSkybox(
                      "skybox/left.png",
                      "skybox/right.png",
                      "skybox/front.png",
                      "skybox/back.png",
                      "skybox/top.png",
                      "skybox/bottom.png"));

      Spatial earth = AssetFactory.get().loadModel("models/planets/earth/earth.gltf", 2f * RG);
      GlobeSubstitution.apply(SolarSystemBody.EARTH, earth);
      AssetFactory.get().applyLambert(earth, 0.3f);
      globe = geometries(earth).getFirst();
      plainGlobe = globe.getMaterial();
      pole.attachChild(earth);
      graph.nearFrame().attachChild(pole);

      rocket =
          AssetFactory.get()
              .loadModel(LauncherAssets.modelPath(Launchers.FALCON_HEAVY.id()), ROCKET_KM);
      AssetFactory.get().applyLambert(rocket, 0.3f);
      graph.getNearRoot().attachChild(rocket);

      Mesh quad = new Mesh();
      quad.setBuffer(VertexBuffer.Type.Position, 3, new float[] {-1, -1, 0, 3, -1, 0, -1, 3, 0});
      quad.setBuffer(VertexBuffer.Type.Index, 3, new short[] {0, 1, 2});
      quad.updateBound();
      sky = new Geometry("atmosphere", quad);
      sky.setQueueBucket(RenderQueue.Bucket.Sky);
      sky.setCullHint(Spatial.CullHint.Never);
      graph.getNearRoot().attachChild(sky);

      rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.3f)));
      sun = new DirectionalLight(Vector3f.UNIT_X, ColorRGBA.White.mult(1.2f));
      rootNode.addLight(sun);

      timer = new Timer(renderManager, nearView);
      setAppProfiler(timer);
    }

    @Override
    public void simpleUpdate(float tpf) {
      int perShot = SETTLE + TIMED;
      int shot = frame / perShot;
      int inShot = frame % perShot;
      frame++;
      capture = -1;
      if (shot >= millis.length) {
        timer.label(null, -1);
        if (frame > millis.length * perShot + 2 * RING) {
          result.complete(report());
          stop();
        }
        return;
      }
      if (inShot == 0) {
        stage(VIEWS.get(shot / VARIANTS.size()), VARIANTS.get(shot % VARIANTS.size()));
      }
      timer.label(millis[shot], inShot - SETTLE);
      if (inShot == perShot - 1) {
        capture = shot;
      }
    }

    private void stage(View view, Variant variant) {
      boolean planet = view.altitudeKm() < 0f;
      float latitude = 28.6f * FastMath.DEG_TO_RAD;
      float longitude = 80.6f * FastMath.DEG_TO_RAD;
      Vector3f up =
          new Vector3f(
              FastMath.cos(latitude) * FastMath.cos(longitude),
              FastMath.sin(latitude),
              FastMath.cos(latitude) * FastMath.sin(longitude));
      Vector3f east = Vector3f.UNIT_Y.cross(up).normalizeLocal();
      Vector3f north = up.cross(east).normalizeLocal();
      Vector3f centre;
      Vector3f back;
      float distance;
      if (planet) {
        centre = new Vector3f();
        distance = -view.altitudeKm();
        back = up.clone();
      } else {
        // The geodetic height, by the same stretch along the pole as the shader's.
        Vector3f s = up.add(0f, up.y * STRETCH, 0f);
        float radius = (RG + view.altitudeKm() + 0.5f * ROCKET_KM) / s.length();
        centre = up.mult(-radius);
        distance = 0.350f;
        float dip = FastMath.acos(RG / (RG + view.altitudeKm()));
        float elevation =
            Float.isNaN(view.elevationDeg())
                ? dip + 5f * FastMath.DEG_TO_RAD
                : view.elevationDeg() * FastMath.DEG_TO_RAD;
        back = north.mult(-FastMath.cos(elevation)).add(up.mult(FastMath.sin(elevation)));
      }
      float azimuth = view.sunAzimuthDeg() * FastMath.DEG_TO_RAD;
      float height = view.sunDeg() * FastMath.DEG_TO_RAD;
      Vector3f sunDir =
          north
              .mult(FastMath.cos(azimuth) * FastMath.cos(height))
              .add(east.mult(FastMath.sin(azimuth) * FastMath.cos(height)))
              .add(up.mult(FastMath.sin(height)))
              .normalizeLocal();
      sun.setDirection(sunDir.negate());

      nearCam.setLocation(back.mult(distance));
      nearCam.lookAt(Vector3f.ZERO, up);
      if (planet) {
        nearCam.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
      }
      float fov =
          FarFrustum.of(OrbitCameraConfig.defaultForSystemRadius(20_000f), distance / 1e6f, 50_000f)
              .fovDegrees();
      float near =
          planet
              ? NearCameraSyncAppState.nearPlane(ViewMode.PLANET, distance)
              : NearCameraSyncAppState.nearPlaneOverTheGround(
                  NearCameraSyncAppState.nearPlane(ViewMode.SPACECRAFT, distance),
                  Math.max(0.01, view.altitudeKm() + 0.5 * ROCKET_KM + back.dot(up) * distance));
      nearCam.setFrustumPerspective(
          fov, (float) WIDTH / HEIGHT, near, NearCameraSyncAppState.FAR_MIN);
      cam.setRotation(nearCam.getRotation());
      skyCam.setLocation(Vector3f.ZERO);
      skyCam.setRotation(nearCam.getRotation());
      skyCam.setFrustumPerspective(fov, (float) WIDTH / HEIGHT, 1f, 100f);

      pole.getParent().setLocalTranslation(centre);
      rocket.setCullHint(planet ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
      rocket.setLocalRotation(new Quaternion().fromAxes(east, up, east.cross(up)));
      ColorRGBA tint =
          variant.name().endsWith("teinte")
              ? Tables.sunColour(Math.max(0.05f, view.altitudeKm()), view.sunDeg())
              : ColorRGBA.White;
      for (Geometry part : geometries(rocket)) {
        ColorRGBA own = part.getUserData("own");
        if (own == null) {
          own = ((ColorRGBA) part.getMaterial().getParamValue("Diffuse")).clone();
          part.setUserData("own", own);
        }
        part.getMaterial().setColor("Diffuse", own.mult(tint));
        part.getMaterial().setVector3("OccluderPosition", centre);
        part.getMaterial().setFloat("OccluderRadius", RG);
        part.getMaterial().setVector3("SunDirection", sunDir);
        part.getMaterial().setFloat("SunApparentRadius", 0.00465f);
      }

      boolean before = variant == BEFORE;
      sky.setCullHint(before ? Spatial.CullHint.Always : Spatial.CullHint.Never);
      if (before) {
        globe.setMaterial(plainGlobe);
        return;
      }
      Material skyMaterial = new Material(assetManager, "probe/fx7/Sky.j3md");
      feed(skyMaterial, view, variant, centre, sunDir);
      skyMaterial.setFloat("StarVeil", 14f);
      RenderState state = skyMaterial.getAdditionalRenderState();
      state.setBlendMode(RenderState.BlendMode.PremultAlpha);
      state.setDepthWrite(false);
      state.setFaceCullMode(RenderState.FaceCullMode.Off);
      sky.setMaterial(skyMaterial);
      Material ground = new Material(assetManager, "probe/fx7/Globe.j3md");
      ground.setBoolean("UseMaterialColors", true);
      ground.setColor("Ambient", (ColorRGBA) plainGlobe.getParamValue("Ambient"));
      ground.setColor("Diffuse", (ColorRGBA) plainGlobe.getParamValue("Diffuse"));
      ground.setFloat("FallOffFactor", 0.3f);
      ground.setTexture("DiffuseMap", (Texture) plainGlobe.getParamValue("DiffuseMap"));
      feed(ground, view, variant, centre, sunDir);
      globe.setMaterial(ground);
    }

    private static float exposure(View view, Variant variant) {
      return switch (variant.name()) {
        case "fixe1" -> 1f;
        case "fixe3" -> 3f;
        case "adapte", "adapte-teinte" -> {
          // From where the camera is and how high the Sun stands there, nothing remembered: the
          // same date gives the same image, forwards, backwards and paused.
          float altitude = Math.abs(view.altitudeKm());
          float dusk = FastMath.clamp((5f - view.sunDeg()) / 3.2f, 0f, 4f);
          float ground = FastMath.log(2.5f) + dusk;
          yield FastMath.exp(ground * FastMath.exp(-altitude / 25f));
        }
        default -> 2f;
      };
    }

    private void feed(
        Material material, View view, Variant variant, Vector3f centre, Vector3f sunDir) {
      material.setVector3("PlanetCentre", centre);
      material.setVector3("Pole", Vector3f.UNIT_Y);
      material.setFloat("Stretch", STRETCH);
      material.setVector3("SunDir", sunDir);
      // The globe is lit 1.2 per unit of albedo where physics has E / pi.
      material.setFloat("SunLight", 1.2f * FastMath.PI);
      material.setFloat("Exposure", exposure(view, variant));
      material.setInt("Steps", variant.steps());
      if (variant.tables()) {
        material.setTexture("TransmittanceLut", transmittance);
        material.setTexture("MultiLut", multi);
      } else {
        material.setInt("LightSteps", variant.lightSteps());
      }
    }

    @Override
    public void simpleRender(RenderManager rm) {
      if (capture >= 0) {
        images[capture] = read(rm.getRenderer());
        String name =
            VIEWS.get(capture / VARIANTS.size()).name()
                + "-"
                + VARIANTS.get(capture % VARIANTS.size()).name();
        try {
          ImageIO.write(images[capture], "png", OUT.resolve(name + ".png").toFile());
        } catch (java.io.IOException e) {
          throw new java.io.UncheckedIOException(e);
        }
      }
    }

    private String report() {
      StringBuilder text = new StringBuilder();
      text.append(
          String.format(
              Locale.ROOT,
              "GPU %s, %dx%d, 4 echantillons ; tables calculees en %.0f ms%n%-18s %-7s %9s %9s %9s"
                  + " %12s %12s%n",
              org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER),
              WIDTH,
              HEIGHT,
              tablesMs,
              "vue",
              "calcul",
              "opaque",
              "ciel",
              "ajout ms",
              "ecart moyen",
              "ecart max"));
      int reference = VARIANTS.stream().map(Variant::name).toList().indexOf("T128");
      for (int v = 0; v < VIEWS.size(); v++) {
        double base = median(millis[v * VARIANTS.size()][0]);
        for (int k = 0; k < VARIANTS.size(); k++) {
          int shot = v * VARIANTS.size() + k;
          double opaque = median(millis[shot][0]);
          double skyMs = k == 0 ? 0.0 : median(millis[shot][1]);
          double[] gap = gap(images[shot], images[v * VARIANTS.size() + reference]);
          text.append(
              String.format(
                  Locale.ROOT,
                  "%-18s %-7s %9.3f %9.3f %9.3f %12.2f %12.0f%n",
                  VIEWS.get(v).name(),
                  VARIANTS.get(k).name(),
                  opaque,
                  skyMs,
                  opaque - base + skyMs,
                  gap[0],
                  gap[1]));
        }
      }
      return text.toString();
    }

    private static double median(float[] values) {
      float[] sorted = values.clone();
      Arrays.sort(sorted);
      return 0.5 * (sorted[TIMED / 2 - 1] + sorted[TIMED / 2]);
    }

    private static double[] gap(BufferedImage a, BufferedImage b) {
      double sum = 0;
      int max = 0;
      for (int y = 0; y < HEIGHT; y++) {
        for (int x = 0; x < WIDTH; x++) {
          int p = a.getRGB(x, y);
          int q = b.getRGB(x, y);
          for (int shift = 0; shift <= 16; shift += 8) {
            int d = Math.abs((p >> shift & 0xff) - (q >> shift & 0xff));
            sum += d;
            max = Math.max(max, d);
          }
        }
      }
      return new double[] {sum / (3.0 * WIDTH * HEIGHT), max};
    }

    private static List<Geometry> geometries(Spatial spatial) {
      List<Geometry> found = new ArrayList<>();
      spatial.depthFirstTraversal(
          new SceneGraphVisitorAdapter() {
            @Override
            public void visit(Geometry geometry) {
              found.add(geometry);
            }
          });
      return found;
    }

    private static BufferedImage read(Renderer renderer) {
      ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
      renderer.readFrameBuffer(null, pixels);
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
  }

  /**
   * Times the near view's opaque and sky buckets, each by its own query, read some frames later.
   */
  private static final class Timer implements AppProfiler {
    private final RenderManager renderManager;
    private final ViewPort view;
    private final float[][][] pending = new float[RING][][];
    private final int[] pendingIndex = new int[RING];
    private final boolean[][] asked = new boolean[RING][2];
    private int[][] queries;
    private float[][] target;
    private int index = -1;
    private int frame;
    private boolean open;

    Timer(RenderManager renderManager, ViewPort view) {
      this.renderManager = renderManager;
      this.view = view;
    }

    @SuppressWarnings("PMD.ArrayIsStoredDirectly")
    void label(float[][] target, int index) {
      this.target = target;
      this.index = index;
    }

    @Override
    public void appStep(AppStep step) {
      close();
      if (step != AppStep.BeginFrame) {
        return;
      }
      frame++;
      int slot = frame % RING;
      for (int kind = 0; kind < 2; kind++) {
        if (asked[slot][kind]) {
          pending[slot][kind][pendingIndex[slot]] =
              renderManager.getRenderer().getProfilingTime(queries[kind][slot]) / 1e6f;
          asked[slot][kind] = false;
        }
      }
    }

    @Override
    public void appSubStep(String... additionalInfo) {
      close();
    }

    @Override
    public void vpStep(VpStep step, ViewPort vp, RenderQueue.Bucket bucket) {
      close();
      int kind =
          bucket == RenderQueue.Bucket.Opaque ? 0 : bucket == RenderQueue.Bucket.Sky ? 1 : -1;
      if (step != VpStep.RenderBucket
          || kind < 0
          || vp != view
          || index < 0
          || renderManager.getForcedTechnique() != null) {
        return;
      }
      Renderer renderer = renderManager.getRenderer();
      if (queries == null) {
        queries =
            new int[][] {
              renderer.generateProfilingTasks(RING), renderer.generateProfilingTasks(RING)
            };
      }
      int slot = frame % RING;
      renderer.startProfiling(queries[kind][slot]);
      pending[slot] = target;
      pendingIndex[slot] = index;
      asked[slot][kind] = true;
      open = true;
    }

    @Override
    public void spStep(SpStep step, String... additionalInfo) {
      close();
    }

    private void close() {
      if (open) {
        renderManager.getRenderer().stopProfiling();
        open = false;
      }
    }
  }

  /** The two tables of Hillaire 2020 that depend on the air alone, computed once on the CPU. */
  private static final class Tables {
    private static final int TW = 256;
    private static final int TH = 64;
    private static final int M = 32;
    private static final double H = Math.sqrt((double) RT * RT - (double) RG * RG);
    private static final double[] RAYLEIGH = {5.802e-3, 13.558e-3, 33.1e-3};
    private static final double[] OZONE = {0.650e-3, 1.881e-3, 0.085e-3};
    private final double[][] t = new double[TW * TH][3];

    Texture2D transmittance() {
      for (int j = 0; j < TH; j++) {
        double rho = H * j / (TH - 1.0);
        double r = Math.sqrt(rho * rho + (double) RG * RG);
        for (int i = 0; i < TW; i++) {
          double dMin = RT - r;
          double d = dMin + (rho + H - dMin) * i / (TW - 1.0);
          double mu = d <= 0 ? 1.0 : (H * H - rho * rho - d * d) / (2.0 * r * d);
          mu = Math.max(-1.0, Math.min(1.0, mu));
          double[] depth = new double[3];
          int n = 200;
          for (int k = 0; k < n; k++) {
            double s = d * (k + 0.5) / n;
            double h = Math.sqrt(r * r + s * s + 2.0 * r * mu * s) - RG;
            for (int c = 0; c < 3; c++) {
              depth[c] += extinct(h, c) * d / n;
            }
          }
          for (int c = 0; c < 3; c++) {
            t[j * TW + i][c] = Math.exp(-depth[c]);
          }
        }
      }
      return texture(TW, TH, t);
    }

    Texture2D multiple() {
      double[][] out = new double[M * M][3];
      int root = 8;
      int steps = 20;
      for (int j = 0; j < M; j++) {
        double h0 = Math.max(0.001, (RT - RG) * j / (M - 1.0) - 0.001);
        double r0 = RG + h0;
        for (int i = 0; i < M; i++) {
          double muS = 2.0 * i / (M - 1.0) - 1.0;
          double sx = Math.sqrt(Math.max(0.0, 1.0 - muS * muS));
          double[] second = new double[3];
          double[] factor = new double[3];
          for (int a = 0; a < root * root; a++) {
            double phi = 2.0 * Math.PI * (a / root + 0.5) / root;
            double cosT = 1.0 - 2.0 * (a % root + 0.5) / root;
            double sinT = Math.sqrt(1.0 - cosT * cosT);
            double dx = sinT * Math.cos(phi);
            double dz = sinT * Math.sin(phi);
            double b = r0 * cosT;
            double groundHalf = b * b - r0 * r0 + (double) RG * RG;
            boolean ground = groundHalf > 0 && cosT < 0;
            double end =
                ground
                    ? -b - Math.sqrt(groundHalf)
                    : -b + Math.sqrt(b * b - r0 * r0 + (double) RT * RT);
            double[] through = {1, 1, 1};
            double dt = end / steps;
            for (int k = 0; k < steps; k++) {
              double s = dt * (k + 0.5);
              double px = dx * s;
              double py = r0 + cosT * s;
              double pz = dz * s;
              double r = Math.sqrt(px * px + py * py + pz * pz);
              double mu = (px * sx + py * muS) / r;
              double[] sun = sun(r, mu);
              for (int c = 0; c < 3; c++) {
                double scatter = scatter(r - RG, c);
                double ext = Math.max(1e-12, extinct(r - RG, c));
                double stepT = Math.exp(-ext * dt);
                double whole = through[c] * (1.0 - stepT) / ext;
                second[c] += whole * scatter * sun[c] / (4.0 * Math.PI) / (root * root);
                factor[c] += whole * scatter / (root * root);
                through[c] *= stepT;
              }
            }
            if (ground) {
              double px = dx * end;
              double py = r0 + cosT * end;
              double mu = (px * sx + py * muS) / RG;
              double[] sun = sun(RG + 0.001, mu);
              for (int c = 0; c < 3; c++) {
                second[c] += through[c] * sun[c] * Math.max(0, mu) * 0.3 / Math.PI / (root * root);
              }
            }
          }
          for (int c = 0; c < 3; c++) {
            out[j * M + i][c] = second[c] / (1.0 - factor[c]);
          }
        }
      }
      return texture(M, M, out);
    }

    private double[] sun(double r, double mu) {
      double horizon = -Math.sqrt(Math.max(0.0, 1.0 - (RG / r) * (RG / r)));
      if (mu < horizon) {
        return new double[3];
      }
      double rho = Math.sqrt(Math.max(0.0, r * r - (double) RG * RG));
      double d = -r * mu + Math.sqrt(Math.max(0.0, r * r * (mu * mu - 1.0) + (double) RT * RT));
      double dMin = RT - r;
      double x = Math.max(0, Math.min(1, (d - dMin) / (rho + H - dMin))) * (TW - 1);
      double y = Math.max(0, Math.min(1, rho / H)) * (TH - 1);
      int i = Math.min(TW - 2, (int) x);
      int j = Math.min(TH - 2, (int) y);
      double fx = x - i;
      double fy = y - j;
      double[] value = new double[3];
      for (int c = 0; c < 3; c++) {
        value[c] =
            (1 - fy) * ((1 - fx) * t[j * TW + i][c] + fx * t[j * TW + i + 1][c])
                + fy * ((1 - fx) * t[(j + 1) * TW + i][c] + fx * t[(j + 1) * TW + i + 1][c]);
      }
      return value;
    }

    /** The Sun's colour at a height, against the white it has on the ground at noon. */
    static ColorRGBA sunColour(double altitude, double elevationDeg) {
      double mu = Math.sin(Math.toRadians(elevationDeg));
      double r = RG + altitude;
      double end = -r * mu + Math.sqrt(r * r * (mu * mu - 1.0) + (double) RT * RT);
      double[] value = new double[3];
      int n = 2000;
      for (int c = 0; c < 3; c++) {
        double depth = 0;
        double noon = 0;
        for (int k = 0; k < n; k++) {
          double s = end * (k + 0.5) / n;
          depth += extinct(Math.sqrt(r * r + s * s + 2 * r * mu * s) - RG, c) * end / n;
          noon += extinct(100.0 * (k + 0.5) / n, c) * 100.0 / n;
        }
        value[c] = Math.min(1.0, Math.exp(noon - depth));
      }
      System.out.printf(
          Locale.ROOT,
          "tint %.0f km %.0f deg: %.2f %.2f %.2f%n",
          altitude,
          elevationDeg,
          value[0],
          value[1],
          value[2]);
      return new ColorRGBA((float) value[0], (float) value[1], (float) value[2], 1f);
    }

    private static double scatter(double h, int c) {
      return RAYLEIGH[c] * Math.exp(-h / 8.0) + 3.996e-3 * Math.exp(-h / 1.2);
    }

    private static double extinct(double h, int c) {
      return RAYLEIGH[c] * Math.exp(-h / 8.0)
          + 4.44e-3 * Math.exp(-h / 1.2)
          + OZONE[c] * Math.max(0.0, 1.0 - Math.abs(h - 25.0) / 15.0);
    }

    private static Texture2D texture(int width, int height, double[][] values) {
      ByteBuffer data = BufferUtils.createByteBuffer(width * height * 16);
      for (double[] value : values) {
        data.putFloat((float) value[0]);
        data.putFloat((float) value[1]);
        data.putFloat((float) value[2]);
        data.putFloat(1f);
      }
      data.flip();
      Texture2D texture =
          new Texture2D(new Image(Image.Format.RGBA32F, width, height, data, ColorSpace.Linear));
      texture.setMagFilter(Texture.MagFilter.Bilinear);
      texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
      texture.setWrap(Texture.WrapMode.EdgeClamp);
      return texture;
    }
  }
}
