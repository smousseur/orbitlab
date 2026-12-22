package com.smousseur.orbitlab.engine;

import com.jme3.system.JmeSystem;
import com.jme3.system.Platform;
import java.awt.image.BufferedImage;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The icon of the window of the application, which the task bar shows as well.
 *
 * <p>There is one on Windows and Linux only. A window has no icon on macOS, where asking for one is
 * an error to GLFW, and jME stops the application on any error of GLFW: there, the icon is the one
 * of the packaged application.
 *
 * <p>The application starts without its icon rather than not at all: an image that is missing or
 * cannot be read is logged, and there is none.
 */
public final class WindowIcon {

  private static final Logger LOGGER = LogManager.getLogger(WindowIcon.class);

  private static final String IMAGES = "/interface/brand/orbitlab-";

  /**
   * Sides of the images, in pixels. The system picks the nearest to what it draws; past 128 none
   * draws a window's icon.
   */
  static final List<Integer> SIDES = List.of(16, 24, 32, 48, 64, 128);

  private WindowIcon() {}

  /**
   * Reads the icon, in every size the system may pick from.
   *
   * @return the images, or nothing where a window has no icon
   */
  public static Optional<BufferedImage[]> images() {
    return images(JmeSystem.getPlatform().getOs(), IMAGES);
  }

  static Optional<BufferedImage[]> images(Platform.Os os, String path) {
    if (os != Platform.Os.Windows && os != Platform.Os.Linux) {
      return Optional.empty();
    }
    try {
      BufferedImage[] icons = new BufferedImage[SIDES.size()];
      for (int i = 0; i < icons.length; i++) {
        icons[i] = read(path + SIDES.get(i) + ".png");
      }
      return Optional.of(icons);
    } catch (IOException | RuntimeException | LinkageError e) {
      LOGGER.warn("The window goes without its icon", e);
      return Optional.empty();
    }
  }

  /**
   * Reads an image in the one layout jME takes as it is. It redraws any other through AWT's
   * graphics, which on Linux needs a part of the desktop libraries nothing else here asks for.
   */
  private static BufferedImage read(String path) throws IOException {
    try (InputStream stream = WindowIcon.class.getResourceAsStream(path)) {
      if (stream == null) {
        throw new FileNotFoundException(path);
      }
      BufferedImage image = ImageIO.read(stream);
      if (image == null) {
        throw new IOException("Not an image: " + path);
      }
      int width = image.getWidth();
      int height = image.getHeight();
      BufferedImage taken = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
      taken.setRGB(
          0, 0, width, height, image.getRGB(0, 0, width, height, null, 0, width), 0, width);
      return taken;
    }
  }
}
