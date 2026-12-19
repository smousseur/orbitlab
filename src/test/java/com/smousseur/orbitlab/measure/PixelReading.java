package com.smousseur.orbitlab.measure;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads what a user would see in an area of a screenshot: how far its text stands out from what is
 * behind it, and where that text sits.
 *
 * <p>The contrast is the WCAG ratio, from 1 (the same colour) to 21 (black on white), between the
 * most common colour of the area, taken as its background, and the pixel that stands out most. A
 * thin stroke never reaches its nominal colour once smoothed, so the figure is what is drawn and
 * not what the palette promises.
 */
final class PixelReading {

  /**
   * Share of the strongest stroke's light above which a pixel belongs to the text rather than to
   * the halo that smoothing leaves around it.
   */
  private static final double INK_SHARE = 0.25;

  /**
   * The contrast of an area.
   *
   * @param background the most common colour, as 0xRRGGBB
   * @param ink the colour standing out most from it, as 0xRRGGBB
   * @param ratio their contrast ratio
   */
  record Contrast(int background, int ink, double ratio) {}

  private PixelReading() {}

  /** The WCAG contrast ratio of two 0xRRGGBB colours, whatever their order. */
  static double ratio(int first, int second) {
    double a = luminance(first);
    double b = luminance(second);
    return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
  }

  /** Reads the contrast of an area, clipped to the image. */
  static Contrast contrast(BufferedImage image, Rectangle area) {
    Rectangle inside = clip(image, area);
    Map<Integer, Integer> counts = new HashMap<>();
    for (int y = inside.y; y < inside.y + inside.height; y++) {
      for (int x = inside.x; x < inside.x + inside.width; x++) {
        counts.merge(image.getRGB(x, y) & 0xFFFFFF, 1, Integer::sum);
      }
    }
    int background =
        counts.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
    int ink = background;
    for (int colour : counts.keySet()) {
      if (ratio(colour, background) > ratio(ink, background)) {
        ink = colour;
      }
    }
    return new Contrast(background, ink, ratio(ink, background));
  }

  /**
   * The lowest row holding a stroke, counted from the top of the image.
   *
   * @throws IllegalStateException when the area is of a single colour
   */
  static int inkBottom(BufferedImage image, Rectangle area) {
    Rectangle inside = clip(image, area);
    Contrast contrast = contrast(image, inside);
    if (contrast.ink() == contrast.background()) {
      throw new IllegalStateException("nothing is drawn in " + area);
    }
    double background = luminance(contrast.background());
    double threshold = INK_SHARE * Math.abs(luminance(contrast.ink()) - background);
    for (int y = inside.y + inside.height - 1; y >= inside.y; y--) {
      for (int x = inside.x; x < inside.x + inside.width; x++) {
        if (Math.abs(luminance(image.getRGB(x, y)) - background) >= threshold) {
          return y;
        }
      }
    }
    throw new IllegalStateException("nothing is drawn in " + area);
  }

  private static Rectangle clip(BufferedImage image, Rectangle area) {
    Rectangle inside = area.intersection(new Rectangle(0, 0, image.getWidth(), image.getHeight()));
    if (inside.isEmpty()) {
      throw new IllegalArgumentException(area + " lies off the image");
    }
    return inside;
  }

  private static double luminance(int rgb) {
    return 0.2126 * linear(rgb >> 16) + 0.7152 * linear(rgb >> 8) + 0.0722 * linear(rgb);
  }

  private static double linear(int channel) {
    double v = (channel & 0xFF) / 255.0;
    return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
  }
}
