package com.smousseur.orbitlab.engine.scene.earth;

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

/**
 * The four pictures the surface of the Earth is drawn from, made by {@code ./gradlew
 * earthTextures}.
 *
 * <p>All four are equirectangular and share one layout: the first row is the southernmost, the
 * first column starts at 180° West, and longitude grows with the column. That is the unwrap of the
 * Earth's globe, so a texture coordinate reads the same place in each of them.
 *
 * @param ground the colour of the ground and of the ocean, without a cloud or a shadow
 * @param cloudsAndWater red: how much of the ground a cloud hides; green: how much of the texel is
 *     water
 * @param relief red: the slope towards the east; green: the slope towards the north. A slope is a
 *     rise over a distance, {@link #SLOPE_RANGE} at the byte 255 and zero at {@link #FLAT}
 * @param cities how bright the ground's own lights are at night
 */
public record EarthTextures(
    Texture ground, Texture cloudsAndWater, Texture relief, Texture cities) {

  /** Where the pictures live among the assets. */
  public static final String DIRECTORY = "textures/earth/";

  /** File of {@link #ground}, {@value #GROUND_WIDTH} texels wide. */
  public static final String GROUND = "ground.dds.zst";

  /** Width of {@link #ground}, the most a texture can have on nearly every graphics card. */
  public static final int GROUND_WIDTH = 16_384;

  /** File of {@link #cloudsAndWater}, 8192 texels wide. */
  public static final String CLOUDS_AND_WATER = "clouds-water.dds.zst";

  /** File of {@link #relief}, 8192 texels wide. */
  public static final String RELIEF = "relief.dds.zst";

  /** File of {@link #cities}, 8192 texels wide. */
  public static final String CITIES = "cities.dds.zst";

  /**
   * The steepest slope {@link #relief} holds, either way. At this size 0.003 % of the globe is
   * steeper; at half of it, 4 to 6 % of the slopes of the great ranges were cut.
   */
  public static final float SLOPE_RANGE = 0.30f;

  /** The byte of a flat ground in {@link #relief}: a sea has to come out exactly level. */
  public static final int FLAT = 128;

  public EarthTextures {
    Objects.requireNonNull(ground, "ground");
    Objects.requireNonNull(cloudsAndWater, "cloudsAndWater");
    Objects.requireNonNull(relief, "relief");
    Objects.requireNonNull(cities, "cities");
  }

  /**
   * Reads the four pictures. Takes a few tenths of a second and touches nothing shared: meant for a
   * loading thread.
   *
   * @param assets where the pictures are found
   * @param maxSide the widest texture the graphics card accepts; a wider picture comes back at the
   *     largest of its reduced sizes that fits
   * @return the pictures, not yet sent to the graphics card
   * @throws IOException if one of them is missing or damaged
   */
  public static EarthTextures read(AssetManager assets, int maxSide) throws IOException {
    return new EarthTextures(
        texture(assets, GROUND, maxSide, ColorSpace.sRGB),
        texture(assets, CLOUDS_AND_WATER, maxSide, ColorSpace.Linear),
        texture(assets, RELIEF, maxSide, ColorSpace.Linear),
        texture(assets, CITIES, maxSide, ColorSpace.Linear));
  }

  private static Texture texture(
      AssetManager assets, String file, int maxSide, ColorSpace colorSpace) throws IOException {
    AssetInfo info = assets.locateAsset(new AssetKey<>(DIRECTORY + file));
    if (info == null) {
      throw new FileNotFoundException(DIRECTORY + file);
    }
    try (InputStream in = info.openStream()) {
      Texture texture = new Texture2D(PackedTexture.read(in, maxSide, colorSpace));
      texture.setName(DIRECTORY + file);
      // The map closes on itself from east to west; past a pole there is only the pole.
      texture.setWrap(Texture.WrapAxis.S, Texture.WrapMode.Repeat);
      texture.setWrap(Texture.WrapAxis.T, Texture.WrapMode.EdgeClamp);
      texture.setMinFilter(Texture.MinFilter.Trilinear);
      texture.setMagFilter(Texture.MagFilter.Bilinear);
      return texture;
    } catch (IOException damaged) {
      throw new IOException("Cannot read " + DIRECTORY + file, damaged);
    }
  }
}
