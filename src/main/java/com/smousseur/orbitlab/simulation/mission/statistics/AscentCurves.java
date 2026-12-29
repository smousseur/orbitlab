package com.smousseur.orbitlab.simulation.mission.statistics;

import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import java.util.List;
import java.util.Optional;
import org.orekit.models.earth.atmosphere.Atmosphere;

/**
 * What the flight went through second by second, from lift-off to {@value #SECONDS_AFTER} s after
 * the end of the ascent.
 *
 * <p>Read by the same reader as {@link FlightStatistics}, so the top of a curve is the figure the
 * statistics give, to the bit.
 *
 * <p>The samples are meant to be joined by straight lines. Two of them share a date where a curve
 * jumps: an engine that ignites or cuts off.
 *
 * @param samples the points of the curves, in flight order
 */
public record AscentCurves(List<Sample> samples) {

  /** How long the curves go on after the ascent (s). */
  public static final double SECONDS_AFTER = 60.0;

  /**
   * One point of every curve.
   *
   * @param seconds the time since lift-off (s)
   * @param altitude the altitude above the ellipsoid (m)
   * @param speed the inertial speed (m/s)
   * @param groundSpeed the speed over the rotating ground (m/s)
   * @param thrust the thrust, zero while nothing fires (N)
   * @param loadFactor the thrust over the weight at sea level of the vehicle (g)
   * @param dynamicPressure the dynamic pressure (Pa), {@code NaN} for a flight without an
   *     atmosphere
   */
  public record Sample(
      double seconds,
      double altitude,
      double speed,
      double groundSpeed,
      double thrust,
      double loadFactor,
      double dynamicPressure) {}

  public AscentCurves {
    samples = List.copyOf(samples);
  }

  /**
   * Reads the curves of a computed mission, against the atmosphere it was flown in.
   *
   * @param mission the mission that was flown
   * @param ephemeris the raw ephemeris it flew
   * @return its curves, or empty for a flight without an ascent
   */
  public static Optional<AscentCurves> of(Mission mission, MissionEphemeris ephemeris) {
    return of(ephemeris, mission.getVehicle(), FlightStatistics.atmosphereOf(mission));
  }

  static Optional<AscentCurves> of(
      MissionEphemeris ephemeris, Vehicle vehicle, Atmosphere atmosphere) {
    return new FlightReader(ephemeris, vehicle, atmosphere).readAscentCurves();
  }

  /**
   * Whether the flight met an atmosphere.
   *
   * @return {@code false} when no sample has a dynamic pressure
   */
  public boolean hasDynamicPressure() {
    return samples.stream().noneMatch(sample -> Double.isNaN(sample.dynamicPressure()));
  }
}
