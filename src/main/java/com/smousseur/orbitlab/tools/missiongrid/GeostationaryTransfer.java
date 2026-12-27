package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.simulation.mission.operation.GEOMission;
import com.smousseur.orbitlab.tools.missiongrid.Metric.Range;
import org.orekit.utils.Constants;

/**
 * What two impulses take from a circular parking orbit to the geostationary one: the reference the
 * burns of a geostationary mission are judged against.
 *
 * <p>The parking orbit is a range and not a value: the grid asks for 400 km, and the planner may
 * stop some tens of kilometres away from it.
 */
final class GeostationaryTransfer {

  private static final double LOWEST_PARKING_RADIUS =
      Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 200_000.0;

  private static final double HIGHEST_PARKING_RADIUS =
      Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 600_000.0;

  private static final double TARGET_RADIUS =
      Constants.WGS84_EARTH_EQUATORIAL_RADIUS + GEOMission.GEO_ALTITUDE;

  /** What the small corrections after the apogee burn may add to it. */
  private static final double CORRECTIONS = 1.02;

  private GeostationaryTransfer() {}

  /** The burn that raises the apogee to the target (m/s). */
  static Range injection() {
    return new Range(
        perigeeBurn(HIGHEST_PARKING_RADIUS),
        perigeeBurn(LOWEST_PARKING_RADIUS),
        "Calcul, parking de 200 à 600 km");
  }

  /**
   * The burn that circularizes there and turns the plane by the launch latitude at once (m/s).
   *
   * @param latitudeDeg the latitude of the launch site (deg)
   */
  static Range circularization(double latitudeDeg) {
    return new Range(
        apogeeBurn(HIGHEST_PARKING_RADIUS, latitudeDeg),
        CORRECTIONS * apogeeBurn(LOWEST_PARKING_RADIUS, latitudeDeg),
        "Calcul, plan tourné de la latitude, +2 %");
  }

  private static double perigeeBurn(double parkingRadius) {
    return transferSpeed(parkingRadius, parkingRadius) - circularSpeed(parkingRadius);
  }

  private static double apogeeBurn(double parkingRadius, double latitudeDeg) {
    double arrival = transferSpeed(parkingRadius, TARGET_RADIUS);
    double circular = circularSpeed(TARGET_RADIUS);
    return Math.sqrt(
        arrival * arrival
            + circular * circular
            - 2.0 * arrival * circular * Math.cos(Math.toRadians(latitudeDeg)));
  }

  /** The speed at a radius on the ellipse from a parking orbit to the target. */
  private static double transferSpeed(double parkingRadius, double radius) {
    return Math.sqrt(
        Constants.WGS84_EARTH_MU * (2.0 / radius - 2.0 / (parkingRadius + TARGET_RADIUS)));
  }

  private static double circularSpeed(double radius) {
    return Math.sqrt(Constants.WGS84_EARTH_MU / radius);
  }
}
