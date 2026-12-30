package com.smousseur.orbitlab.engine.scene.earth;

import com.github.luben.zstd.ZstdInputStream;
import com.jme3.texture.Image;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.util.Arrays;

/**
 * Reads a DDS picture packed with zstd: blocks the graphics card reads as they are, with every
 * reduced size of the picture behind the first.
 *
 * <p>jME reads DDS too, but always from the largest size and never packed. This reader unpacks as
 * it reads, so the whole file never stands in memory twice, and leaves out the sizes the graphics
 * card would refuse without unpacking them anywhere.
 */
final class PackedTexture {

  private static final int HEADER_BYTES = 128;
  private static final int MAGIC = 0x20534444;
  private static final int MAX_LEVELS = 16;

  /** The longest side whose reduced sizes, down to one texel, are {@link #MAX_LEVELS}. */
  private static final int MAX_SIDE = 1 << (MAX_LEVELS - 1);

  private PackedTexture() {}

  /**
   * @param packed the packed picture; closed on return
   * @param maxSide the longest side the picture may have
   * @param colorSpace what the values of the picture mean
   * @return the picture, from its largest size that fits
   * @throws IOException if the picture is damaged, cut short, or of a format this reader does not
   *     know
   */
  static Image read(InputStream packed, int maxSide, ColorSpace colorSpace) throws IOException {
    try (ZstdInputStream in = new ZstdInputStream(packed)) {
      return unpacked(in, maxSide, colorSpace);
    }
  }

  private static Image unpacked(InputStream in, int maxSide, ColorSpace colorSpace)
      throws IOException {
    ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
    if (in.readNBytes(header.array(), 0, HEADER_BYTES) < HEADER_BYTES
        || header.getInt(0) != MAGIC) {
      throw new IOException("Not a DDS picture");
    }
    int height = header.getInt(12);
    int width = header.getInt(16);
    int levels = header.getInt(28);
    Image.Format format = format(header.getInt(84));
    if (width <= 0
        || height <= 0
        || Math.max(width, height) > MAX_SIDE
        || levels <= 0
        || levels > MAX_LEVELS) {
      throw new IOException(
          "Not a size a picture can have: " + width + "x" + height + ", " + levels + " levels");
    }

    int[] sizes = new int[levels];
    for (int level = 0; level < levels; level++) {
      sizes[level] = levelBytes(format, width >> level, height >> level);
    }
    int first = 0;
    while (first < levels - 1 && Math.max(width, height) >> first > maxSide) {
      in.skipNBytes(sizes[first]);
      first++;
    }

    int[] kept = Arrays.copyOfRange(sizes, first, levels);
    ByteBuffer data = BufferUtils.createByteBuffer(Arrays.stream(kept).sum());
    ReadableByteChannel channel = Channels.newChannel(in);
    while (data.hasRemaining()) {
      if (channel.read(data) < 0) {
        throw new EOFException("The picture is cut short");
      }
    }
    // Only the checksum may follow: reading on compares it if the last block did not.
    if (in.read() >= 0) {
      throw new IOException("The file goes on past the picture");
    }
    data.flip();
    return new Image(
        format, Math.max(1, width >> first), Math.max(1, height >> first), data, kept, colorSpace);
  }

  private static Image.Format format(int code) throws IOException {
    return switch (code) {
      case 0x31545844 -> Image.Format.DXT1;
      case 0x31495441 -> Image.Format.RGTC1;
      case 0x32495441 -> Image.Format.RGTC2;
      default -> throw new IOException("Unknown DDS format " + Integer.toHexString(code));
    };
  }

  private static int levelBytes(Image.Format format, int width, int height) {
    int blocks = ((Math.max(1, width) + 3) / 4) * ((Math.max(1, height) + 3) / 4);
    return blocks * 16 * format.getBitsPerPixel() / 8;
  }
}
