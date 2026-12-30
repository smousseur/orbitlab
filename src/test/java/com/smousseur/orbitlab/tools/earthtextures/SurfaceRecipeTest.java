package com.smousseur.orbitlab.tools.earthtextures;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The rules that turn the published pictures into textures, on colours read in these pictures. */
class SurfaceRecipeTest {

  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "open ocean, 2, 5, 20, 0",
    "Lake Superior, 0, 4, 7, 7",
    "Lake Victoria, 0, 8, 3, 45",
    "Lake Titicaca, 0, 2, 1, 152",
    "Bahama bank, 10, 90, 120, 0",
    "bed of weed off the Bahamas, 0, 20, 7, 0"
  })
  void itIsWater(String place, int red, int green, int blue, int elevation) {
    assertEquals(255, SurfaceRecipe.waterOf(red, green, blue, elevation));
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "Amazonia, 10, 33, 8, 3",
    "a dark forest at sea level, 12, 30, 5, 0",
    "a lake's colour in a high forest, 3, 26, 9, 60",
    "Sahara, 188, 160, 110, 12",
    "snow, 240, 240, 245, 90"
  })
  void itIsLand(String place, int red, int green, int blue, int elevation) {
    assertEquals(0, SurfaceRecipe.waterOf(red, green, blue, elevation));
  }

  /** The published picture has a pale edge there, and the last land just south of it. */
  @Test
  void onlyTheOceanLiesNorthOfTheLastLand() {
    Raster ground = Raster.blank(4, 1800, 3);
    Arrays.fill(ground.data(), (byte) 125);

    SurfaceRecipe.openTheArctic(ground);

    int row = (int) ((90 + 83.65) * 10);
    assertArrayEquals(new int[] {2, 5, 20}, colour(ground, 3, row), "north of it");
    assertArrayEquals(new int[] {2, 5, 20}, colour(ground, 0, 1799), "at the pole");
    assertArrayEquals(new int[] {125, 125, 125}, colour(ground, 3, row - 1), "the last land");
    assertArrayEquals(new int[] {125, 125, 125}, colour(ground, 0, 0), "at the other pole");
  }

  private static int[] colour(Raster ground, int x, int y) {
    return new int[] {ground.at(x, y, 0), ground.at(x, y, 1), ground.at(x, y, 2)};
  }

  /** The published ocean is nearly black: a coast must not keep a line of it. */
  @Test
  void theBlueReachesOneTexelPastTheWater() {
    Raster ground = Raster.blank(6, 3, 3);
    Raster water = Raster.blank(6, 3, 1);
    for (int y = 0; y < 3; y++) {
      water.data()[y * 6 + 1] = (byte) 255;
    }

    SurfaceRecipe.paint(ground, water);

    assertEquals(82, ground.at(1, 1, 2), "in the water");
    assertTrue(ground.at(2, 1, 2) > 40, "beside it");
    assertTrue(ground.at(0, 1, 2) > 40, "on its other side");
    assertEquals(0, ground.at(4, 1, 2), "further off");
  }

  /** The map closes on itself: what stands on the last column is next to the first. */
  @Test
  void theSlopeAcrossTheDateLineIsTheOneOfItsNeighbours() {
    int width = 2048;
    Raster elevation = Raster.blank(width, 4, 1);
    for (int y = 0; y < 4; y++) {
      elevation.data()[y * width + width - 1] = (byte) 255;
    }

    Raster slopes = SurfaceRecipe.slopes(elevation, Raster.blank(width, 4, 1));

    assertTrue(slopes.at(0, 2, 0) < 100, "down to the east of the ridge");
    assertTrue(slopes.at(width - 2, 2, 0) > 156, "up to the west of it");
    assertEquals(128, slopes.at(width - 1, 2, 0), "level on its crest");
    assertEquals(128, slopes.at(3, 2, 0), "level far from it");
  }

  @Test
  void aMapMadeSmallerClosesOnItselfToo() {
    Raster map = Raster.blank(64, 32, 1);
    for (int y = 0; y < 32; y++) {
      map.data()[y * 64] = (byte) 200;
    }

    Raster smaller = Resampling.SHARP.reduce(map, 48, 24);

    assertTrue(smaller.at(0, 12, 0) > 100);
    assertTrue(smaller.at(47, 12, 0) > 5, "the last column sees the first");
  }

  @Test
  void theMeanOfAMapIsKeptAtEachSize() {
    Raster map = Raster.blank(16, 8, 1);
    for (int i = 0; i < map.data().length; i++) {
      map.data()[i] = (byte) (i % 2 == 0 ? 40 : 60);
    }

    var levels = DdsPicture.levels(map);

    assertEquals(5, levels.size());
    for (Raster level : levels.subList(1, 5)) {
      byte[] expected = new byte[level.width() * level.height()];
      Arrays.fill(expected, (byte) 50);
      assertArrayEquals(expected, level.data(), level.width() + " wide");
    }
  }

  @Test
  void aPublishedPictureIsTurnedOver(@TempDir Path folder) throws IOException {
    BufferedImage picture = new BufferedImage(4, 2, BufferedImage.TYPE_3BYTE_BGR);
    picture.setRGB(3, 0, 0x102030);
    Path file = folder.resolve("map.png");
    ImageIO.write(picture, "png", file.toFile());

    Raster map = Raster.readNorthFirst(file, 3);

    assertEquals(0x10, map.at(3, 1, 0));
    assertEquals(0x20, map.at(3, 1, 1));
    assertEquals(0x30, map.at(3, 1, 2));
    assertEquals(0, map.at(3, 0, 0));
  }

  @Test
  void anOriginalIsNamedWhenMissingAndRefusedWhenAnother(@TempDir Path folder) throws IOException {
    IOException missing = assertThrows(IOException.class, () -> Original.CITIES.verifiedIn(folder));
    assertTrue(missing.getMessage().contains("https://assets.science.nasa.gov/"));

    Files.writeString(folder.resolve("BlackMarble_2016_3km_gray.jpg"), "something else");

    IOException other = assertThrows(IOException.class, () -> Original.CITIES.verifiedIn(folder));
    assertTrue(other.getMessage().contains("SHA-256"), other::getMessage);
  }
}
