package com.smousseur.orbitlab.engine.scene.earth;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.renderer.Renderer;
import com.jme3.scene.Spatial;
import java.io.IOException;
import java.util.EnumSet;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The surface of the Earth: its ground and its mountains, its ocean and the Sun it mirrors, the
 * clouds over them with their shadow, and the lights of the cities at night, drawn by {@code
 * MatDefs/Light/EarthSurface.j3md} from the {@link EarthTextures}.
 *
 * <p><b>The Earth never goes without one.</b> Its model comes with a small picture of its own, the
 * ground and the clouds together, under the material every globe wears: any graphics card draws it,
 * and it stays on when this surface cannot be had.
 */
public final class EarthSurface {

  private static final Logger logger = LogManager.getLogger(EarthSurface.class);

  private static final Set<Caps> BLOCKS_OF_THE_TEXTURES =
      EnumSet.of(Caps.TextureCompressionS3TC, Caps.TextureCompressionRGTC);

  private EarthSurface() {}

  /**
   * What a graphics card can draw.
   *
   * @param caps what it says it can do
   * @param widestTexture the longest side a texture may have
   */
  public record Card(Set<Caps> caps, int widestTexture) {

    /**
     * Reads it. To be called on the render thread.
     *
     * @param renderer the application's renderer
     * @return what its graphics card can draw
     */
    public static Card of(Renderer renderer) {
      return new Card(
          Set.copyOf(renderer.getCaps()), renderer.getLimits().getOrDefault(Limits.TextureSize, 0));
    }

    private boolean readsTheTextures() {
      return caps.containsAll(BLOCKS_OF_THE_TEXTURES);
    }
  }

  /**
   * Gives the Earth its surface, or leaves it the one it has when the graphics card cannot draw the
   * new one, or when a texture is missing or damaged. Reads the textures: meant for a loading
   * thread.
   *
   * @param earth the Earth's model, in the material of every globe and not yet attached
   * @param assets where the textures and the material are found
   * @param card the graphics card
   * @param sunBrightness how bright the Sun lights the scene
   * @return whether the Earth has its surface
   */
  public static boolean dress(Spatial earth, AssetManager assets, Card card, float sunBrightness) {
    if (!card.readsTheTextures()) {
      logger.warn(
          "This graphics card cannot read the textures of the Earth: a coarse picture stands in");
      return false;
    }
    EarthTextures textures;
    try {
      textures = EarthTextures.read(assets, card.widestTexture());
    } catch (IOException missingOrDamaged) {
      logger.warn(
          "The textures of the Earth cannot be read: a coarse picture stands in", missingOrDamaged);
      return false;
    }
    int groundWidth = textures.ground().getImage().getWidth();
    if (groundWidth < EarthTextures.GROUND_WIDTH) {
      logger.info(
          "This graphics card takes textures up to {}: the ground of the Earth is drawn at {}",
          card.widestTexture(),
          groundWidth);
    }
    earth.setMaterial(material(assets, textures, sunBrightness));
    return true;
  }

  private static Material material(
      AssetManager assets, EarthTextures textures, float sunBrightness) {
    Material material = new Material(assets, "MatDefs/Light/EarthSurface.j3md");
    material.setTexture("GroundMap", textures.ground());
    material.setTexture("CloudsAndWaterMap", textures.cloudsAndWater());
    material.setTexture("ReliefMap", textures.relief());
    material.setFloat("SlopeRange", EarthTextures.SLOPE_RANGE);
    material.setFloat("SlopeFlat", EarthTextures.FLAT / 255f);
    material.setTexture("CitiesMap", textures.cities());
    material.setFloat("SunBrightness", sunBrightness);
    return material;
  }
}
