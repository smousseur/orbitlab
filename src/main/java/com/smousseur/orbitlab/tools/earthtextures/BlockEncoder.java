package com.smousseur.orbitlab.tools.earthtextures;

import java.util.Arrays;

/**
 * Writes squares of 4 by 4 texels as the blocks of 8 bytes graphics cards read: BC1, also called
 * DXT1, for a colour, and BC4 for a single value.
 *
 * <p>A block holds two values and, for each texel, how far it stands between them. Everything here
 * is about choosing these two.
 */
final class BlockEncoder {

  static final int TEXELS = 16;
  static final int BLOCK_BYTES = 8;

  private static final int FITTING_ROUNDS = 3;

  /** Where each index of a colour block stands, from its first colour (0) to its second (1). */
  private static final double[] COLOUR_STEPS = {0.0, 1.0, 1.0 / 3.0, 2.0 / 3.0};

  /** For each byte, the two 5-bit values whose mix, a third of the way, comes closest to it. */
  private static final int[][] FLAT_5 = flatPairs(31);

  private static final int[][] FLAT_6 = flatPairs(63);

  private BlockEncoder() {}

  /**
   * @param rgb the 16 colours, row after row
   */
  static void colour(int[] rgb, byte[] out, int at) {
    if (isFlat(rgb)) {
      flatColour(rgb, out, at);
      return;
    }
    double[] ends = farthestAlongTheMainAxis(rgb);
    int[] indices = new int[TEXELS];
    int[] best = new int[TEXELS];
    int bestFirst = 0;
    int bestSecond = 0;
    double bestError = Double.MAX_VALUE;
    for (int round = 0; round < FITTING_ROUNDS; round++) {
      int first = packed(ends, 0);
      int second = packed(ends, 3);
      double error = nearest(rgb, first, second, indices);
      if (error < bestError) {
        bestError = error;
        bestFirst = first;
        bestSecond = second;
        System.arraycopy(indices, 0, best, 0, TEXELS);
      }
      if (!refit(rgb, indices, ends)) {
        break;
      }
    }
    writeColour(bestFirst, bestSecond, best, out, at);
  }

  private static boolean isFlat(int[] rgb) {
    for (int i = 3; i < rgb.length; i++) {
      if (rgb[i] != rgb[i - 3]) {
        return false;
      }
    }
    return true;
  }

  /**
   * One colour rarely falls on one of the 65,536 a block can name: a mix of two of them comes
   * closer. The open ocean is one colour, and would otherwise turn greener than it was painted.
   */
  private static void flatColour(int[] rgb, byte[] out, int at) {
    int first = FLAT_5[rgb[0]][0] << 11 | FLAT_6[rgb[1]][0] << 5 | FLAT_5[rgb[2]][0];
    int second = FLAT_5[rgb[0]][1] << 11 | FLAT_6[rgb[1]][1] << 5 | FLAT_5[rgb[2]][1];
    int[] indices = new int[TEXELS];
    Arrays.fill(indices, 2);
    writeColour(first, second, indices, out, at);
  }

  private static int[][] flatPairs(int steps) {
    int[][] pairs = new int[256][];
    for (int value = 0; value < 256; value++) {
      double closest = Double.MAX_VALUE;
      for (int first = 0; first <= steps; first++) {
        for (int second = 0; second <= steps; second++) {
          double mix = (2.0 * expanded(first, steps) + expanded(second, steps)) / 3.0;
          // Cards round the mix in their own way: the closer the two, the less it shows.
          double error = Math.abs(mix - value) + 0.01 * Math.abs(first - second);
          if (error < closest) {
            closest = error;
            pairs[value] = new int[] {first, second};
          }
        }
      }
    }
    return pairs;
  }

  private static int expanded(int value, int steps) {
    return steps == 31 ? value << 3 | value >> 2 : value << 2 | value >> 4;
  }

  private static double[] farthestAlongTheMainAxis(int[] rgb) {
    double[] mean = new double[3];
    for (int i = 0; i < rgb.length; i++) {
      mean[i % 3] += rgb[i] / (double) TEXELS;
    }
    double[][] spread = new double[3][3];
    for (int texel = 0; texel < TEXELS; texel++) {
      for (int a = 0; a < 3; a++) {
        for (int b = 0; b < 3; b++) {
          spread[a][b] += (rgb[texel * 3 + a] - mean[a]) * (rgb[texel * 3 + b] - mean[b]);
        }
      }
    }
    // Starts from the band that varies most: a fixed start can stand square to the axis.
    int widest = 0;
    for (int band = 1; band < 3; band++) {
      if (spread[band][band] > spread[widest][widest]) {
        widest = band;
      }
    }
    double[] axis = spread[widest].clone();
    for (int turn = 0; turn < 8; turn++) {
      double[] next = new double[3];
      double longest = 0.0;
      for (int a = 0; a < 3; a++) {
        next[a] = spread[a][0] * axis[0] + spread[a][1] * axis[1] + spread[a][2] * axis[2];
        longest = Math.max(longest, Math.abs(next[a]));
      }
      for (int a = 0; a < 3; a++) {
        axis[a] = next[a] / longest;
      }
    }
    int lowest = 0;
    int highest = 0;
    double low = Double.MAX_VALUE;
    double high = -Double.MAX_VALUE;
    for (int texel = 0; texel < TEXELS; texel++) {
      double along = 0.0;
      for (int band = 0; band < 3; band++) {
        along += rgb[texel * 3 + band] * axis[band];
      }
      if (along < low) {
        low = along;
        lowest = texel;
      }
      if (along > high) {
        high = along;
        highest = texel;
      }
    }
    double[] ends = new double[6];
    for (int band = 0; band < 3; band++) {
      ends[band] = rgb[highest * 3 + band];
      ends[3 + band] = rgb[lowest * 3 + band];
    }
    return ends;
  }

  private static int packed(double[] ends, int at) {
    return quantized(ends[at], 31) << 11
        | quantized(ends[at + 1], 63) << 5
        | quantized(ends[at + 2], 31);
  }

  private static int quantized(double value, int steps) {
    return Math.clamp(Math.round(value * steps / 255.0), 0, steps);
  }

  private static void unpack(int colour, double[] to, int at) {
    to[at] = expanded(colour >> 11 & 31, 31);
    to[at + 1] = expanded(colour >> 5 & 63, 63);
    to[at + 2] = expanded(colour & 31, 31);
  }

  private static double nearest(int[] rgb, int first, int second, int[] indices) {
    double[] ends = new double[6];
    unpack(first, ends, 0);
    unpack(second, ends, 3);
    double total = 0.0;
    for (int texel = 0; texel < TEXELS; texel++) {
      double closest = Double.MAX_VALUE;
      for (int index = 0; index < 4; index++) {
        double error = 0.0;
        for (int band = 0; band < 3; band++) {
          double value = ends[band] + (ends[3 + band] - ends[band]) * COLOUR_STEPS[index];
          double off = value - rgb[texel * 3 + band];
          error += off * off;
        }
        if (error < closest) {
          closest = error;
          indices[texel] = index;
        }
      }
      total += closest;
    }
    return total;
  }

  /** Moves the two colours to where the texels, kept at their steps, would best have them. */
  private static boolean refit(int[] rgb, int[] indices, double[] ends) {
    double aa = 0.0;
    double ab = 0.0;
    double bb = 0.0;
    double[] a = new double[3];
    double[] b = new double[3];
    for (int texel = 0; texel < TEXELS; texel++) {
      double toSecond = COLOUR_STEPS[indices[texel]];
      double toFirst = 1.0 - toSecond;
      aa += toFirst * toFirst;
      ab += toFirst * toSecond;
      bb += toSecond * toSecond;
      for (int band = 0; band < 3; band++) {
        a[band] += toFirst * rgb[texel * 3 + band];
        b[band] += toSecond * rgb[texel * 3 + band];
      }
    }
    double determinant = aa * bb - ab * ab;
    if (determinant < 1e-9) {
      return false;
    }
    for (int band = 0; band < 3; band++) {
      ends[band] = (a[band] * bb - b[band] * ab) / determinant;
      ends[3 + band] = (b[band] * aa - a[band] * ab) / determinant;
    }
    return true;
  }

  /**
   * The order of the two colours is a switch: only with the larger first does a block mix four
   * colours rather than three and black. Two equal colours leave the indices nothing to say.
   */
  private static void writeColour(int first, int second, int[] indices, byte[] out, int at) {
    int swap = first < second ? 1 : 0;
    int large = Math.max(first, second);
    int small = Math.min(first, second);
    out[at] = (byte) large;
    out[at + 1] = (byte) (large >> 8);
    out[at + 2] = (byte) small;
    out[at + 3] = (byte) (small >> 8);
    int bits = 0;
    if (large != small) {
      for (int texel = 0; texel < TEXELS; texel++) {
        bits |= (indices[texel] ^ swap) << 2 * texel;
      }
    }
    for (int i = 0; i < 4; i++) {
      out[at + 4 + i] = (byte) (bits >> 8 * i);
    }
  }

  /**
   * @param values the 16 values, row after row
   */
  static void value(int[] values, byte[] out, int at) {
    int low = 255;
    int high = 0;
    int innerLow = 255;
    int innerHigh = 0;
    for (int value : values) {
      low = Math.min(low, value);
      high = Math.max(high, value);
      if (value > 0 && value < 255) {
        innerLow = Math.min(innerLow, value);
        innerHigh = Math.max(innerHigh, value);
      }
    }
    int[] eight = new int[TEXELS];
    double eightError = nearestValues(values, high, low, eight);
    int[] six = new int[TEXELS];
    double sixError =
        innerLow <= innerHigh ? nearestValues(values, innerLow, innerHigh, six) : Double.MAX_VALUE;
    if (sixError < eightError) {
      writeValue(innerLow, innerHigh, six, out, at);
    } else {
      writeValue(high, low, eight, out, at);
    }
  }

  /** With the larger first a block has eight steps; otherwise six, and 0 and 255 besides. */
  private static double nearestValues(int[] values, int first, int second, int[] indices) {
    double[] steps = new double[8];
    steps[0] = first;
    steps[1] = second;
    int last = first > second ? 7 : 5;
    for (int i = 1; i < last; i++) {
      steps[i + 1] = first + (second - first) * (double) i / last;
    }
    if (last == 5) {
      steps[6] = 0;
      steps[7] = 255;
    }
    double total = 0.0;
    for (int texel = 0; texel < TEXELS; texel++) {
      double closest = Double.MAX_VALUE;
      for (int index = 0; index < 8; index++) {
        double off = steps[index] - values[texel];
        if (off * off < closest) {
          closest = off * off;
          indices[texel] = index;
        }
      }
      total += closest;
    }
    return total;
  }

  private static void writeValue(int first, int second, int[] indices, byte[] out, int at) {
    out[at] = (byte) first;
    out[at + 1] = (byte) second;
    long bits = 0;
    for (int texel = 0; texel < TEXELS; texel++) {
      bits |= (long) indices[texel] << 3 * texel;
    }
    for (int i = 0; i < 6; i++) {
      out[at + 2 + i] = (byte) (bits >> 8 * i);
    }
  }
}
