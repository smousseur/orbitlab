package com.smousseur.orbitlab.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.system.Platform;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Which systems are given an icon for the window, and what happens when it cannot be read. */
class WindowIconTest {

  private static final String IMAGES = "/interface/brand/orbitlab-";

  @ParameterizedTest
  @EnumSource(
      value = Platform.Os.class,
      names = {"Windows", "Linux"})
  void windowsAndLinuxAreGivenEverySize(Platform.Os os) {
    BufferedImage[] icons = WindowIcon.images(os, IMAGES).orElseThrow();

    assertEquals(WindowIcon.SIDES.size(), icons.length);
    for (int i = 0; i < icons.length; i++) {
      BufferedImage icon = icons[i];
      int side = WindowIcon.SIDES.get(i);
      assertEquals(side, icon.getWidth());
      assertEquals(side, icon.getHeight());
      assertEquals(BufferedImage.TYPE_INT_ARGB_PRE, icon.getType());
      assertEquals(0, icon.getRGB(0, 0) >>> 24, "the corner shows what is behind");
      assertEquals(255, icon.getRGB(side / 2, side / 2) >>> 24, "the heart is full");
    }
  }

  /** GLFW refuses an icon there, and jME stops the application on its refusal. */
  @ParameterizedTest
  @EnumSource(
      value = Platform.Os.class,
      names = {"Windows", "Linux"},
      mode = EnumSource.Mode.EXCLUDE)
  void noOtherSystemIsGivenOne(Platform.Os os) {
    assertTrue(WindowIcon.images(os, IMAGES).isEmpty());
  }

  @Test
  void anImageThatIsMissingLeavesTheWindowWithoutIcon() {
    assertTrue(WindowIcon.images(Platform.Os.Windows, "/interface/brand/no-such-image-").isEmpty());
  }
}
