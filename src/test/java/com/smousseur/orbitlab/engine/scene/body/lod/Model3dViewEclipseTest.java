package com.smousseur.orbitlab.engine.scene.body.lod;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.engine.scene.body.BodyRenderConfig;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The Moon's shadow falls on the globe, and on nothing else that hangs on it. */
class Model3dViewEclipseTest {

  private static final AssetManager ASSETS = new DesktopAssetManager(true);
  private static final float MOON_RADIUS = 1_737f;

  /** The calibration grid hangs on the globe, in a material that knows nothing of eclipses. */
  @ParameterizedTest
  @ValueSource(strings = {"MatDefs/Light/EarthSurface.j3md", "MatDefs/Light/WrapLighting.j3md"})
  void whatIsNotOfTheGlobeIsNotAskedForEclipses(String globeMaterial) {
    BodyRenderConfig config =
        new BodyRenderConfig(
            "EARTH", "Earth", ColorRGBA.White, 6_378_137.0, "none", RenderContext.solar());
    Model3dView view = new Model3dView(Node::attachChild, new Node("anchor3d"), config);
    Geometry globe = geometry(globeMaterial);
    Geometry grid = geometry("Common/MatDefs/Misc/Unshaded.j3md");
    view.getModelBucket().attachChild(grid);
    view.onModelLoaded(globe);

    assertDoesNotThrow(
        () ->
            view.setOccluder(
                new Vector3f(384_000f, 0f, 0f), MOON_RADIUS, Vector3f.UNIT_X, 0.0047f));

    assertEquals(MOON_RADIUS, globe.getMaterial().<Float>getParamValue("OccluderRadius"));
    assertNull(grid.getMaterial().getParam("OccluderRadius"));
  }

  private static Geometry geometry(String material) {
    Geometry geometry = new Geometry(material, new Mesh());
    geometry.setMaterial(new Material(ASSETS, material));
    return geometry;
  }
}
