package com.smousseur.orbitlab.tools.earthtextures;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.texture.Image;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import com.smousseur.orbitlab.engine.scene.earth.BlockReading;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** Blocks written, then read back as a graphics card reads them. */
class BlockEncoderTest {

  /** One colour of the sixteen million: a block alone names 65,536, a mix of two comes closer. */
  @Test
  void aFlatColourKeepsItsTint() {
    for (int[] colour : new int[][] {{13, 47, 82}, {0, 0, 0}, {255, 255, 255}, {200, 7, 121}}) {
      int[] back = readColour(repeated(colour))[5];
      for (int band = 0; band < 3; band++) {
        assertEquals(colour[band], back[band], 1.0, "band " + band);
      }
    }
  }

  @Test
  void aShadeFromOneColourToAnotherIsFollowed() {
    int[] shade = new int[48];
    for (int texel = 0; texel < 16; texel++) {
      shade[texel * 3] = 20 + 12 * texel;
      shade[texel * 3 + 1] = 200 - 6 * texel;
      shade[texel * 3 + 2] = 90;
    }

    int[][] back = readColour(shade);

    for (int texel = 0; texel < 16; texel++) {
      assertEquals(shade[texel * 3], back[texel][0], 34.0, "texel " + texel);
      assertEquals(shade[texel * 3 + 1], back[texel][1], 18.0, "texel " + texel);
      assertEquals(90, back[texel][2], 5.0, "texel " + texel);
    }
  }

  /** A coast: two colours in one block, neither of which may take from the other. */
  @Test
  void twoColoursStayApart() {
    int[] coast = new int[48];
    for (int texel = 0; texel < 16; texel++) {
      int[] colour = texel % 4 < 2 ? new int[] {13, 47, 82} : new int[] {214, 190, 149};
      System.arraycopy(colour, 0, coast, texel * 3, 3);
    }

    int[][] back = readColour(coast);

    for (int texel = 0; texel < 16; texel++) {
      for (int band = 0; band < 3; band++) {
        assertEquals(coast[texel * 3 + band], back[texel][band], 5.0, "texel " + texel);
      }
    }
  }

  @Test
  void aFlatValueIsExact() {
    for (int value = 0; value < 256; value++) {
      int[] values = new int[16];
      Arrays.fill(values, value);
      assertArrayEquals(values, readValues(values));
    }
  }

  /** Clear sky, thick cloud and a veil between: the two extremes are named, not approached. */
  @Test
  void zeroAndFullStayExactBesideOtherValues() {
    int[] values = {0, 0, 0, 0, 255, 255, 255, 255, 100, 104, 108, 112, 116, 120, 100, 120};

    int[] back = readValues(values);

    for (int texel = 0; texel < 8; texel++) {
      assertEquals(values[texel], back[texel]);
    }
    for (int texel = 8; texel < 16; texel++) {
      assertEquals(values[texel], back[texel], 1.0);
    }
  }

  @Test
  void aSlopeOfValuesIsFollowed() {
    int[] values = new int[16];
    for (int texel = 0; texel < 16; texel++) {
      values[texel] = 40 + 9 * texel;
    }

    int[] back = readValues(values);

    for (int texel = 0; texel < 16; texel++) {
      assertTrue(Math.abs(values[texel] - back[texel]) <= 10, "texel " + texel);
    }
  }

  private static int[] repeated(int... colour) {
    int[] block = new int[48];
    for (int i = 0; i < block.length; i++) {
      block[i] = colour[i % 3];
    }
    return block;
  }

  private static int[][] readColour(int... rgb) {
    byte[] block = new byte[BlockEncoder.BLOCK_BYTES];
    BlockEncoder.colour(rgb, block, 0);
    return read(Image.Format.DXT1, block);
  }

  private static int[] readValues(int... values) {
    byte[] block = new byte[BlockEncoder.BLOCK_BYTES];
    BlockEncoder.value(values, block, 0);
    int[][] texels = read(Image.Format.RGTC1, block);
    int[] back = new int[16];
    for (int texel = 0; texel < 16; texel++) {
      back[texel] = texels[texel][0];
    }
    return back;
  }

  private static int[][] read(Image.Format format, byte... block) {
    ByteBuffer data = BufferUtils.createByteBuffer(block);
    Image image = new Image(format, 4, 4, data, null, ColorSpace.Linear);
    int[][] texels = new int[16][];
    for (int texel = 0; texel < 16; texel++) {
      // The middle of a texel of a map 4 texels wide and high.
      double longitude = (texel % 4 + 0.5) * 90.0 - 180.0;
      double latitude = (texel / 4 + 0.5) * 45.0 - 90.0;
      texels[texel] = BlockReading.at(image, latitude, longitude);
    }
    return texels;
  }
}
