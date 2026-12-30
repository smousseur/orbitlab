package com.smousseur.orbitlab.states.camera;

import com.jme3.app.SimpleApplication;
import com.jme3.asset.TextureKey;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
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
import com.jme3.scene.Node;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.Texture;
import com.jme3.util.BufferUtils;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.scene.GlobeShape;
import com.smousseur.orbitlab.engine.scene.GlobeSubstitution;
import com.smousseur.orbitlab.engine.scene.atmosphere.Air;
import com.smousseur.orbitlab.engine.scene.atmosphere.AirModel;
import com.smousseur.orbitlab.engine.scene.atmosphere.AirView;
import com.smousseur.orbitlab.engine.scene.body.Sunlight;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.states.fx.PostFxAppState;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** Throwaway probe (RND-14): the Earth's ground as it is, and with its layers apart. */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Rnd14GroundProbeTest {

  private static final int WIDTH = 1280;
  private static final int HEIGHT = 720;
  private static final float R = 6_378.137f;
  private static final String SET = System.getProperty("orbitlab.probe.set", "current");
  private static final boolean COST = SET.startsWith("cout");
  private static final boolean FINE = COST || SET.startsWith("fin");
  private static final boolean CLOUDS = SET.startsWith("nuages");
  private static final boolean RELIEF = SET.startsWith("relief");
  private static final boolean NIGHT = SET.startsWith("nuit");
  private static final boolean GLINT = SET.startsWith("reflet");
  private static final boolean COAST = SET.startsWith("cotes");
  private static final boolean ECLIPSE = SET.startsWith("eclipse");
  private static final int WARM = FINE ? 30 : 0;
  private static final int SETTLE = FINE ? 150 : 4;
  private static final int TIMED = 120;
  private static final int RING = 8;
  private static final Path OUT = Path.of("probe-images", "rnd14", SET);

  /**
   * A camera over a place, looking down at the globe's centre when {@code heading} is NaN, along
   * the heading otherwise. The Sun is given by the place it stands over.
   */
  private record View(
      String name,
      float latitude,
      float longitude,
      float height,
      float heading,
      float pitch,
      float sunLatitude,
      float sunLongitude) {}

  private static final List<View> VIEWS =
      COST
          ? List.of(
              new View("chauffe", 28f, 82f, 4_500f, Float.NaN, 0f, 20f, 60f),
              new View("plein-ecran", 28f, 82f, 4_500f, Float.NaN, 0f, 20f, 60f),
              new View("globe-jour", 15f, -25f, 18_600f, Float.NaN, 0f, 8f, -55f),
              new View("400km-bahamas", 24f, -72f, 400f, 255f, -30f, 12f, -118f),
              new View("400km-nuit", 37f, 11f, 400f, 0f, -32f, -15f, 175f),
              new View("100km-floride", 27.6f, -80.4f, 100f, 0f, -32f, 10f, -50f))
          : ECLIPSE
              ? List.of(
                  new View("globe", 15f, -25f, 18_600f, Float.NaN, 0f, 8f, -55f),
                  new View("4500km", 10f, -30f, 4_500f, Float.NaN, 0f, 8f, -55f))
              : COAST
                  ? List.of(
                      new View("globe-atlantique", 15f, -25f, 18_600f, Float.NaN, 0f, 8f, -55f),
                      new View("1500km-mediterranee", 36f, 18f, 1_500f, Float.NaN, 0f, 10f, 45f),
                      new View("400km-grece", 34f, 24f, 400f, 0f, -42f, 10f, 45f),
                      new View("400km-floride", 25f, -80f, 400f, 0f, -42f, 10f, -50f),
                      new View("400km-bahamas", 24f, -72f, 400f, 255f, -30f, 12f, -118f))
                  : GLINT
                      ? List.of(
                          new View("globe-atlantique", 15f, -25f, 18_600f, Float.NaN, 0f, 8f, -55f),
                          new View("4500km-crepuscule", 40f, 30f, 4_500f, Float.NaN, 0f, 5f, -65f),
                          new View(
                              "1500km-mediterranee", 36f, 18f, 1_500f, Float.NaN, 0f, 10f, 45f),
                          new View("400km-bahamas", 24f, -72f, 400f, 255f, -30f, 12f, -118f),
                          new View("400km-couchant", 0f, -30f, 400f, 270f, -25f, 0f, -100f))
                      : NIGHT
                          ? List.of(
                              new View(
                                  "globe-europe", 32f, 20f, 18_600f, Float.NaN, 0f, -15f, 165f),
                              new View(
                                  "globe-pacifique", 5f, -160f, 18_600f, Float.NaN, 0f, -10f, 30f),
                              new View(
                                  "4500km-crepuscule", 40f, 30f, 4_500f, Float.NaN, 0f, 5f, -65f),
                              new View("1500km-nil", 28f, 32f, 1_500f, Float.NaN, 0f, -15f, -150f),
                              new View("400km-italie", 37f, 11f, 400f, 0f, -32f, -15f, 175f))
                          : RELIEF
                              ? List.of(
                                  new View(
                                      "globe-asie", 25f, 85f, 18_600f, Float.NaN, 0f, 10f, 20f),
                                  new View(
                                      "4500km-himalaya", 28f, 82f, 4_500f, Float.NaN, 0f, 10f, 5f),
                                  new View(
                                      "1500km-andes", -31f, -69f, 1_500f, Float.NaN, 0f, -10f, -5f),
                                  new View("400km-alpes-bas", 41f, 9f, 400f, 0f, -32f, 0f, -60f),
                                  new View("400km-alpes-haut", 41f, 9f, 400f, 0f, -32f, 20f, 0f))
                              : CLOUDS
                                  ? List.of(
                                      new View(
                                          "globe-atlantique",
                                          15f,
                                          -25f,
                                          18_600f,
                                          Float.NaN,
                                          0f,
                                          8f,
                                          -55f),
                                      new View(
                                          "globe-europe",
                                          40f,
                                          20f,
                                          18_600f,
                                          Float.NaN,
                                          0f,
                                          15f,
                                          10f),
                                      new View(
                                          "1500km-afrique",
                                          2f,
                                          18f,
                                          1_500f,
                                          Float.NaN,
                                          0f,
                                          5f,
                                          -15f),
                                      new View("400km-mer", -40f, -47f, 400f, 0f, -32f, -5f, -80f),
                                      new View("400km-terre", 2f, 20f, 400f, 0f, -32f, 5f, -25f))
                                  : FINE
                                      ? List.of(
                                          new View(
                                              "plein-ecran",
                                              28f,
                                              82f,
                                              4_500f,
                                              Float.NaN,
                                              0f,
                                              20f,
                                              60f),
                                          new View(
                                              "400km-relief", 41f, 9f, 400f, 0f, -32f, 15f, -45f),
                                          new View(
                                              "400km-floride",
                                              25f,
                                              -80f,
                                              400f,
                                              0f,
                                              -42f,
                                              10f,
                                              -50f),
                                          new View(
                                              "100km-floride",
                                              27.6f,
                                              -80.4f,
                                              100f,
                                              0f,
                                              -32f,
                                              10f,
                                              -50f),
                                          new View(
                                              "400km-nuit", 37f, 11f, 400f, 0f, -32f, -15f, 175f))
                                      : List.of(
                                          new View(
                                              "globe-jour",
                                              15f,
                                              -25f,
                                              18_600f,
                                              Float.NaN,
                                              0f,
                                              8f,
                                              -55f),
                                          new View(
                                              "globe-nuit",
                                              32f,
                                              20f,
                                              18_600f,
                                              Float.NaN,
                                              0f,
                                              -15f,
                                              165f),
                                          new View(
                                              "crepuscule",
                                              28f,
                                              82f,
                                              4_500f,
                                              Float.NaN,
                                              0f,
                                              10f,
                                              0f),
                                          new View(
                                              "400km-relief", 41f, 9f, 400f, 0f, -32f, 15f, -45f),
                                          new View(
                                              "400km-reflet",
                                              24f,
                                              -72f,
                                              400f,
                                              255f,
                                              -30f,
                                              12f,
                                              -118f),
                                          new View(
                                              "400km-nuit", 37f, 11f, 400f, 0f, -32f, -15f, 175f));

  private static final List<String> VARIANTS =
      COST
          ? List.of("actuel", "terre", "actuel-bis", "terre-bis")
          : ECLIPSE
              ? List.of("actuel", "actuel-ombre", "terre", "terre-ombre")
              : COAST
                  ? List.of("avant", "apres", "repli")
                  : GLINT
                      ? List.of("actuel", "R1", "R2", "R3", "R4")
                      : NIGHT
                          ? List.of("actuel", "N1", "N2", "N3", "N4")
                          : RELIEF
                              ? List.of("actuel", "x0", "x1", "x3", "x6")
                              : CLOUDS
                                  ? List.of("actuel", "satellites", "nasa", "mixte")
                                  : FINE
                                      ? List.of("actuel", "C", "C8", "C16")
                                      : List.of("actuel", "A", "B", "C");

  @Test
  void theGround() throws Exception {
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
    probe.result.get(150, TimeUnit.SECONDS);
  }

  private static final class Probe extends SimpleApplication {
    private final CompletableFuture<Void> result = new CompletableFuture<>();
    private final Node pole = new Node("pole");
    private Camera skyCam;
    private Camera nearCam;
    private Geometry globe;
    private Material today;
    private Material painted;
    private Material photo;
    private Material blue;
    private Material fine8;
    private Material fine16;
    private Timer timer;
    private final java.util.Map<String, Material> clouds = new java.util.HashMap<>();
    private final float[][][] millis = new float[VIEWS.size() * VARIANTS.size()][2][TIMED];
    private DirectionalLight sun;
    private AirView sky;
    private Air air;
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
      assetManager.registerLocator(
          System.getProperty("orbitlab.probe.textures"), FileLocator.class);
      renderer.setDefaultAnisotropicFilter(8);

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

      Spatial earth = AssetFactory.get().loadModel("models/planets/earth/earth.gltf", 2f * R);
      GlobeSubstitution.apply(SolarSystemBody.EARTH, earth);
      AssetFactory.get().applyLambert(earth, 0.3f);
      earth.depthFirstTraversal(
          new SceneGraphVisitorAdapter() {
            @Override
            public void visit(Geometry geometry) {
              globe = geometry;
            }
          });
      today = globe.getMaterial();
      Texture layers = texture("couches.png");
      Texture relief = texture("relief.png");
      painted = ground((Texture) today.getParamValue("DiffuseMap"), layers, relief);
      painted.setBoolean("Painted", true);
      photo = ground(texture("sol.jpg"), layers, relief);
      blue = photo.clone();
      blue.setVector3("Ocean", new Vector3f(0.004f, 0.028f, 0.085f));
      if (CLOUDS) {
        Texture fine = texture("sol16k.dds");
        for (String name : List.of("satellites", "nasa", "mixte")) {
          Material material = ground(fine, texture("couches-" + name + ".png"), relief);
          material.setVector3("Ocean", new Vector3f(0.004f, 0.028f, 0.085f));
          clouds.put(name, material);
        }
      }
      if (ECLIPSE || COST) {
        Material real = ground(texture("sol-peint.dds"), texture("couches-peint.png"), relief);
        real.setBoolean("Baked", true);
        real.setFloat("NightAmbient", 0.018f);
        real.setFloat("GlintGain", 1f);
        clouds.put("actuel", today);
        clouds.put("actuel-ombre", today);
        clouds.put("terre", real);
        clouds.put("terre-ombre", real);
        clouds.put("actuel-bis", today);
        clouds.put("terre-bis", real);
      }
      if (COAST) {
        Texture fine = texture("sol-peint.dds");
        var image = fine.getImage();
        var levels = image.getData(0).duplicate();
        levels.position(image.getMipMapSizes()[0]);
        Texture half =
            new com.jme3.texture.Texture2D(
                new com.jme3.texture.Image(
                    image.getFormat(),
                    image.getWidth() / 2,
                    image.getHeight() / 2,
                    levels.slice(),
                    Arrays.copyOfRange(image.getMipMapSizes(), 1, image.getMipMapSizes().length),
                    image.getColorSpace()));
        half.setWrap(Texture.WrapMode.Repeat);
        half.setMinFilter(Texture.MinFilter.Trilinear);
        Material before = ground(texture("sol16k.dds"), texture("couches-finale.png"), relief);
        before.setVector3("Ocean", new Vector3f(0.004f, 0.028f, 0.085f));
        Texture layersPainted = texture("couches-peint.png");
        clouds.put("avant", before);
        clouds.put("apres", ground(fine, layersPainted, relief));
        clouds.put("repli", ground(half, layersPainted, relief));
        for (String name : List.of("avant", "apres", "repli")) {
          clouds.get(name).setFloat("NightAmbient", 0.018f);
          clouds.get(name).setFloat("GlintGain", 1f);
          if (!"avant".equals(name)) {
            clouds.get(name).setBoolean("Baked", true);
          }
        }
      }
      if (GLINT) {
        Material real = ground(texture("sol16k.dds"), texture("couches-finale.png"), relief);
        real.setVector3("Ocean", new Vector3f(0.004f, 0.028f, 0.085f));
        real.setFloat("NightAmbient", 0.018f);
        float[][] looks = {
          {0.05f, 1f, 1f}, {0.05f, 3f, 1f}, {0.015f, 1f, 0.6f}, {0.05f, 2f, 0.35f}
        };
        for (int i = 0; i < looks.length; i++) {
          Material material = real.clone();
          material.setFloat("GlintWidth", looks[i][0]);
          material.setFloat("GlintGain", looks[i][1]);
          material.setFloat("GlintCap", looks[i][2]);
          clouds.put("R" + (i + 1), material);
        }
      }
      if (NIGHT) {
        Material real = ground(texture("sol16k.dds"), texture("couches-finale.png"), relief);
        real.setVector3("Ocean", new Vector3f(0.004f, 0.028f, 0.085f));
        float[][] looks = {{0.002f, 0.5f}, {0.006f, 1f}, {0.018f, 1f}, {0.006f, 2.5f}};
        for (int i = 0; i < looks.length; i++) {
          Material material = real.clone();
          material.setFloat("NightAmbient", looks[i][0]);
          material.setFloat("CityGain", looks[i][1]);
          clouds.put("N" + (i + 1), material);
        }
      }
      if (RELIEF) {
        Material real = ground(texture("sol16k.dds"), texture("couches-finale.png"), relief);
        real.setVector3("Ocean", new Vector3f(0.004f, 0.028f, 0.085f));
        for (String gain : List.of("x0", "x1", "x3", "x6")) {
          Material material = real.clone();
          material.setFloat("ReliefGain", Float.parseFloat(gain.substring(1)));
          clouds.put(gain, material);
        }
      }
      if (FINE) {
        fine8 = blue.clone();
        fine8.setTexture("GroundMap", texture("sol8k.dds"));
        fine16 = blue.clone();
        fine16.setTexture("GroundMap", texture("sol16k.dds"));
      }
      // The mesh has the south at +Z and the prime meridian at +X: this puts the north at +Y.
      pole.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_X));
      pole.attachChild(earth);
      graph.nearFrame().attachChild(pole);

      rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.3f)));
      sun = new DirectionalLight(Vector3f.UNIT_X, ColorRGBA.White.mult(1.2f));
      rootNode.addLight(sun);
      sky = new AirView(graph.getNearRoot());
      air =
          new Air(
              AirModel.of(SolarSystemBody.EARTH).orElseThrow(),
              GlobeShape.of(SolarSystemBody.EARTH),
              1.2f);
      timer = new Timer(renderManager, nearView);
      setAppProfiler(timer);
    }

    private Texture texture(String file) {
      Texture texture = assetManager.loadTexture(new TextureKey(file, false));
      texture.setWrap(Texture.WrapMode.Repeat);
      texture.setMinFilter(Texture.MinFilter.Trilinear);
      return texture;
    }

    private Material ground(Texture map, Texture layers, Texture relief) {
      Material material = new Material(assetManager, "probe/rnd14/Ground.j3md");
      material.setTexture("GroundMap", map);
      material.setTexture("Layers", layers);
      material.setTexture("Relief", relief);
      return material;
    }

    @Override
    public void simpleUpdate(float tpf) {
      int shot = frame / SETTLE;
      int inShot = frame % SETTLE;
      frame++;
      capture = -1;
      if (shot >= VIEWS.size() * VARIANTS.size()) {
        timer.label(null, -1);
        if (inShot >= Math.min(SETTLE - 1, 2 * RING)) {
          if (FINE) {
            report();
          }
          result.complete(null);
          stop();
        }
        return;
      }
      timer.label(millis[shot], FINE ? inShot - WARM : -1);
      if (inShot == 0) {
        stage(VIEWS.get(shot / VARIANTS.size()), VARIANTS.get(shot % VARIANTS.size()));
      }
      if (inShot == SETTLE - 1) {
        capture = shot;
      }
    }

    private void report() {
      for (int shot = 0; shot < millis.length; shot++) {
        System.out.printf(
            Locale.ROOT,
            "COUT %-14s %-7s globe %.3f ms, ciel %.3f ms%n",
            VIEWS.get(shot / VARIANTS.size()).name(),
            VARIANTS.get(shot % VARIANTS.size()),
            median(millis[shot][0]),
            median(millis[shot][1]));
      }
    }

    private static double median(float[] values) {
      float[] sorted = values.clone();
      Arrays.sort(sorted);
      return 0.5 * (sorted[TIMED / 2 - 1] + sorted[TIMED / 2]);
    }

    private static Vector3f over(float latitude, float longitude) {
      float lat = latitude * FastMath.DEG_TO_RAD;
      float lon = longitude * FastMath.DEG_TO_RAD;
      return new Vector3f(
          FastMath.cos(lat) * FastMath.cos(lon),
          FastMath.sin(lat),
          -FastMath.cos(lat) * FastMath.sin(lon));
    }

    private void stage(View view, String variant) {
      Vector3f up = over(view.latitude(), view.longitude());
      Vector3f east = Vector3f.UNIT_Y.cross(up).normalizeLocal();
      Vector3f north = up.cross(east).normalizeLocal();
      Vector3f centre = up.mult(-(R + view.height()));
      Vector3f toTheSun = over(view.sunLatitude(), view.sunLongitude());
      sun.setDirection(toTheSun.negate());

      nearCam.setLocation(new Vector3f());
      if (Float.isNaN(view.heading())) {
        nearCam.lookAtDirection(up.negate(), Vector3f.UNIT_Y);
      } else {
        float heading = view.heading() * FastMath.DEG_TO_RAD;
        float pitch = view.pitch() * FastMath.DEG_TO_RAD;
        Vector3f ahead =
            north.mult(FastMath.cos(heading)).addLocal(east.mult(FastMath.sin(heading)));
        nearCam.lookAtDirection(
            ahead.mult(FastMath.cos(pitch)).addLocal(up.mult(FastMath.sin(pitch))), up);
      }
      float ratio = (float) WIDTH / HEIGHT;
      nearCam.setFrustumPerspective(45f, ratio, 0.01f * view.height(), 100_000f);
      cam.setRotation(nearCam.getRotation());
      skyCam.setLocation(Vector3f.ZERO);
      skyCam.setRotation(nearCam.getRotation());
      skyCam.setFrustumPerspective(45f, ratio, 1f, 100f);

      pole.getParent().setLocalTranslation(centre);
      Material material =
          switch (variant) {
            case "actuel" -> today;
            case "A" -> painted;
            case "C" -> blue;
            case "C8" -> fine8;
            case "C16" -> fine16;
            default ->
                CLOUDS || RELIEF || NIGHT || GLINT || COAST || ECLIPSE || COST
                    ? clouds.get(variant)
                    : photo;
          };
      Sunlight light =
          variant.endsWith("-ombre")
              ? new Sunlight(
                  over(10f, -30f).multLocal(R).addLocal(centre).addLocal(toTheSun.mult(363_000f)),
                  1_737.4f,
                  toTheSun,
                  0.00465f)
              : Sunlight.unhidden(toTheSun, 0.00465f);
      light.shineOn(material);
      air.wear(material, centre, light, new Vector3f());
      globe.setMaterial(material);
      sky.show(air, centre, light, new Vector3f(), toTheSun);
    }

    @Override
    public void simpleRender(RenderManager rm) {
      if (capture < 0) {
        return;
      }
      String name =
          VIEWS.get(capture / VARIANTS.size()).name()
              + "-"
              + VARIANTS.get(capture % VARIANTS.size());
      ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
      rm.getRenderer().readFrameBuffer(null, pixels);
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
      try {
        ImageIO.write(image, "png", OUT.resolve(name + ".png").toFile());
      } catch (java.io.IOException e) {
        throw new java.io.UncheckedIOException(e);
      }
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
}
