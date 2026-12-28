package com.smousseur.orbitlab.simulation.flight;

import org.hipparchus.util.FastMath;

/**
 * The international standard atmosphere up to 20 km: a ground temperature and pressure, a lapse
 * rate, and the constant temperature of the lower stratosphere. It gives the pressure and the speed
 * of sound, which the density models the drag is computed against do not.
 *
 * <p>Above 20 km the real air warms while this one does not. What the pressure is used for has
 * faded out by then: it is off by 32 Pa at 50 km, out of the 101 325 Pa of the ground.
 */
public final class StandardAtmosphere {

  private static final double GROUND_TEMPERATURE = 288.15;
  private static final double GROUND_PRESSURE = 101_325.0;
  private static final double LAPSE_RATE = 0.0065;
  private static final double STRATOSPHERE_ALTITUDE = 11_000.0;
  private static final double STRATOSPHERE_TEMPERATURE = 216.65;
  private static final double AIR_GAMMA = 1.4;
  private static final double AIR_GAS_CONSTANT = 287.05;
  private static final double GRAVITY = 9.80665;

  private static final double TROPOSPHERE_EXPONENT = GRAVITY / (LAPSE_RATE * AIR_GAS_CONSTANT);
  private static final double STRATOSPHERE_SCALE_HEIGHT =
      AIR_GAS_CONSTANT * STRATOSPHERE_TEMPERATURE / GRAVITY;
  private static final double STRATOSPHERE_PRESSURE =
      GROUND_PRESSURE
          * FastMath.pow(STRATOSPHERE_TEMPERATURE / GROUND_TEMPERATURE, TROPOSPHERE_EXPONENT);

  private StandardAtmosphere() {}

  /**
   * The pressure of the air.
   *
   * @param altitude the altitude above the ellipsoid (m); below it the ground pressure is returned
   * @return the static pressure (Pa)
   */
  public static double pressure(double altitude) {
    if (altitude <= 0.0) {
      return GROUND_PRESSURE;
    }
    return altitude < STRATOSPHERE_ALTITUDE
        ? GROUND_PRESSURE
            * FastMath.pow(1.0 - LAPSE_RATE * altitude / GROUND_TEMPERATURE, TROPOSPHERE_EXPONENT)
        : STRATOSPHERE_PRESSURE
            * FastMath.exp((STRATOSPHERE_ALTITUDE - altitude) / STRATOSPHERE_SCALE_HEIGHT);
  }

  /**
   * The speed of sound.
   *
   * @param altitude the altitude above the ellipsoid (m)
   * @return the speed of sound (m/s)
   */
  public static double speedOfSound(double altitude) {
    double temperature =
        FastMath.max(STRATOSPHERE_TEMPERATURE, GROUND_TEMPERATURE - LAPSE_RATE * altitude);
    return FastMath.sqrt(AIR_GAMMA * AIR_GAS_CONSTANT * temperature);
  }
}
