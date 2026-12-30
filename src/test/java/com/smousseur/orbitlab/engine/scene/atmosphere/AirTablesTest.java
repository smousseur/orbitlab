package com.smousseur.orbitlab.engine.scene.atmosphere;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.texture.Image;
import com.jme3.texture.image.ColorSpace;
import com.smousseur.orbitlab.core.SolarSystemBody;
import java.nio.ByteBuffer;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The tables of the Earth's air against the same sums done directly, finely, without a table. */
class AirTablesTest {

  private static final double[] NOTHING = new double[AirModel.CHANNELS];

  private static AirModel air;
  private static AirTables tables;

  @BeforeAll
  static void workOutTheTables() {
    air = AirModel.of(SolarSystemBody.EARTH).orElseThrow();
    tables = new AirTables(air);
  }

  @Test
  void theSunlightReadInTheTableIsTheOneSummedAlongTheRay() {
    Random random = new Random(341);
    double worst = 0;
    for (int i = 0; i < 2_000; i++) {
      double height = 100.0 * Math.pow(random.nextDouble(), 3);
      double radius = air.groundRadius() + height;
      double ground = air.groundRadius() / radius;
      double lowest = -Math.sqrt(1.0 - ground * ground);
      double cosine = lowest + (1.0 - lowest) * Math.pow(random.nextDouble(), 3);
      double[] read = tables.sunlightAt(radius, cosine);
      double[] summed = summed(radius, cosine);
      for (int c = 0; c < AirModel.CHANNELS; c++) {
        worst = Math.max(worst, Math.abs(read[c] - summed[c]));
      }
    }
    assertTrue(worst < 0.005, "worst gap " + worst);
  }

  @Test
  void theGroundHidesTheSunFromWhatIsBehindIt() {
    double radius = air.groundRadius() + 400.0;

    assertArrayEquals(NOTHING, tables.sunlightAt(radius, -0.9));
  }

  /**
   * What the scene's light is multiplied by before it enters the air, for the ground to be white.
   */
  @Test
  void atNoonTheGroundGetsTheLightOfTheScene() {
    double[] noon = tables.sunlightAt(air.groundRadius(), 1.0);
    AirModel.Rgb gain = air.noonGain();

    for (int c = 0; c < AirModel.CHANNELS; c++) {
      assertEquals(1.0, noon[c] * gain.of(c), 1e-3);
    }
  }

  /**
   * The bounced light with fifty times as many directions, and five times as many steps along each,
   * where there is enough air for it to show. It reaches 0.07 there.
   */
  @Test
  void theBouncedLightIsTheOneGatheredInEveryDirection() {
    for (double height : new double[] {0.5, 5.0, 20.0}) {
      for (double elevation : new double[] {-6.0, 0.0, 10.0, 45.0, 90.0}) {
        double cosine = Math.sin(Math.toRadians(elevation));
        double[] read = tables.bouncedAt(air.groundRadius() + height, cosine);
        double[] gathered = gathered(air.groundRadius() + height, cosine);
        assertArrayEquals(gathered, read, 0.003, height + " km up, the Sun at " + elevation);
      }
    }
  }

  @Test
  void theTexturesHoldTheTablesRowByRow() {
    Image sunlight = tables.sunlightTexture().getImage();
    Image bounced = tables.bouncedTexture().getImage();

    assertEquals(ColorSpace.Linear, sunlight.getColorSpace());
    double thinner = air.topRadius() - air.groundRadius();
    int row = 31;
    double height = thinner * row / (AirTables.BOUNCED_SIZE - 1.0);
    double[] top = tables.bouncedAt(air.groundRadius() + height, 1.0);
    assertEquals(top[2], blueAt(bounced, AirTables.BOUNCED_SIZE - 1, row), 1e-6);
    double[] noon = tables.sunlightAt(air.groundRadius(), 1.0);
    assertEquals(noon[2], blueAt(sunlight, 0, 0), 1e-6);
  }

  private static float blueAt(Image image, int column, int row) {
    ByteBuffer data = image.getData(0);
    return data.getFloat((row * image.getWidth() + column) * 4 * Float.BYTES + 2 * Float.BYTES);
  }

  /** The way to the top cut in 4 000, with nothing read in a table. */
  private static double[] summed(double radius, double cosine) {
    double top = air.topRadius();
    double length =
        -radius * cosine + Math.sqrt(radius * radius * (cosine * cosine - 1.0) + top * top);
    int steps = 4_000;
    double step = length / steps;
    double[] depth = new double[AirModel.CHANNELS];
    for (int k = 0; k < steps; k++) {
      double way = step * (k + 0.5);
      double height =
          Math.sqrt(radius * radius + way * way + 2.0 * radius * cosine * way) - air.groundRadius();
      for (int c = 0; c < depth.length; c++) {
        depth[c] += air.extinction(height, c) * step;
      }
    }
    double[] left = new double[AirModel.CHANNELS];
    for (int c = 0; c < left.length; c++) {
      left[c] = Math.exp(-depth[c]);
    }
    return left;
  }

  private static double[] gathered(double radius, double sunCosine) {
    int rings = 40;
    int turns = 80;
    int steps = 100;
    double ground = air.groundRadius();
    double sunSine = Math.sqrt(1.0 - sunCosine * sunCosine);
    double[] second = new double[AirModel.CHANNELS];
    double[] share = new double[AirModel.CHANNELS];
    for (int i = 0; i < rings; i++) {
      double up = 1.0 - 2.0 * (i + 0.5) / rings;
      double level = Math.sqrt(1.0 - up * up);
      double chord = ground * ground - radius * radius * level * level;
      boolean grounded = up < 0.0 && chord > 0.0;
      double top = air.topRadius();
      double length =
          grounded
              ? -radius * up - Math.sqrt(chord)
              : -radius * up + Math.sqrt(top * top - radius * radius * level * level);
      for (int j = 0; j < turns; j++) {
        double sunward =
            level * Math.cos(2.0 * Math.PI * (j + 0.5) / turns) * sunSine + up * sunCosine;
        double[] through = {1.0, 1.0, 1.0};
        double step = length / steps;
        for (int k = 0; k < steps; k++) {
          double way = step * (k + 0.5);
          double there = Math.sqrt(radius * radius + way * way + 2.0 * radius * up * way);
          double[] sun = tables.sunlightAt(there, (radius * sunCosine + way * sunward) / there);
          for (int c = 0; c < AirModel.CHANNELS; c++) {
            double kept = Math.exp(-air.extinction(there - ground, c) * step);
            double sent =
                through[c]
                    * (1.0 - kept)
                    * air.scattering(there - ground, c)
                    / air.extinction(there - ground, c);
            second[c] += sent * sun[c] / (4.0 * Math.PI);
            share[c] += sent;
            through[c] *= kept;
          }
        }
        if (grounded) {
          double cosine = (radius * sunCosine + length * sunward) / ground;
          double[] sun = tables.sunlightAt(ground + 0.001, cosine);
          for (int c = 0; c < AirModel.CHANNELS; c++) {
            second[c] += through[c] * sun[c] * Math.max(0.0, cosine) * air.groundAlbedo() / Math.PI;
          }
        }
      }
    }
    int all = rings * turns;
    double[] whole = new double[AirModel.CHANNELS];
    for (int c = 0; c < whole.length; c++) {
      whole[c] = second[c] / all / (1.0 - share[c] / all);
    }
    return whole;
  }
}
