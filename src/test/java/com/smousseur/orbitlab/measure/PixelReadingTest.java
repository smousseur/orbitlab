package com.smousseur.orbitlab.measure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

class PixelReadingTest {

  private static final int NAVY = 0x0A1628;
  private static final int WHITE = 0xFFFFFF;

  private static BufferedImage filled(int rgb) {
    BufferedImage image = new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
    paint(image, new Rectangle(0, 0, 40, 20), rgb);
    return image;
  }

  private static void paint(BufferedImage image, Rectangle area, int rgb) {
    for (int y = area.y; y < area.y + area.height; y++) {
      for (int x = area.x; x < area.x + area.width; x++) {
        image.setRGB(x, y, rgb);
      }
    }
  }

  @Test
  void ratioGoesFromOneToTwentyOneWhateverTheOrder() {
    assertEquals(1.0, PixelReading.ratio(NAVY, NAVY), 1e-9);
    assertEquals(21.0, PixelReading.ratio(0x000000, WHITE), 1e-9);
    assertEquals(21.0, PixelReading.ratio(WHITE, 0x000000), 1e-9);
  }

  @Test
  void contrastComparesTheMostCommonColourWithThePixelThatStandsOutMost() {
    BufferedImage image = filled(NAVY);
    paint(image, new Rectangle(5, 5, 3, 8), 0x808080);
    image.setRGB(6, 6, WHITE);

    PixelReading.Contrast read = PixelReading.contrast(image, new Rectangle(0, 0, 40, 20));

    assertEquals(NAVY, read.background());
    assertEquals(WHITE, read.ink());
    assertEquals(PixelReading.ratio(NAVY, WHITE), read.ratio(), 1e-9);
  }

  @Test
  void contrastIgnoresWhatLiesOutsideTheArea() {
    BufferedImage image = filled(NAVY);
    image.setRGB(30, 10, WHITE);

    assertEquals(1.0, PixelReading.contrast(image, new Rectangle(0, 0, 20, 20)).ratio(), 1e-9);
  }

  @Test
  void inkBottomIsTheLowestRowOfTheStrokesNotOfTheirHalo() {
    BufferedImage image = filled(NAVY);
    paint(image, new Rectangle(10, 4, 4, 9), WHITE);
    paint(image, new Rectangle(10, 13, 4, 1), 0x1C2838);

    assertEquals(12, PixelReading.inkBottom(image, new Rectangle(0, 0, 40, 20)));
  }

  @Test
  void aPlainAreaHasNoInk() {
    BufferedImage image = filled(NAVY);

    assertThrows(
        IllegalStateException.class,
        () -> PixelReading.inkBottom(image, new Rectangle(0, 0, 40, 20)));
  }

  @Test
  void anAreaOffTheImageIsRefused() {
    assertThrows(
        IllegalArgumentException.class,
        () -> PixelReading.contrast(filled(NAVY), new Rectangle(50, 0, 10, 10)));
  }
}
