package com.smousseur.orbitlab.states.fx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.LegacyApplication;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.scene.GlobeShape;
import com.smousseur.orbitlab.engine.scene.atmosphere.Air;
import com.smousseur.orbitlab.engine.scene.body.BodyView;
import com.smousseur.orbitlab.engine.scene.body.Sunlight;
import com.smousseur.orbitlab.engine.scene.planet.PlanetPresenter;
import com.smousseur.orbitlab.simulation.OrekitService;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * When the sky is drawn: around the Earth's globe, and never without it. And when the Sun is: from
 * every globe but its own, by the sky where there is one.
 */
class AtmosphereAppStateTest {

  private static final Sunlight LIGHT =
      new Sunlight(new Vector3f(384_000f, 0f, 0f), 1_737f, Vector3f.UNIT_X, 0.00465f);

  private final Globe earth = new Globe();
  private final Globe mars = new Globe();
  private final Globe moon = new Globe();
  private final Globe sun = new Globe();
  private LegacyApplication app;
  private ApplicationContext context;
  private AtmosphereAppState state;

  /**
   * A planet whose globe is there or not, and that remembers the air it was given and from where.
   */
  private static final class Globe implements BodyView {
    private final Node anchor = new Node();
    private boolean drawn = true;
    private boolean loaded = true;
    private boolean discDrawn;
    private Sunlight light;
    private Air worn;
    private Vector3f seenFrom;

    @Override
    public Optional<Sunlight> wearAir(Air air, Vector3f eye) {
      worn = air;
      seenFrom = eye.clone();
      return drawn && loaded ? Optional.of(LIGHT) : Optional.empty();
    }

    @Override
    public Optional<Sunlight> sunlight() {
      return Optional.ofNullable(light);
    }

    @Override
    public boolean isShowing3d() {
      return drawn;
    }

    @Override
    public void setDiscDrawn(boolean discDrawn) {
      this.discDrawn = discDrawn;
    }

    @Override
    public Spatial spatial() {
      return anchor;
    }

    @Override
    public Spatial nearSpatial() {
      return anchor;
    }

    @Override
    public void setPositionWorld(Vector3f position) {}

    @Override
    public void setRotationWorld(Quaternion rotation) {}

    @Override
    public void updateScreen(Camera cam, boolean allow3d) {}

    @Override
    public void setVisible(boolean visible) {}

    @Override
    public void detach() {}
  }

  @BeforeAll
  static void prepareTheAssets() {
    OrekitService.get().initialize();
    try {
      AssetFactory.init(new DesktopAssetManager(true));
    } catch (OrbitlabException alreadyInitialized) {
      // Another test class got there first: its asset manager serves just as well.
    }
  }

  @BeforeEach
  void lookAtTheEarth() {
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    context.addPlanet(SolarSystemBody.EARTH, new PlanetPresenter(SolarSystemBody.EARTH, earth));
    context.addPlanet(SolarSystemBody.MARS, new PlanetPresenter(SolarSystemBody.MARS, mars));
    context.addPlanet(SolarSystemBody.MOON, new PlanetPresenter(SolarSystemBody.MOON, moon));
    context.addPlanet(SolarSystemBody.SUN, new PlanetPresenter(SolarSystemBody.SUN, sun));
    context.setNearCamera(new Camera(1_280, 720));
    context.focusView().viewPlanet(SolarSystemBody.EARTH);
    app = new LegacyApplication();
    state = new AtmosphereAppState(context);
    app.getStateManager().attach(state);
    Assertions.assertTimeoutPreemptively(Duration.ofSeconds(20), this::waitForTheAir);
  }

  private void waitForTheAir() throws InterruptedException {
    while (earth.worn == null) {
      frame();
      Thread.sleep(20);
    }
  }

  @AfterEach
  void leave() {
    app.getStateManager().cleanup();
  }

  @Test
  void theSkyIsDrawnAroundTheEarthUnderTheLightOfItsGlobe() {
    earth.anchor.setLocalTranslation(0f, -6_778f, 0f);
    frame();

    assertEquals(CullHint.Never, sky().getLocalCullHint());
    assertSame(LIGHT.occluderPosition(), sky().getMaterial().getParamValue("OccluderPosition"));
    assertEquals(new Vector3f(0f, -6_778f, 0f), sky().getMaterial().getParamValue("AirCentre"));
  }

  @Test
  void theSkyIsAsBrightAsItIsWhereTheNearCameraStands() {
    context.nearCamera().setLocation(new Vector3f(6_378.137f, 0f, 0f));
    frame();
    assertEquals(new Vector3f(6_378.137f, 0f, 0f), earth.seenFrom);
    assertEquals(2.5f, (float) sky().getMaterial().getParamValue("AirExposure"), 1e-3f);

    context.nearCamera().setLocation(new Vector3f(20_000f, 0f, 0f));
    frame();
    assertEquals(1f, (float) sky().getMaterial().getParamValue("AirExposure"), 1e-3f);
  }

  @Test
  void thereIsNoSkyWithoutTheGlobe() {
    earth.drawn = false;
    frame();

    assertEquals(CullHint.Always, sky().getLocalCullHint());
  }

  /** As in a flight to a spacecraft, which can go round another body than the view's by then. */
  @Test
  void thereIsNoSkyWhileTheFrameShowsAnotherGlobe() {
    earth.anchor.setCullHint(CullHint.Always);
    frame();

    assertEquals(CullHint.Always, sky().getLocalCullHint());
  }

  @Test
  void thereIsNoSkyAroundAnotherPlanet() {
    context.focusView().viewPlanet(SolarSystemBody.MARS);
    frame();

    assertEquals(CullHint.Always, sky().getLocalCullHint());
    assertNull(mars.worn);

    context.focusView().viewPlanet(SolarSystemBody.EARTH);
    frame();
    assertEquals(CullHint.Never, sky().getLocalCullHint());
  }

  @Test
  void theSkyDrawsTheSunItself() {
    assertEquals(CullHint.Always, disc().getLocalCullHint());
    assertTrue(sun.discDrawn, "the marker does not step aside for the disc");
  }

  @Test
  void theSunIsDrawnFromAPlanetWithoutAir() {
    sun.anchor.setLocalTranslation(0f, 0f, -228f);
    context.focusView().viewPlanet(SolarSystemBody.MARS);
    frame();

    assertEquals(CullHint.Never, disc().getLocalCullHint());
    assertSunIsSeen(new Vector3f(0f, 0f, -1f), disc());
    assertEquals(
        696_340.0 / 228e6,
        (float) disc().getMaterial().getParamValue("SunApparentRadius"),
        1e-5,
        "as wide as the Sun is from there");
    assertEquals(0f, (float) disc().getMaterial().getParamValue("OccluderRadius"));
    assertTrue(sun.discDrawn);
  }

  /** A million kilometres aside from its globe, the camera has the Sun half a degree off. */
  @Test
  void theSunIsDrawnWhereTheCameraSeesItAndNotTheGlobe() {
    sun.anchor.setLocalTranslation(0f, 0f, -100f);
    context.nearCamera().setLocation(new Vector3f(1e6f, 0f, 0f));
    Vector3f seen = new Vector3f(-1f, 0f, -100f).normalizeLocal();
    frame();
    assertSunIsSeen(seen, sky());

    context.focusView().viewPlanet(SolarSystemBody.MARS);
    frame();
    assertSunIsSeen(seen, disc());
  }

  private static void assertSunIsSeen(Vector3f towards, Geometry drawn) {
    Vector3f sight = drawn.getMaterial().getParamValue("SunSight");
    assertEquals(0f, towards.distance(sight), 1e-6f, "seen towards " + sight);
  }

  @Test
  void theGlobeHidesTheSunFromWhereItStands() {
    context.focusView().viewPlanet(SolarSystemBody.MARS);
    mars.anchor.setLocalTranslation(0f, -4_000f, 0f);
    frame();

    assertEquals(new Vector3f(0f, -4_000f, 0f), disc().getMaterial().getParamValue("GlobeCentre"));
    assertEquals(
        (float) GlobeShape.of(SolarSystemBody.MARS).coverRadius(),
        (float) disc().getMaterial().getParamValue("GlobeRadius"));
  }

  @Test
  void theEarthMayHideTheSunFromTheMoon() {
    moon.light = new Sunlight(new Vector3f(384_000f, 0f, 0f), 6_378f, Vector3f.UNIT_Y, 0.0046f);
    context.focusView().viewPlanet(SolarSystemBody.MOON);
    frame();

    assertEquals(6_378f, (float) disc().getMaterial().getParamValue("OccluderRadius"));
    assertEquals(
        new Vector3f(384_000f, 0f, 0f), disc().getMaterial().getParamValue("OccluderPosition"));
  }

  @Test
  void theSunIsDrawnWhileTheGlobeOfTheEarthIsStillLoading() {
    earth.loaded = false;
    frame();

    assertEquals(CullHint.Always, sky().getLocalCullHint());
    assertEquals(CullHint.Never, disc().getLocalCullHint());
  }

  @Test
  void theSunIsNotDrawnTwiceWhereItsOwnGlobeIs() {
    context.focusView().viewPlanet(SolarSystemBody.SUN);
    frame();
    assertThereIsNoSun();

    context.focusView().reset();
    frame();
    assertThereIsNoSun();
  }

  @Test
  void thereIsNoSunWithoutTheGlobeItIsSeenFrom() {
    context.focusView().viewPlanet(SolarSystemBody.MARS);
    mars.drawn = false;
    frame();
    assertThereIsNoSun();

    mars.drawn = true;
    mars.anchor.setCullHint(CullHint.Always);
    frame();
    assertThereIsNoSun();
  }

  @Test
  void theStateDisabledDrawsNeitherTheSkyNorTheSun() {
    context.focusView().viewPlanet(SolarSystemBody.MARS);
    frame();

    state.setEnabled(false);
    frame();

    assertEquals(CullHint.Always, sky().getLocalCullHint());
    assertThereIsNoSun();
  }

  /** The rockets take the colour of the Sun from it: without the state, they are white. */
  @Test
  void theAirIsThereForTheRocketsAsLongAsTheStateIsAtWork() {
    assertSame(earth.worn, context.air(SolarSystemBody.EARTH).orElseThrow());
    assertTrue(context.air(SolarSystemBody.MARS).isEmpty());

    context.focusView().viewPlanet(SolarSystemBody.SUN);
    frame();
    assertTrue(context.air(SolarSystemBody.EARTH).isPresent(), "wherever one looks");

    state.setEnabled(false);
    frame();
    assertTrue(context.air(SolarSystemBody.EARTH).isEmpty());

    state.setEnabled(true);
    frame();
    assertTrue(context.air(SolarSystemBody.EARTH).isPresent());

    app.getStateManager().detach(state);
    frame();
    assertTrue(context.air(SolarSystemBody.EARTH).isEmpty());
  }

  @Test
  void theStateTakesItsSkyAway() {
    app.getStateManager().detach(state);
    frame();

    assertNull(sky());
    assertNull(disc());
    assertFalse(sun.discDrawn);
  }

  private void assertThereIsNoSun() {
    assertEquals(CullHint.Always, disc().getLocalCullHint());
    assertFalse(sun.discDrawn);
  }

  private void frame() {
    app.getStateManager().update(1f / 60f);
  }

  private Geometry sky() {
    return (Geometry) context.sceneGraph().getNearRoot().getChild("AirSky");
  }

  private Geometry disc() {
    return (Geometry) context.sceneGraph().getNearRoot().getChild("SunDisc");
  }
}
