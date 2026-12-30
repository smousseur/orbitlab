package com.smousseur.orbitlab.tools.earthtextures;

import java.awt.image.BufferedImage;
import java.awt.image.ComponentSampleModel;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.nio.file.Path;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

/**
 * A map of the whole Earth held as bytes, first row southernmost, first column at 180° West.
 *
 * @param width the number of columns
 * @param height the number of rows
 * @param bands the number of values of a texel
 * @param data the values, row after row, the bands of a texel side by side
 */
record Raster(int width, int height, int bands, byte[] data) {

  Raster {
    if (data.length != width * height * bands) {
      throw new IllegalArgumentException(
          data.length + " bytes for " + width + "x" + height + "x" + bands);
    }
  }

  static Raster blank(int width, int height, int bands) {
    return new Raster(width, height, bands, new byte[width * height * bands]);
  }

  int at(int x, int y, int band) {
    return data[(y * width + x) * bands + band] & 0xFF;
  }

  /**
   * Reads a picture whose first row is the northernmost, as maps are published, and turns it over.
   *
   * @param file the picture, 8 bits a value
   * @param bands 3 for the colours, 1 for the first value of each texel: all there is to a picture
   *     in greys, whatever the number of values it is stored with
   */
  static Raster readNorthFirst(Path file, int bands) throws IOException {
    BufferedImage image = ImageIO.read(file.toFile());
    if (image == null || !(image.getRaster().getDataBuffer() instanceof DataBufferByte buffer)) {
      throw new IOException("Not a picture of 8 bits a value: " + file);
    }
    int stored = image.getRaster().getNumBands();
    if (bands > stored) {
      throw new IOException(file + " has " + stored + " values a texel, not " + bands);
    }
    // A decoder is free to lay the colours out as blue, green, red.
    int[] order = ((ComponentSampleModel) image.getSampleModel()).getBandOffsets();
    int width = image.getWidth();
    int height = image.getHeight();
    byte[] source = buffer.getData();
    Raster raster = blank(width, height, bands);
    IntStream.range(0, height)
        .parallel()
        .forEach(
            y -> {
              int to = y * width * bands;
              int from = (height - 1 - y) * width * stored;
              for (int x = 0; x < width; x++) {
                for (int band = 0; band < bands; band++) {
                  raster.data[to + x * bands + band] = source[from + x * stored + order[band]];
                }
              }
            });
    return raster;
  }
}
