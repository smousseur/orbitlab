package com.smousseur.orbitlab.engine.scene.atmosphere;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.scene.GlobeShape;
import java.util.Objects;
import java.util.Optional;

/**
 * What a planet's air does to light: how much of it the air scatters and absorbs, and how that
 * thins out with the height.
 *
 * <p>Three things act in it. The molecules scatter blue far more than red, which makes the sky blue
 * and the evening red; the haze scatters every colour alike, mostly straight ahead, which whitens
 * the sky around the Sun; the ozone only absorbs, and keeps the sky blue at dusk.
 *
 * <p>Lengths are in units of the near view, kilometres, and coefficients are per kilometre. This is
 * the air as it is drawn: the one that slows a rocket down belongs to the flight.
 *
 * @param groundRadius the radius of the ground, taken as a sphere: the flattening is dealt with by
 *     stretching space along the pole, see {@link GlobeShape#stretch()}
 * @param topRadius the radius past which there is no air
 * @param molecules what the molecules scatter on the ground
 * @param moleculesHeight the height over which the molecules thin out by a factor of e
 * @param hazeScattering what the haze scatters on the ground
 * @param hazeExtinction what the haze takes from a ray on the ground, scattered or absorbed
 * @param hazeHeight the height over which the haze thins out by a factor of e
 * @param hazeAsymmetry how much the haze scatters straight ahead, 0 for alike in all directions and
 *     1 for straight ahead only
 * @param ozone what the ozone absorbs at the heart of its layer
 * @param ozoneHeight the height of the heart of the ozone layer
 * @param ozoneHalfWidth how far from its heart, up and down, the ozone layer reaches zero
 * @param groundAlbedo the share of the light the ground sends back into the air
 */
public record AirModel(
    double groundRadius,
    double topRadius,
    Rgb molecules,
    double moleculesHeight,
    double hazeScattering,
    double hazeExtinction,
    double hazeHeight,
    double hazeAsymmetry,
    Rgb ozone,
    double ozoneHeight,
    double ozoneHalfWidth,
    double groundAlbedo) {

  /** How many colours light is counted in. */
  static final int CHANNELS = 3;

  private static final double EARTH_THICKNESS = 100.0;

  /**
   * One value for each of the three colours.
   *
   * @param red the value for red
   * @param green the value for green
   * @param blue the value for blue
   */
  public record Rgb(double red, double green, double blue) {

    double of(int channel) {
      return switch (channel) {
        case 0 -> red;
        case 1 -> green;
        case 2 -> blue;
        default -> throw new IllegalArgumentException("no colour " + channel);
      };
    }
  }

  public AirModel {
    Objects.requireNonNull(molecules, "molecules");
    Objects.requireNonNull(ozone, "ozone");
    if (!(groundRadius > 0.0) || !(topRadius > groundRadius)) {
      throw new IllegalArgumentException(
          "the air must lie over the ground, got " + groundRadius + " to " + topRadius);
    }
    if (hazeScattering > hazeExtinction) {
      throw new IllegalArgumentException("the haze cannot scatter more light than it takes");
    }
  }

  /**
   * The air of a body.
   *
   * @param body the body
   * @return its air, or empty for a body drawn without any
   */
  public static Optional<AirModel> of(SolarSystemBody body) {
    return body == SolarSystemBody.EARTH ? Optional.of(earth()) : Optional.empty();
  }

  /**
   * The coefficients of the Earth's air are those of S. Hillaire, "A Scalable and Production Ready
   * Sky and Atmosphere Rendering Technique" (2020), table 1.
   */
  private static AirModel earth() {
    double ground = GlobeShape.of(SolarSystemBody.EARTH).equatorialRadius();
    return new AirModel(
        ground,
        ground + EARTH_THICKNESS,
        new Rgb(5.802e-3, 13.558e-3, 33.1e-3),
        8.0,
        3.996e-3,
        4.44e-3,
        1.2,
        0.8,
        new Rgb(0.650e-3, 1.881e-3, 0.085e-3),
        25.0,
        15.0,
        0.3);
  }

  /** What the air scatters at a height, per kilometre, in all directions together. */
  double scattering(double height, int channel) {
    return molecules.of(channel) * Math.exp(-height / moleculesHeight)
        + hazeScattering * Math.exp(-height / hazeHeight);
  }

  /** What the air takes from a ray at a height, per kilometre. */
  double extinction(double height, int channel) {
    return molecules.of(channel) * Math.exp(-height / moleculesHeight)
        + hazeExtinction * Math.exp(-height / hazeHeight)
        + ozone.of(channel) * Math.max(0.0, 1.0 - Math.abs(height - ozoneHeight) / ozoneHalfWidth);
  }

  /**
   * By how much the Sun is brighter above the air than on the ground under it. The scene lights the
   * ground white at noon, so this is what its light is multiplied by before it enters the air.
   *
   * @return that factor, for each colour
   */
  public Rgb noonGain() {
    return new Rgb(noonGain(0), noonGain(1), noonGain(2));
  }

  private double noonGain(int channel) {
    return Math.exp(
        molecules.of(channel) * moleculesHeight
            + hazeExtinction * hazeHeight
            + ozone.of(channel) * ozoneHalfWidth);
  }
}
