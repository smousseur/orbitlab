package com.smousseur.orbitlab.tools.earthtextures;

import java.util.function.DoubleUnaryOperator;
import java.util.stream.IntStream;

/** Makes a map smaller. The map closes on itself from east to west, and stops at the poles. */
enum Resampling {
  /** The mean of what each new texel covers. */
  MEAN(0.5, x -> x > -0.5 && x <= 0.5 ? 1.0 : 0.0),

  /** Keeps the finest details the new size can hold (Lanczos, three lobes). */
  SHARP(3.0, x -> Math.abs(x) < 3.0 ? sinc(x) * sinc(x / 3.0) : 0.0);

  private final double support;
  private final DoubleUnaryOperator kernel;

  Resampling(double support, DoubleUnaryOperator kernel) {
    this.support = support;
    this.kernel = kernel;
  }

  private static double sinc(double x) {
    double angle = Math.PI * x;
    return x == 0.0 ? 1.0 : Math.sin(angle) / angle;
  }

  /** Receives the values of one row of the smaller map, all bands side by side. */
  @FunctionalInterface
  interface RowSink {
    void row(int y, float[] values);
  }

  Raster reduce(Raster source, int width, int height) {
    if (width == source.width() && height == source.height()) {
      return source;
    }
    Raster reduced = Raster.blank(width, height, source.bands());
    int stride = width * source.bands();
    reduce(
        source,
        width,
        height,
        (y, values) -> {
          for (int i = 0; i < stride; i++) {
            reduced.data()[y * stride + i] = (byte) Math.clamp(Math.round(values[i]), 0, 255);
          }
        });
    return reduced;
  }

  /** Gives the rows out in no order, several at a time, before any rounding. */
  void reduce(Raster source, int width, int height, RowSink sink) {
    Taps columns = taps(source.width(), width);
    Taps rows = taps(source.height(), height);
    int bands = source.bands();
    int sourceStride = source.width() * bands;
    IntStream.range(0, height)
        .parallel()
        .forEach(
            y -> {
              float[] gathered = new float[sourceStride];
              float[] rowWeights = rows.weights[y];
              for (int k = 0; k < rowWeights.length; k++) {
                int from = Math.clamp(rows.first[y] + k, 0, source.height() - 1) * sourceStride;
                float weight = rowWeights[k];
                for (int i = 0; i < sourceStride; i++) {
                  gathered[i] += weight * (source.data()[from + i] & 0xFF);
                }
              }
              float[] values = new float[width * bands];
              for (int x = 0; x < width; x++) {
                float[] weights = columns.weights[x];
                for (int k = 0; k < weights.length; k++) {
                  int from = Math.floorMod(columns.first[x] + k, source.width()) * bands;
                  for (int band = 0; band < bands; band++) {
                    values[x * bands + band] += weights[k] * gathered[from + band];
                  }
                }
              }
              sink.row(y, values);
            });
  }

  /** For each new texel, the first of the old ones it is made of and how much each counts. */
  private record Taps(int[] first, float[][] weights) {}

  private Taps taps(int from, int to) {
    double scale = Math.max(1.0, (double) from / to);
    int[] first = new int[to];
    float[][] weights = new float[to][];
    for (int i = 0; i < to; i++) {
      double centre = (i + 0.5) * from / to;
      int low = (int) Math.floor(centre - support * scale + 0.5);
      int high = (int) Math.floor(centre + support * scale + 0.5);
      double[] raw = new double[high - low];
      double sum = 0.0;
      for (int k = 0; k < raw.length; k++) {
        raw[k] = kernel.applyAsDouble((low + k + 0.5 - centre) / scale);
        sum += raw[k];
      }
      first[i] = low;
      weights[i] = new float[raw.length];
      for (int k = 0; k < raw.length; k++) {
        weights[i][k] = (float) (raw[k] / sum);
      }
    }
    return new Taps(first, weights);
  }
}
