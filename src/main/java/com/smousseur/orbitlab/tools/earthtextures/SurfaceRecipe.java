package com.smousseur.orbitlab.tools.earthtextures;

import com.smousseur.orbitlab.engine.scene.earth.EarthTextures;
import java.util.stream.IntStream;

/**
 * How the published pictures become the Earth's textures. The figures were chosen by eye, on boards
 * of the globe as the application draws it, except where a measurement is given.
 */
final class SurfaceRecipe {

  private static final double EARTH_METERS_PER_DEGREE = 111_195.0;

  /** Altitude of the byte 255 in the elevation picture. */
  private static final double HIGHEST_METERS = 6400.0;

  /** How much brighter the ground is made: the published picture is dark for a lit globe. */
  private static final double GROUND_EXPOSURE = 1.9;

  /** The one colour the published picture paints the open ocean in. */
  private static final int[] PUBLISHED_OCEAN = {2, 5, 20};

  /**
   * North of this there is only the ocean. Measured on the published picture: its first land, in
   * Greenland, is at 83.57 degrees, and the pale edge {@link #openTheArctic} takes away ends at
   * 83.62.
   */
  private static final double LAST_LAND_DEG = 83.6;

  /** The blue no water is darker than, in linear red, green and blue. */
  private static final double[] WATER_BLUE = {0.004, 0.028, 0.085};

  private static final int LINEAR_STEPS = 8192;
  private static final double[] EXPOSED = exposed();
  private static final byte[] CODES = codes();

  /** The clouds' brightness, straightened: thin veils are lowered, thick decks kept. */
  private static final int[] CLOUD_IN = {0, 40, 80, 120, 160, 200, 240, 255};

  private static final int[] CLOUD_OUT = {3, 17, 34, 70, 139, 190, 225, 239};
  private static final double CLEAR_SKY = 14.0;
  private static final double CLOUD_SPAN = 225.0;

  /** Past the first latitude the picture shows the ice caps, no longer the clouds. */
  private static final double CLOUDS_FADE_FROM_DEG = 70.0;

  private static final double CLOUDS_END_DEG = 78.0;

  private SurfaceRecipe() {}

  /**
   * Paints the ocean over the north of the published picture, in place. Along the date line it has
   * a pale edge there, a few texels wide, which the globe shows as a line drawn to the pole.
   */
  static void openTheArctic(Raster ground) {
    for (int y = 0; y < ground.height(); y++) {
      if (latitude(y, ground.height()) > LAST_LAND_DEG) {
        for (int i = y * ground.width() * 3; i < (y + 1) * ground.width() * 3; i++) {
          ground.data()[i] = (byte) PUBLISHED_OCEAN[i % 3];
        }
      }
    }
  }

  /**
   * How much of each texel is water, 0 to 255.
   *
   * <p>Three signs, the strongest wins. The published picture paints the open ocean in one colour,
   * {@link #PUBLISHED_OCEAN}. A deep lake, at any altitude, is nearly black: its brightest colour
   * stays under 14 where the darkest forests start at 25, measured on twelve lakes and fourteen
   * lands. And at sea level, shallows are bluer than they are red, or hold next to no red at all,
   * as over beds of weed: the forests of twelve low coasts all hold 12 and more.
   */
  static Raster water(Raster ground, Raster elevation) {
    Raster water = Raster.blank(ground.width(), ground.height(), 1);
    int width = ground.width();
    IntStream.range(0, ground.height())
        .parallel()
        .forEach(
            y -> {
              for (int x = 0; x < width; x++) {
                water.data()[y * width + x] =
                    (byte)
                        waterOf(
                            ground.at(x, y, 0),
                            ground.at(x, y, 1),
                            ground.at(x, y, 2),
                            elevation.at(x, y, 0));
              }
            });
    return water;
  }

  static int waterOf(int red, int green, int blue, int elevation) {
    int offOcean =
        Math.max(
            Math.abs(red - PUBLISHED_OCEAN[0]),
            Math.max(Math.abs(green - PUBLISHED_OCEAN[1]), Math.abs(blue - PUBLISHED_OCEAN[2])));
    double share = ramp(13 - offOcean, 10);
    share = Math.max(share, ramp(22 - Math.max(red, Math.max(green, blue)), 8));
    if (elevation <= 1) {
      share = Math.max(share, ramp(blue - red - 6, 14));
      share = Math.max(share, ramp(10 - red, 5));
    }
    return (int) (255 * share);
  }

  private static double ramp(int value, int full) {
    return Math.clamp((double) value / full, 0.0, 1.0);
  }

  /**
   * Brightens the ground in place and paints the water blue where it is darker than that: shallows
   * keep their own colour. The blue reaches one texel past the water, so that no coast keeps the
   * near black of the published ocean once the picture is made smaller.
   */
  static void paint(Raster ground, Raster water) {
    int width = ground.width();
    int height = ground.height();
    IntStream.range(0, height)
        .parallel()
        .forEach(
            y -> {
              int[] rows = {Math.max(0, y - 1), y, Math.min(height - 1, y + 1)};
              for (int x = 0; x < width; x++) {
                int around = 0;
                for (int row : rows) {
                  around += water.at(Math.floorMod(x - 1, width), row, 0);
                  around += water.at(x, row, 0);
                  around += water.at((x + 1) % width, row, 0);
                }
                double share = Math.max(water.at(x, y, 0), around / 9.0) / 255.0;
                for (int band = 0; band < 3; band++) {
                  double value = Math.max(EXPOSED[ground.at(x, y, band)], share * WATER_BLUE[band]);
                  ground.data()[(y * width + x) * 3 + band] =
                      CODES[(int) Math.round(value * LINEAR_STEPS)];
                }
              }
            });
  }

  /** How much of the ground the clouds of each texel hide, 0 to 255. */
  static Raster clouds(Raster published) {
    Raster clouds = Raster.blank(published.width(), published.height(), 1);
    for (int y = 0; y < published.height(); y++) {
      double latitude = Math.abs(latitude(y, published.height()));
      double kept =
          Math.clamp(
              (CLOUDS_END_DEG - latitude) / (CLOUDS_END_DEG - CLOUDS_FADE_FROM_DEG), 0.0, 1.0);
      for (int x = 0; x < published.width(); x++) {
        double cover = (straightened(published.at(x, y, 0)) - CLEAR_SKY) / CLOUD_SPAN;
        clouds.data()[y * published.width() + x] =
            (byte) Math.round(255 * kept * Math.clamp(cover, 0.0, 1.0));
      }
    }
    return clouds;
  }

  private static double straightened(int brightness) {
    int i = 1;
    while (brightness > CLOUD_IN[i]) {
      i++;
    }
    double along = (double) (brightness - CLOUD_IN[i - 1]) / (CLOUD_IN[i] - CLOUD_IN[i - 1]);
    return CLOUD_OUT[i - 1] + along * (CLOUD_OUT[i] - CLOUD_OUT[i - 1]);
  }

  /**
   * The slopes of the ground, towards the east then towards the north, in the encoding of {@link
   * EarthTextures#relief}. Water is level: the published altitudes tremble along the coasts.
   *
   * @param elevation the altitudes, at any size
   * @param water how much of each texel is water, at the size of the slopes
   */
  static Raster slopes(Raster elevation, Raster water) {
    int width = water.width();
    int height = water.height();
    float[][] meters = new float[height][];
    Resampling.MEAN.reduce(
        elevation,
        width,
        height,
        (y, values) -> {
          for (int x = 0; x < width; x++) {
            values[x] *= (float) (HIGHEST_METERS / 255.0);
          }
          meters[y] = values;
        });
    Raster slopes = Raster.blank(width, height, 2);
    double northSpan = 2.0 * 180.0 / height * EARTH_METERS_PER_DEGREE;
    IntStream.range(0, height)
        .parallel()
        .forEach(
            y -> {
              double latitude = Math.toRadians(latitude(y, height));
              double eastSpan =
                  2.0
                      * 360.0
                      / width
                      * EARTH_METERS_PER_DEGREE
                      * Math.max(Math.cos(latitude), 0.05);
              float[] south = meters[Math.max(0, y - 1)];
              float[] north = meters[Math.min(height - 1, y + 1)];
              for (int x = 0; x < width; x++) {
                double land = 1.0 - water.at(x, y, 0) / 255.0;
                double east = meters[y][(x + 1) % width] - meters[y][Math.floorMod(x - 1, width)];
                int at = (y * width + x) * 2;
                slopes.data()[at] = slopeByte(land * east / eastSpan);
                slopes.data()[at + 1] = slopeByte(land * (north[x] - south[x]) / northSpan);
              }
            });
    return slopes;
  }

  private static byte slopeByte(double slope) {
    double steps = slope / EarthTextures.SLOPE_RANGE * (255 - EarthTextures.FLAT);
    return (byte) Math.clamp(EarthTextures.FLAT + Math.round(steps), 1, 255);
  }

  /** The ground with its clouds over it, for whoever cannot draw the two apart. */
  static Raster cloudsOver(Raster ground, Raster clouds) {
    Raster both = Raster.blank(ground.width(), ground.height(), 3);
    for (int i = 0; i < clouds.data().length; i++) {
      double cover = (clouds.data()[i] & 0xFF) / 255.0;
      for (int band = 0; band < 3; band++) {
        double value = (ground.data()[i * 3 + band] & 0xFF) * (1.0 - cover) + 240.0 * cover;
        both.data()[i * 3 + band] = (byte) Math.round(value);
      }
    }
    return both;
  }

  /** Lays two maps of one value side by side in one map of two. */
  static Raster paired(Raster first, Raster second) {
    Raster paired = Raster.blank(first.width(), first.height(), 2);
    for (int i = 0; i < first.data().length; i++) {
      paired.data()[2 * i] = first.data()[i];
      paired.data()[2 * i + 1] = second.data()[i];
    }
    return paired;
  }

  private static double latitude(int row, int height) {
    return -90.0 + (row + 0.5) * 180.0 / height;
  }

  private static double[] exposed() {
    double[] exposed = new double[256];
    for (int code = 0; code < 256; code++) {
      double value = code / 255.0;
      double linear = value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
      exposed[code] = 1.0 - Math.exp(-GROUND_EXPOSURE * linear);
    }
    return exposed;
  }

  private static byte[] codes() {
    byte[] codes = new byte[LINEAR_STEPS + 1];
    for (int step = 0; step <= LINEAR_STEPS; step++) {
      double linear = (double) step / LINEAR_STEPS;
      double value =
          linear <= 0.0031308 ? 12.92 * linear : 1.055 * Math.pow(linear, 1 / 2.4) - 0.055;
      codes[step] = (byte) Math.round(255.0 * value);
    }
    return codes;
  }
}
