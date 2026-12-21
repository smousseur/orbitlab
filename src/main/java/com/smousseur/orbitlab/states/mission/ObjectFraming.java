package com.smousseur.orbitlab.states.mission;

import com.jme3.math.Vector3f;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import java.util.Objects;

/**
 * How an object of a mission is drawn at a date, as far as a camera that follows it has to know:
 * where, about what, and how much of it there is to see.
 *
 * @param point the sample it is drawn from, seat included: where the near frame is centred
 * @param seat from the point it flies through to {@code point}, in the world's axes, in km
 * @param middle from {@code point} to the middle of what is drawn, in the world's axes, in km
 * @param shape what is drawn: two equal shapes have their middle at the same place
 * @param bareSatellite whether the satellite alone is left, every launcher stage gone
 * @param besideAPiece whether a piece it released is still right beside it
 */
public record ObjectFraming(
    MissionEphemerisPoint point,
    Vector3f seat,
    Vector3f middle,
    Shape shape,
    boolean bareSatellite,
    boolean besideAPiece) {

  /**
   * How far the camera settles from a satellite flying alone, in solar units: 40 m. At the distance
   * the launchers are framed from, its few metres would cover seven pixels.
   */
  private static final float BARE_SATELLITE_DISTANCE_SOLAR_UNITS = 4e-8f;

  /**
   * What is drawn of an object.
   *
   * @param look the silhouette it wears, or {@code null} for one that never changes
   * @param measured whether its middle is the one of its mesh, rather than worked out before the
   *     mesh is there
   * @param landed whether it lies on the ground
   */
  public record Shape(Object look, boolean measured, boolean landed) {}

  public ObjectFraming {
    Objects.requireNonNull(point, "point");
    Objects.requireNonNull(seat, "seat");
    Objects.requireNonNull(middle, "middle");
    Objects.requireNonNull(shape, "shape");
  }

  /**
   * The framing of an object nothing is known of but its sample: it is looked at where it flies.
   *
   * @param point the sample it would be drawn from
   * @return the framing
   */
  public static ObjectFraming of(MissionEphemerisPoint point) {
    return new ObjectFraming(
        point, new Vector3f(), new Vector3f(), new Shape(null, false, false), false, false);
  }

  /**
   * How far the camera settles from this object.
   *
   * @return the distance, in solar units
   */
  public float arrivalDistance() {
    return bareSatellite
        ? BARE_SATELLITE_DISTANCE_SOLAR_UNITS
        : MissionRenderer.SPACECRAFT_FOCUS_DISTANCE_SOLAR_UNITS;
  }

  /**
   * Whether nothing can be drawn around the satellite: it is alone, the stage it left has gone, and
   * it is too high for the plasma of a re-entry, which reaches ten times as far as the satellite
   * itself.
   *
   * @return {@code true} for a satellite in empty space
   */
  public boolean inEmptySpace() {
    return bareSatellite
        && !besideAPiece
        && (point.arc().body() != SolarSystemBody.EARTH
            || point.altitudeMeters() > DrawnFlightAxis.INERTIAL_FLOOR_M);
  }
}
