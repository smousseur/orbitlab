package com.smousseur.orbitlab.engine.scene.earth;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The textures the application is delivered with, read as it reads them and asked about places
 * everyone knows: a map turned over, mirrored or shifted answers for somewhere else.
 */
class EarthTexturesTest {

  private static EarthTextures textures;

  @BeforeAll
  static void readThem() throws IOException {
    textures = EarthTextures.read(assets(), 16384);
  }

  @AfterAll
  static void letThemGo() {
    release(textures);
  }

  /** 200 MB outside the heap, which nothing would give back before the end of the suite. */
  private static void release(EarthTextures textures) {
    for (Texture texture :
        List.of(
            textures.ground(), textures.cloudsAndWater(), textures.relief(), textures.cities())) {
      BufferUtils.destroyDirectBuffer(texture.getImage().getData(0));
    }
  }

  private static AssetManager assets() {
    AssetManager assets = new DesktopAssetManager();
    assets.registerLocator("/", ClasspathLocator.class);
    return assets;
  }

  @Test
  void eachHasItsSizeItsFormatAndTheMeaningOfItsValues() {
    assertPicture(textures.ground(), 16384, 15, Image.Format.DXT1, ColorSpace.sRGB);
    assertPicture(textures.cloudsAndWater(), 8192, 14, Image.Format.RGTC2, ColorSpace.Linear);
    assertPicture(textures.relief(), 8192, 14, Image.Format.RGTC2, ColorSpace.Linear);
    assertPicture(textures.cities(), 8192, 14, Image.Format.RGTC1, ColorSpace.Linear);
  }

  private static void assertPicture(
      Texture texture, int width, int levels, Image.Format format, ColorSpace colorSpace) {
    Image image = texture.getImage();
    assertEquals(width, image.getWidth(), texture::getName);
    assertEquals(width / 2, image.getHeight(), texture::getName);
    assertEquals(levels, image.getMipMapSizes().length, texture::getName);
    assertEquals(format, image.getFormat(), texture::getName);
    assertEquals(colorSpace, image.getColorSpace(), texture::getName);
    assertEquals(Texture.WrapMode.Repeat, texture.getWrap(Texture.WrapAxis.S));
    assertEquals(Texture.WrapMode.EdgeClamp, texture.getWrap(Texture.WrapAxis.T));
    assertEquals(Texture.MinFilter.Trilinear, texture.getMinFilter());
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "Pacific, 0, -150",
    "North Atlantic, 45, -35",
    "Indian Ocean, -30, 80",
    "Arctic Ocean, 75, -5",
    "Date line far north, 86, 179.98",
    "Date line farther north, 88, 179.98",
    "North Pole, 89.99, 120",
    "Mediterranean, 34, 20",
    "Lake Superior, 47.7, -87.5",
    "Lake Michigan, 43.5, -87",
    "Lake Victoria, -1, 33",
    "Lake Tanganyika, -6.5, 29.6",
    "Lake Baikal, 53.5, 108",
    "Lake Titicaca, -15.8, -69.4",
    "Great Bahama Bank, 24.2, -77.5"
  })
  void itIsWater(String place, double latitude, double longitude) {
    int[] value = BlockReading.at(textures.cloudsAndWater().getImage(), latitude, longitude);

    assertTrue(value[1] > 230, () -> place + " is water at " + value[1]);
    assertArrayEquals(
        new int[] {EarthTextures.FLAT, EarthTextures.FLAT},
        BlockReading.at(textures.relief().getImage(), latitude, longitude),
        () -> place + " is level");
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "Sahara, 23, 10",
    "Amazonia, -4, -64",
    "Congo, 0, 22",
    "Siberia, 62, 100",
    "Australia, -25, 133",
    "Tibet, 33, 88",
    "Greenland, 72, -40",
    "Alps, 46.6, 10.5",
    "Iceland's lava, 64.9, -17",
    "Everglades, 25.9, -80.9"
  })
  void itIsLand(String place, double latitude, double longitude) {
    int[] value = BlockReading.at(textures.cloudsAndWater().getImage(), latitude, longitude);

    assertTrue(value[1] < 25, () -> place + " is water at " + value[1]);
  }

  /** The blue that was chosen for it, to the unit. */
  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "Pacific, 0, -150",
    "Date line far north, 86, 179.98",
    "Date line farther north, 88, 179.98",
    "North Pole, 89.99, 120"
  })
  void theOpenOceanHasOneColour(String place, double latitude, double longitude) {
    int[] ocean = BlockReading.at(textures.ground().getImage(), latitude, longitude);

    int[] chosen = {13, 47, 82};
    for (int band = 0; band < 3; band++) {
      assertEquals(chosen[band], ocean[band], 1.0, place + ", band " + band);
    }
  }

  @Test
  void theGroundHasTheColoursOfItsPlaces() {
    int[] sahara = BlockReading.at(textures.ground().getImage(), 23, 10);
    int[] amazonia = BlockReading.at(textures.ground().getImage(), -4, -64);
    int[] greenland = BlockReading.at(textures.ground().getImage(), 72, -40);

    assertTrue(sahara[0] > 180 && sahara[0] > sahara[2] + 30, "sand");
    assertTrue(amazonia[1] > amazonia[0] && amazonia[1] > amazonia[2] && amazonia[1] < 90, "trees");
    assertTrue(greenland[0] > 220 && greenland[2] > 220, "ice");
  }

  /** The Ganges plain rises north into the Himalaya, and the Pacific coast east into the Andes. */
  @Test
  void theSlopesPointWhereTheGroundRises() {
    assertTrue(meanSlope(27.2, 28.2, 84, 88)[1] > 0.02, "north into the Himalaya");
    assertTrue(meanSlope(46.2, 47, 7, 9)[1] < 0, "south into the Alps from the Swiss plateau");
    assertTrue(meanSlope(-24, -20, -70, -68)[0] > 0.01, "east into the Andes");
    assertTrue(meanSlope(-24, -20, -66, -64.5)[0] < -0.005, "west into the Andes");
  }

  private static double[] meanSlope(double south, double north, double west, double east) {
    double[] sum = new double[2];
    int count = 0;
    for (double latitude = south; latitude < north; latitude += 0.05) {
      for (double longitude = west; longitude < east; longitude += 0.05) {
        int[] value = BlockReading.at(textures.relief().getImage(), latitude, longitude);
        for (int band = 0; band < 2; band++) {
          sum[band] += (value[band] - EarthTextures.FLAT) * EarthTextures.SLOPE_RANGE / 127.0;
        }
        count++;
      }
    }
    return new double[] {sum[0] / count, sum[1] / count};
  }

  @Test
  void theCitiesShineAndTheRestDoesNot() {
    for (double[] city : List.of(place(48.86, 2.35), place(35.7, 139.7), place(-23.55, -46.63))) {
      assertTrue(light(city) > 200, () -> city[0] + ", " + city[1] + ": " + light(city));
    }
    // Drawn as it is, the faintest glow would be a haze over the oceans and the deserts at night.
    for (double[] dark : List.of(place(0, -150), place(23, 10), place(-4, -64), place(-80, 60))) {
      assertEquals(0, light(dark), () -> dark[0] + ", " + dark[1]);
    }
  }

  private static double[] place(double latitude, double longitude) {
    return new double[] {latitude, longitude};
  }

  private static int light(double... place) {
    return BlockReading.at(textures.cities().getImage(), place[0], place[1])[0];
  }

  /** Past 78° the published clouds are the ice caps, which the ground already shows. */
  @Test
  void theIceCapsAreNotClouds() {
    for (double longitude = -180; longitude < 180; longitude += 5) {
      Image clouds = textures.cloudsAndWater().getImage();
      assertEquals(0, BlockReading.at(clouds, -80, longitude)[0]);
      assertEquals(0, BlockReading.at(clouds, 80, longitude)[0]);
    }
  }

  /** A card that stops at 8192 gets the same ground, half as fine, and the rest untouched. */
  @Test
  void aCardThatRefusesTheGroundGetsItAtHalfItsSize() throws IOException {
    EarthTextures smaller = EarthTextures.read(assets(), 8192);

    assertPicture(smaller.ground(), 8192, 14, Image.Format.DXT1, ColorSpace.sRGB);
    assertPicture(smaller.relief(), 8192, 14, Image.Format.RGTC2, ColorSpace.Linear);
    assertTrue(BlockReading.at(smaller.ground().getImage(), 23, 10)[0] > 180, "sand");
    release(smaller);
  }

  /** Without it, a file damaged on its way would be drawn instead of refused. */
  @Test
  void eachFileCarriesItsChecksum() throws IOException {
    for (String file :
        List.of(
            EarthTextures.GROUND,
            EarthTextures.CLOUDS_AND_WATER,
            EarthTextures.RELIEF,
            EarthTextures.CITIES)) {
      try (InputStream in =
          EarthTextures.class.getResourceAsStream("/" + EarthTextures.DIRECTORY + file)) {
        // The fifth byte of a zstd file says what it carries, its third bit a checksum.
        assertEquals(4, in.readNBytes(5)[4] & 4, file);
      }
    }
  }

  @Test
  void aMissingPictureIsNamed() {
    FileNotFoundException missing =
        assertThrows(
            FileNotFoundException.class, () -> EarthTextures.read(new DesktopAssetManager(), 8192));

    assertTrue(missing.getMessage().contains(EarthTextures.GROUND), missing::getMessage);
  }
}
