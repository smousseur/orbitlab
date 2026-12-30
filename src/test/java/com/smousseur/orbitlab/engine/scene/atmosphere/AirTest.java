package com.smousseur.orbitlab.engine.scene.atmosphere;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.shader.VarType;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.scene.GlobeShape;
import com.smousseur.orbitlab.engine.scene.PlanetRadius;
import com.smousseur.orbitlab.engine.scene.body.BodyRenderConfig;
import com.smousseur.orbitlab.engine.scene.body.Sunlight;
import com.smousseur.orbitlab.engine.scene.body.lod.Model3dView;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The air on a globe and in the sky around it: the same one, under the same light. */
class AirTest {

  private static final Vector3f MOON = new Vector3f(384_000f, 0f, 0f);
  private static final Vector3f TOWARDS_THE_SUN = Vector3f.UNIT_X;
  private static final Vector3f EYE = new Vector3f(3f, 1f, -2f);

  private static DesktopAssetManager assets;
  private static Air air;

  private final Node anchor = new Node("anchor");
  private Model3dView globe;
  private Geometry ground;

  @BeforeAll
  static void prepareTheAir() {
    assets = new DesktopAssetManager(true);
    try {
      AssetFactory.init(assets);
    } catch (OrbitlabException alreadyInitialized) {
      // Another test class got there first: its asset manager serves just as well.
    }
    air =
        new Air(
            AirModel.of(SolarSystemBody.EARTH).orElseThrow(),
            GlobeShape.of(SolarSystemBody.EARTH),
            1f);
  }

  @BeforeEach
  void placeTheGlobe() {
    BodyRenderConfig config =
        new BodyRenderConfig(
            "EARTH",
            "Earth",
            ColorRGBA.White,
            PlanetRadius.radiusFor(SolarSystemBody.EARTH),
            "none",
            RenderContext.solar());
    globe = new Model3dView(Node::attachChild, anchor, config);
    ground = new Geometry("ground", new Mesh());
    ground.setMaterial(new Material(assets, "MatDefs/Light/WrapLighting.j3md"));
  }

  @Test
  void onlyTheEarthHasAir() {
    for (SolarSystemBody body : SolarSystemBody.values()) {
      assertEquals(body == SolarSystemBody.EARTH, AirModel.of(body).isPresent(), body.name());
    }
  }

  @Test
  void aGlobeStillLoadingHasNoSky() {
    lightTheGlobe();

    assertTrue(globe.wearAir(air, EYE).isEmpty());
  }

  @Test
  void aGlobeWithoutLightHasNoSkyAndNoVeil() {
    globe.onModelLoaded(ground);

    assertTrue(globe.wearAir(air, EYE).isEmpty());
    assertNull(ground.getMaterial().getParam("AirSunlight"));
  }

  /** The Earth's own material, and the one its stand-in wears with every other globe. */
  @ParameterizedTest
  @ValueSource(strings = {"MatDefs/Light/EarthSurface.j3md", "MatDefs/Light/WrapLighting.j3md"})
  void theGlobeAndItsSkyAreUnderTheSameLight(String surface) {
    ground.setMaterial(new Material(assets, surface));
    globe.onModelLoaded(ground);
    anchor.setLocalTranslation(0f, -6_778f, 0f);
    lightTheGlobe();

    Sunlight light = globe.wearAir(air, EYE).orElseThrow();
    Node nearRoot = new Node("near");
    new AirView(nearRoot)
        .show(
            air,
            globe.getModelBucket().getWorldTranslation(),
            light,
            EYE,
            new Vector3f(0f, 1f, 0f));
    Material sky = ((Geometry) nearRoot.getChild("AirSky")).getMaterial();

    for (var parameter : sky.getMaterialDef().getMaterialParams()) {
      assertNotNull(sky.getParam(parameter.getName()), parameter.getName());
      if ("SunSight".equals(parameter.getName())) {
        // Where the sky draws the Sun, which the globe does not.
        continue;
      }
      assertEquals(
          sky.getParamValue(parameter.getName()),
          (Object) ground.getMaterial().getParamValue(parameter.getName()),
          parameter.getName());
    }
  }

  /**
   * Past 150 000 km from a followed satellite, the depth of the globe rounds to that of the sky: it
   * is the size of the ground that keeps the sky off it, taken under the facets of the globe.
   */
  @Test
  void theSkyStopsWhereTheGlobeStarts() {
    globe.onModelLoaded(ground);
    lightTheGlobe();

    Vector3f radii = (Vector3f) wornBy(ground, "AirRadii");
    assertEquals(GlobeShape.of(SolarSystemBody.EARTH).equatorialRadius(), radii.x, 1e-3);
    assertEquals(GlobeShape.of(SolarSystemBody.EARTH).coverRadius(), radii.z, 1e-3);
    assertTrue(radii.x - radii.z > 0.5f);
    assertTrue(radii.x < radii.y);
  }

  /** Followed from a spacecraft, the globe is not on the origin, and the shader is in the scene. */
  @Test
  void theMoonStaysWhereItIsWhenTheGlobeIsMoved() {
    globe.onModelLoaded(ground);
    anchor.setLocalTranslation(0f, -6_778f, 0f);
    lightTheGlobe();

    assertEquals(
        new Vector3f(384_000f, -6_778f, 0f),
        ground.getMaterial().getParamValue("OccluderPosition"));
    assertEquals(new Vector3f(0f, -6_778f, 0f), wornBy(ground, "AirCentre"));
  }

  /** Over the pole, where a globe taken for a sphere would be 21 km too high. */
  @Test
  void theBrightnessFollowsTheHeightOfTheCameraAndTheSunThere() {
    globe.onModelLoaded(ground);
    anchor.setLocalTranslation(0f, -6_778f, 0f);
    lightTheGlobe();
    double pole = GlobeShape.of(SolarSystemBody.EARTH).polarRadius();

    for (double height : new double[] {0.0, 25.0, 400.0}) {
      Vector3f eye = new Vector3f(0f, (float) (pole + height) - 6_778f, 0f);
      globe.wearAir(air, eye);
      assertEquals(
          AirExposure.seenFrom(height, 0.0),
          (float) ground.getMaterial().getParamValue("AirExposure"),
          0.05,
          "at " + height + " km");
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"MatDefs/Light/EarthSurface.j3md", "MatDefs/Light/WrapLighting.j3md"})
  void aGlobeWithoutAirIsDrawnByTheShaderItHad(String surface) {
    Material plain = new Material(assets, surface);

    assertTrue(Air.fits(plain));
    assertFalse(Air.fits(new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md")));
    plain.getMaterialDef().getMaterialParams().stream()
        .filter(parameter -> parameter.getName().startsWith("Air"))
        .forEach(parameter -> assertNull(plain.getParam(parameter.getName())));
    var technique = plain.getMaterialDef().getTechniqueDefs("Default").getFirst();
    assertEquals("AIR", technique.getShaderParamDefine("AirSunlight"));
    assertEquals(
        VarType.Texture2D, plain.getMaterialDef().getMaterialParam("AirSunlight").getVarType());
    assertTrue(Arrays.asList(technique.getDefineNames()).contains("AIR_STEPS"));
  }

  @Test
  void theSkyIsLaidOverTheStarsWhereNothingElseIsDrawn() {
    Node nearRoot = new Node("near");
    AirView view = new AirView(nearRoot);
    Geometry sky = (Geometry) nearRoot.getChild("AirSky");
    RenderState state = sky.getMaterial().getAdditionalRenderState();

    assertEquals(Spatial.CullHint.Always, sky.getLocalCullHint());
    assertSame(RenderQueue.Bucket.Sky, sky.getLocalQueueBucket());
    assertEquals(RenderState.BlendMode.PremultAlpha, state.getBlendMode());
    assertTrue(state.isDepthTest());
    assertFalse(state.isDepthWrite());
    assertNull(sky.getMaterial().getMaterialDef().getTechniqueDefs("Glow"));

    view.detach();
    assertNull(sky.getParent());
  }

  private Object wornBy(Geometry geometry, String parameter) {
    globe.wearAir(air, EYE);
    return geometry.getMaterial().getParamValue(parameter);
  }

  private void lightTheGlobe() {
    globe.setOccluder(MOON, 1_737f, TOWARDS_THE_SUN, 0.00465f);
  }
}
