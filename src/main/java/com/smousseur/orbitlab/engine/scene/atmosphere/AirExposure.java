package com.smousseur.orbitlab.engine.scene.atmosphere;

/**
 * How bright the picture of the air is, from where it is seen.
 *
 * <p>No single value will do: set for space, it leaves the sky dull on the ground; set for the
 * ground, it washes the Earth out from orbit; and either way dusk is black. An eye gets used to the
 * light around it, and this stands for that, worked out from where the camera is and how high the
 * Sun stands there.
 *
 * <p>Nothing is remembered from one frame to the next: a date gives the same picture whether it is
 * reached forwards, backwards or paused on.
 */
final class AirExposure {

  /** On the ground by day, against 1 in space. */
  private static final double DAY = 2.5;

  /** The heights of the Sun between which the eye opens to the night, in degrees. */
  private static final double DUSK_STARTS = 8.0;

  private static final double DUSK_ENDS = -7.0;

  /** How far it opens, in powers of e. */
  private static final double DUSK = 4.0;

  /** The height over which all this fades by a factor of e, in kilometres: in space it is over. */
  private static final double FADING_HEIGHT = 25.0;

  private AirExposure() {}

  /**
   * The brightness of the picture of the air.
   *
   * @param height the height of the camera over the ground, in kilometres
   * @param sunHeight how high the Sun stands over the camera's horizontal, in degrees
   * @return the factor the light of the air is multiplied by, 1 in space
   */
  static double seenFrom(double height, double sunHeight) {
    double sunk = Math.clamp((DUSK_STARTS - sunHeight) / (DUSK_STARTS - DUSK_ENDS), 0.0, 1.0);
    // Squared to start gently: the sky dims slowly while the Sun is still up, and an eye that
    // opened any faster then would see it brighten as the Sun sets.
    double onTheGround = Math.log(DAY) + DUSK * sunk * sunk;
    return Math.exp(onTheGround * Math.exp(-Math.max(0.0, height) / FADING_HEIGHT));
  }
}
