package com.smousseur.orbitlab.ui.timeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * The background shared by the time capsule and the mission timeline. Windows pass behind the first
 * and under the second, so it must not let their text through.
 */
class CapsuleTextureTest {

  @Test
  void theInsideOfTheCapsuleIsOpaque() throws IOException {
    BufferedImage image;
    try (InputStream in =
        CapsuleTextureTest.class.getResourceAsStream("/interface/timeline/capsule.png")) {
      assertNotNull(in);
      image = ImageIO.read(in);
    }

    for (int y = 0; y < image.getHeight(); y++) {
      int first = 0;
      while (first < image.getWidth() && alpha(image, first, y) < 200) {
        first++;
      }
      int last = image.getWidth() - 1;
      while (last >= 0 && alpha(image, last, y) < 200) {
        last--;
      }
      for (int x = first; x <= last; x++) {
        assertEquals(255, alpha(image, x, y), "pixel " + x + "," + y);
      }
    }
  }

  private static int alpha(BufferedImage image, int x, int y) {
    return image.getRGB(x, y) >>> 24;
  }
}
