package com.smousseur.orbitlab.engine.scene.earth;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.github.luben.zstd.ZstdCompressCtx;
import com.jme3.texture.Image;
import com.jme3.texture.image.ColorSpace;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** Reading a small picture of 16 by 8 texels and four sizes, whose blocks tell their size. */
class PackedTextureTest {

  private static final int WIDTH = 16;
  private static final int HEIGHT = 8;
  private static final int[] BLOCKS = {8, 2, 1, 1, 1};

  @Test
  void itComesBackWholeWithAllItsSizes() throws IOException {
    Image image = read(packed(picture("DXT1", 8)), WIDTH);

    assertEquals(Image.Format.DXT1, image.getFormat());
    assertEquals(ColorSpace.Linear, image.getColorSpace());
    assertEquals(WIDTH, image.getWidth());
    assertEquals(HEIGHT, image.getHeight());
    assertArrayEquals(new int[] {64, 16, 8, 8, 8}, image.getMipMapSizes());
    assertEquals(104, image.getData(0).remaining());
    assertEquals(0, image.getData(0).get(0));
    assertEquals(1, image.getData(0).get(64));
  }

  /** A block of two values takes sixteen bytes, where one of a colour or of one value takes 8. */
  @Test
  void eachFormatHasItsOwnBlocks() throws IOException {
    assertEquals(Image.Format.RGTC1, read(packed(picture("ATI1", 8)), WIDTH).getFormat());

    Image twoValues = read(packed(picture("ATI2", 16)), WIDTH);
    assertEquals(Image.Format.RGTC2, twoValues.getFormat());
    assertArrayEquals(new int[] {128, 32, 16, 16, 16}, twoValues.getMipMapSizes());
  }

  @Test
  void aCardThatRefusesTheFirstSizeGetsTheNext() throws IOException {
    Image image = read(packed(picture("DXT1", 8)), WIDTH - 1);

    assertEquals(WIDTH / 2, image.getWidth());
    assertEquals(HEIGHT / 2, image.getHeight());
    assertArrayEquals(new int[] {16, 8, 8, 8}, image.getMipMapSizes());
    assertEquals(1, image.getData(0).get(0), "the second size comes first");
  }

  @Test
  void aCardThatRefusesNearlyAllGetsTheSmallest() throws IOException {
    Image image = read(packed(picture("DXT1", 8)), 0);

    assertEquals(1, image.getWidth());
    assertEquals(1, image.getHeight());
    assertEquals(4, image.getData(0).get(0));
  }

  @Test
  void aFileCutShortIsRefused() {
    byte[] whole = packed(picture("DXT1", 8));

    assertRefused(Arrays.copyOf(whole, whole.length - 6));
    assertRefused(packed(Arrays.copyOf(picture("DXT1", 8), 200)));
    assertRefused(new byte[0]);
  }

  /** The picture is whole and only its checksum is wrong: it stands past the last byte read. */
  @Test
  void aWrongChecksumIsRefused() {
    byte[] damaged = packed(picture("DXT1", 8));
    damaged[damaged.length - 1] ^= 1;

    assertRefused(damaged);
  }

  @Test
  void whatIsNotSuchAPictureIsRefused() {
    assertRefused("not packed at all".getBytes(StandardCharsets.US_ASCII));
    assertRefused(packed(new byte[400]));
    assertRefused(packed(picture("DXT5", 16)));
    byte[] longer = picture("DXT1", 8);
    assertRefused(packed(Arrays.copyOf(longer, longer.length + 8)));
  }

  /** The width stands at the seventeenth byte: this one is of two thousand million texels. */
  @Test
  void aSizeNoPictureHasIsRefusedBeforeRoomIsMadeForIt() {
    byte[] damaged = picture("DXT1", 8);
    damaged[19] = 0x7f;

    IOException refused = assertThrows(IOException.class, () -> read(packed(damaged), WIDTH));
    assertTrue(refused.getMessage().startsWith("Not a size"), refused::getMessage);
  }

  private static void assertRefused(byte[] file) {
    assertThrows(IOException.class, () -> read(file, WIDTH));
  }

  private static Image read(byte[] file, int maxSide) throws IOException {
    return PackedTexture.read(new ByteArrayInputStream(file), maxSide, ColorSpace.Linear);
  }

  private static byte[] packed(byte[] file) {

    try (ZstdCompressCtx context = new ZstdCompressCtx()) {
      return context.setChecksum(true).setLevel(3).compress(file);
    }
  }

  /** Every byte of a size is its rank: 0 for the largest. */
  private static byte[] picture(String format, int blockBytes) {
    ByteBuffer file =
        ByteBuffer.allocate(128 + Arrays.stream(BLOCKS).sum() * blockBytes)
            .order(ByteOrder.LITTLE_ENDIAN);
    file.put("DDS ".getBytes(StandardCharsets.US_ASCII)).putInt(124).putInt(0x000A1007);
    file.putInt(HEIGHT).putInt(WIDTH).putInt(BLOCKS[0] * blockBytes).putInt(0);
    file.putInt(BLOCKS.length).position(76).putInt(32).putInt(4);
    file.put(format.getBytes(StandardCharsets.US_ASCII)).position(128);
    for (int level = 0; level < BLOCKS.length; level++) {
      for (int i = 0; i < BLOCKS[level] * blockBytes; i++) {
        file.put((byte) level);
      }
    }
    return file.array();
  }
}
