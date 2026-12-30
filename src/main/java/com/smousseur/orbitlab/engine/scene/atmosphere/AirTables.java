package com.smousseur.orbitlab.engine.scene.atmosphere;

import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.Objects;

/**
 * What is worked out once for a planet's air and read at every step of every ray that crosses it:
 * how much sunlight reaches a place, and how much light comes to it after bouncing in the air.
 *
 * <p>Both depend on the air alone, not on the date nor on where it is seen from. They are the first
 * two tables of S. Hillaire, "A Scalable and Production Ready Sky and Atmosphere Rendering
 * Technique" (2020); {@code MatDefs/Fx/Air.glsllib} reads them with the same coordinates.
 *
 * <p>Working them out takes over half a second: not on the render thread.
 */
public final class AirTables {

  /** Columns and rows of the sunlight table, along the length of the ray and along the height. */
  static final int SUNLIGHT_WIDTH = 256;

  static final int SUNLIGHT_HEIGHT = 64;

  /**
   * Side of the bounced light table: the height of the Sun one way, that of the place the other.
   */
  static final int BOUNCED_SIZE = 32;

  private static final int SUNLIGHT_STEPS = 200;
  private static final int DIRECTIONS_PER_SIDE = 8;
  private static final int DIRECTIONS = DIRECTIONS_PER_SIDE * DIRECTIONS_PER_SIDE;
  private static final int BOUNCED_STEPS = 20;

  /** A metre, to stay off the very ground and the very top, where the horizon is ill-defined. */
  private static final double OFF_THE_EDGE = 0.001;

  private static final int BYTES_PER_TEXEL = 4 * Float.BYTES;

  private final AirModel air;
  private final double horizon;
  private final double[][] sunlight;
  private final double[][] bounced;

  /**
   * Works out the tables of an air.
   *
   * @param air the air
   */
  public AirTables(AirModel air) {
    this.air = Objects.requireNonNull(air, "air");
    this.horizon = tangentLength(air.topRadius());
    this.sunlight = workOutSunlight();
    this.bounced = workOutBounced();
  }

  /**
   * The share of sunlight that reaches a place, as a texture to be given to the shaders.
   *
   * @return a new texture, across for the length of the ray and up for the height
   */
  public Texture2D sunlightTexture() {
    return texture(SUNLIGHT_WIDTH, SUNLIGHT_HEIGHT, sunlight);
  }

  /**
   * The light that comes to a place after two bounces or more, for a Sun of brightness 1, as a
   * texture to be given to the shaders.
   *
   * @return a new texture, across for the height of the Sun and up for that of the place
   */
  public Texture2D bouncedTexture() {
    return texture(BOUNCED_SIZE, BOUNCED_SIZE, bounced);
  }

  /**
   * The share of sunlight that reaches a place, read in the table the way the shaders read it.
   *
   * @param radius how far the place is from the centre
   * @param sunCosine the cosine of the angle between the vertical there and the Sun
   * @return that share for each colour, zero when the ground hides the Sun
   */
  double[] sunlightAt(double radius, double sunCosine) {
    double ground = air.groundRadius() / radius;
    if (sunCosine < -Math.sqrt(Math.max(0.0, 1.0 - ground * ground))) {
      return new double[AirModel.CHANNELS];
    }
    return leftByTheAir(radius, sunCosine);
  }

  /**
   * The share of sunlight the air alone lets through to a place, whether the ground hides the Sun
   * or not: behind the horizon, what comes from the horizon.
   *
   * @param radius how far the place is from the centre, inside the air
   * @param sunCosine the cosine of the angle between the vertical there and the Sun
   * @return that share for each colour
   */
  double[] leftByTheAir(double radius, double sunCosine) {
    double tangent = tangentLength(radius);
    double shortest = air.topRadius() - radius;
    double length = lengthToTheTop(radius, sunCosine);
    return read(
        sunlight,
        SUNLIGHT_WIDTH,
        SUNLIGHT_HEIGHT,
        (length - shortest) / (tangent + horizon - shortest),
        tangent / horizon);
  }

  /**
   * The light that comes to a place after two bounces or more, read in the table the way the
   * shaders read it.
   *
   * @param radius how far the place is from the centre
   * @param sunCosine the cosine of the angle between the vertical there and the Sun
   * @return that light for each colour, for a Sun of brightness 1
   */
  double[] bouncedAt(double radius, double sunCosine) {
    double height = (radius - air.groundRadius()) / (air.topRadius() - air.groundRadius());
    return read(bounced, BOUNCED_SIZE, BOUNCED_SIZE, 0.5 + 0.5 * sunCosine, height);
  }

  /** How far a place is from where a line through it grazes the ground. */
  private double tangentLength(double radius) {
    return Math.sqrt(Math.max(0.0, (radius - air.groundRadius()) * (radius + air.groundRadius())));
  }

  private double lengthToTheTop(double radius, double cosine) {
    return -radius * cosine
        + Math.sqrt(
            Math.max(
                0.0,
                radius * radius * (cosine * cosine - 1.0) + air.topRadius() * air.topRadius()));
  }

  private double[][] workOutSunlight() {
    double[][] table = new double[SUNLIGHT_WIDTH * SUNLIGHT_HEIGHT][];
    for (int row = 0; row < SUNLIGHT_HEIGHT; row++) {
      double tangent = horizon * row / (SUNLIGHT_HEIGHT - 1.0);
      double radius = Math.sqrt(tangent * tangent + air.groundRadius() * air.groundRadius());
      double shortest = air.topRadius() - radius;
      for (int column = 0; column < SUNLIGHT_WIDTH; column++) {
        double length = shortest + (tangent + horizon - shortest) * column / (SUNLIGHT_WIDTH - 1.0);
        double cosine =
            length <= 0.0
                ? 1.0
                : (horizon * horizon - tangent * tangent - length * length)
                    / (2.0 * radius * length);
        table[row * SUNLIGHT_WIDTH + column] =
            crossing(radius, Math.clamp(cosine, -1.0, 1.0), length);
      }
    }
    return table;
  }

  private double[] crossing(double radius, double cosine, double length) {
    double[] depth = new double[AirModel.CHANNELS];
    double step = length / SUNLIGHT_STEPS;
    for (int k = 0; k < SUNLIGHT_STEPS; k++) {
      double way = step * (k + 0.5);
      double height =
          Math.sqrt(radius * radius + way * way + 2.0 * radius * cosine * way) - air.groundRadius();
      for (int c = 0; c < depth.length; c++) {
        depth[c] += air.extinction(height, c) * step;
      }
    }
    for (int c = 0; c < depth.length; c++) {
      depth[c] = Math.exp(-depth[c]);
    }
    return depth;
  }

  private double[][] workOutBounced() {
    double[][] table = new double[BOUNCED_SIZE * BOUNCED_SIZE][];
    double thickness = air.topRadius() - air.groundRadius();
    for (int row = 0; row < BOUNCED_SIZE; row++) {
      double height = thickness * row / (BOUNCED_SIZE - 1.0);
      double radius =
          air.groundRadius() + Math.clamp(height, OFF_THE_EDGE, thickness - OFF_THE_EDGE);
      for (int column = 0; column < BOUNCED_SIZE; column++) {
        double sunCosine = 2.0 * column / (BOUNCED_SIZE - 1.0) - 1.0;
        table[row * BOUNCED_SIZE + column] = bouncedTo(radius, sunCosine);
      }
    }
    return table;
  }

  /**
   * The second bounce, gathered over all directions, then every one after it: each sends on the
   * same share of the one before, so that together they are a geometric series.
   */
  private double[] bouncedTo(double radius, double sunCosine) {
    double[] second = new double[AirModel.CHANNELS];
    double[] share = new double[AirModel.CHANNELS];
    double sunSine = Math.sqrt(Math.max(0.0, 1.0 - sunCosine * sunCosine));
    for (int i = 0; i < DIRECTIONS; i++) {
      double turn = 2.0 * Math.PI * (i / DIRECTIONS_PER_SIDE + 0.5) / DIRECTIONS_PER_SIDE;
      double up = 1.0 - 2.0 * (i % DIRECTIONS_PER_SIDE + 0.5) / DIRECTIONS_PER_SIDE;
      double towardsTheSun = Math.sqrt(1.0 - up * up) * Math.cos(turn);
      gather(radius, up, towardsTheSun * sunSine + up * sunCosine, sunCosine, second, share);
    }
    for (int c = 0; c < second.length; c++) {
      second[c] /= 1.0 - share[c];
    }
    return second;
  }

  /**
   * Adds what one direction brings.
   *
   * @param up the cosine between the direction and the vertical
   * @param sunward the cosine between the direction and the Sun
   */
  private void gather(
      double radius, double up, double sunward, double sunCosine, double[] second, double[] share) {
    double closest = -radius * up;
    double halfChordSquared =
        air.groundRadius() * air.groundRadius() - radius * radius * (1.0 - up * up);
    boolean meetsTheGround = halfChordSquared > 0.0 && up < 0.0;
    double length =
        meetsTheGround ? closest - Math.sqrt(halfChordSquared) : lengthToTheTop(radius, up);
    double[] through = {1.0, 1.0, 1.0};
    double step = length / BOUNCED_STEPS;
    for (int k = 0; k < BOUNCED_STEPS; k++) {
      double way = step * (k + 0.5);
      double there = Math.sqrt(radius * radius + way * way + 2.0 * radius * up * way);
      double[] sun = sunlightAt(there, (radius * sunCosine + way * sunward) / there);
      double height = there - air.groundRadius();
      for (int c = 0; c < through.length; c++) {
        double extinction = air.extinction(height, c);
        double kept = Math.exp(-extinction * step);
        double scattered =
            through[c] * (1.0 - kept) / extinction * air.scattering(height, c) / DIRECTIONS;
        second[c] += scattered * sun[c] / (4.0 * Math.PI);
        share[c] += scattered;
        through[c] *= kept;
      }
    }
    if (meetsTheGround) {
      double cosine = (radius * sunCosine + length * sunward) / air.groundRadius();
      double[] sun = sunlightAt(air.groundRadius() + OFF_THE_EDGE, cosine);
      for (int c = 0; c < through.length; c++) {
        second[c] +=
            through[c] * sun[c] * Math.max(0.0, cosine) * air.groundAlbedo() / Math.PI / DIRECTIONS;
      }
    }
  }

  /** Reads a table between its values, the way the graphics card does. */
  private static double[] read(double[][] table, int width, int height, double u, double v) {
    double x = Math.clamp(u, 0.0, 1.0) * (width - 1);
    double y = Math.clamp(v, 0.0, 1.0) * (height - 1);
    int column = Math.min(width - 2, (int) x);
    int row = Math.min(height - 2, (int) y);
    double fx = x - column;
    double fy = y - row;
    double[] value = new double[AirModel.CHANNELS];
    for (int c = 0; c < value.length; c++) {
      double low =
          (1.0 - fx) * table[row * width + column][c] + fx * table[row * width + column + 1][c];
      double high =
          (1.0 - fx) * table[(row + 1) * width + column][c]
              + fx * table[(row + 1) * width + column + 1][c];
      value[c] = (1.0 - fy) * low + fy * high;
    }
    return value;
  }

  private static Texture2D texture(int width, int height, double[][] table) {
    ByteBuffer data = BufferUtils.createByteBuffer(width * height * BYTES_PER_TEXEL);
    for (double[] value : table) {
      for (double channel : value) {
        data.putFloat((float) channel);
      }
      data.putFloat(1f);
    }
    data.flip();
    Texture2D texture =
        new Texture2D(new Image(Image.Format.RGBA32F, width, height, data, ColorSpace.Linear));
    texture.setMagFilter(Texture.MagFilter.Bilinear);
    texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
    texture.setWrap(Texture.WrapMode.EdgeClamp);
    return texture;
  }
}
