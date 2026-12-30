package com.smousseur.orbitlab.engine.scene.earth;

import com.jme3.texture.Image;
import java.nio.ByteBuffer;

/** Reads a texel of the first level of a texture as the graphics card would. */
public final class BlockReading {

  private BlockReading() {}

  /**
   * @param latitude in degrees, north positive
   * @param longitude in degrees, east positive
   * @return the values there, 0 to 255: red, green and blue, or the one or two values of a map
   */
  public static int[] at(Image image, double latitude, double longitude) {
    int x = (int) ((longitude + 180.0) / 360.0 * image.getWidth());
    int y = (int) ((latitude + 90.0) / 180.0 * image.getHeight());
    return texel(image, x, y);
  }

  static int[] texel(Image image, int x, int y) {
    int blockBytes = image.getFormat() == Image.Format.RGTC2 ? 16 : 8;
    int block = (y / 4 * ((image.getWidth() + 3) / 4) + x / 4) * blockBytes;
    int texel = y % 4 * 4 + x % 4;
    ByteBuffer data = image.getData(0);
    return switch (image.getFormat()) {
      case DXT1 -> colour(data, block, texel);
      case RGTC1 -> new int[] {value(data, block, texel)};
      case RGTC2 -> new int[] {value(data, block, texel), value(data, block + 8, texel)};
      default -> throw new IllegalArgumentException("Not a block: " + image.getFormat());
    };
  }

  private static int[] colour(ByteBuffer data, int block, int texel) {
    int first = unsigned(data, block) | unsigned(data, block + 1) << 8;
    int second = unsigned(data, block + 2) | unsigned(data, block + 3) << 8;
    int index = unsigned(data, block + 4 + texel / 4) >> 2 * (texel % 4) & 3;
    if (first <= second && index > 1) {
      throw new IllegalStateException("A block of three colours and black");
    }
    int[] a = {first >> 11 & 31, first >> 5 & 63, first & 31};
    int[] b = {second >> 11 & 31, second >> 5 & 63, second & 31};
    int[] rgb = new int[3];
    for (int band = 0; band < 3; band++) {
      int steps = band == 1 ? 63 : 31;
      double from = a[band] * 255.0 / steps;
      double to = b[band] * 255.0 / steps;
      double along = new double[] {0.0, 1.0, 1.0 / 3.0, 2.0 / 3.0}[index];
      rgb[band] = (int) Math.round(from + (to - from) * along);
    }
    return rgb;
  }

  private static int value(ByteBuffer data, int block, int texel) {
    int first = unsigned(data, block);
    int second = unsigned(data, block + 1);
    long bits = 0;
    for (int i = 0; i < 6; i++) {
      bits |= (long) unsigned(data, block + 2 + i) << 8 * i;
    }
    int index = (int) (bits >> 3 * texel & 7);
    if (index < 2) {
      return index == 0 ? first : second;
    }
    int last = first > second ? 7 : 5;
    if (index > last) {
      return index == 6 ? 0 : 255;
    }
    return (int) Math.round(first + (second - first) * (index - 1) / (double) last);
  }

  private static int unsigned(ByteBuffer data, int at) {
    return data.get(at) & 0xFF;
  }
}
