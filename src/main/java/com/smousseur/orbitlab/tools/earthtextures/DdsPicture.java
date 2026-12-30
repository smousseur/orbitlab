package com.smousseur.orbitlab.tools.earthtextures;

import com.github.luben.zstd.ZstdOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * A map as the blocks of a graphics card, with all its reduced sizes, in a DDS file packed with
 * zstd.
 */
final class DdsPicture {

  private static final int HEADER_BYTES = 128;
  private static final int PACKING_LEVEL = 19;

  /** Fixed, not the machine's: the cuts between workers are written in the file. */
  private static final int PACKING_WORKERS = 4;

  private static final int CAPS_HEIGHT_WIDTH_FORMAT_LEVELS_SIZE = 0x000A1007;
  private static final int COMPLEX_TEXTURE_WITH_LEVELS = 0x00401008;

  private DdsPicture() {}

  /**
   * @return the map and each half of the one before, down to a single texel
   */
  static List<Raster> levels(Raster full) {
    List<Raster> levels = new ArrayList<>(List.of(full));
    Raster last = full;
    while (last.width() > 1 || last.height() > 1) {
      last =
          Resampling.MEAN.reduce(
              last, Math.max(1, last.width() / 2), Math.max(1, last.height() / 2));
      levels.add(last);
    }
    return levels;
  }

  /**
   * @param levels the map from its full size down; three bands make a colour, one or two are kept
   *     as values
   */
  static void write(List<Raster> levels, Path file) throws IOException {
    try (OutputStream out = Files.newOutputStream(file);
        ZstdOutputStream packed = new ZstdOutputStream(out, PACKING_LEVEL)) {
      packed.setWorkers(PACKING_WORKERS);
      packed.setChecksum(true);
      packed.write(header(levels));
      for (Raster level : levels) {
        packed.write(blocks(level));
      }
    }
  }

  private static byte[] header(List<Raster> levels) {
    Raster full = levels.getFirst();
    String format =
        switch (full.bands()) {
          case 1 -> "ATI1";
          case 2 -> "ATI2";
          default -> "DXT1";
        };
    return ByteBuffer.allocate(HEADER_BYTES)
        .order(ByteOrder.LITTLE_ENDIAN)
        .put("DDS ".getBytes(StandardCharsets.US_ASCII))
        .putInt(124)
        .putInt(CAPS_HEIGHT_WIDTH_FORMAT_LEVELS_SIZE)
        .putInt(full.height())
        .putInt(full.width())
        .putInt(blockCount(full) * blockBytes(full))
        .putInt(0)
        .putInt(levels.size())
        .position(76)
        .putInt(32)
        .putInt(4)
        .put(format.getBytes(StandardCharsets.US_ASCII))
        .position(108)
        .putInt(COMPLEX_TEXTURE_WITH_LEVELS)
        .array();
  }

  static byte[] blocks(Raster level) {
    int across = (level.width() + 3) / 4;
    int size = blockBytes(level);
    byte[] blocks = new byte[blockCount(level) * size];
    IntStream.range(0, (level.height() + 3) / 4)
        .parallel()
        .forEach(
            row -> {
              int[] colours = new int[3 * BlockEncoder.TEXELS];
              int[] values = new int[BlockEncoder.TEXELS];
              for (int column = 0; column < across; column++) {
                int at = (row * across + column) * size;
                if (level.bands() == 3) {
                  gather(level, column, row, 0, 3, colours);
                  BlockEncoder.colour(colours, blocks, at);
                } else {
                  for (int band = 0; band < level.bands(); band++) {
                    gather(level, column, row, band, 1, values);
                    BlockEncoder.value(values, blocks, at + band * BlockEncoder.BLOCK_BYTES);
                  }
                }
              }
            });
    return blocks;
  }

  /** The last sizes are smaller than a block: their edge fills what is left of it. */
  private static void gather(
      Raster level, int column, int row, int firstBand, int bands, int[] into) {
    for (int texel = 0; texel < BlockEncoder.TEXELS; texel++) {
      int x = Math.min(column * 4 + texel % 4, level.width() - 1);
      int y = Math.min(row * 4 + texel / 4, level.height() - 1);
      for (int band = 0; band < bands; band++) {
        into[texel * bands + band] = level.at(x, y, firstBand + band);
      }
    }
  }

  private static int blockCount(Raster level) {
    return (level.width() + 3) / 4 * ((level.height() + 3) / 4);
  }

  private static int blockBytes(Raster level) {
    return level.bands() == 2 ? 2 * BlockEncoder.BLOCK_BYTES : BlockEncoder.BLOCK_BYTES;
  }
}
