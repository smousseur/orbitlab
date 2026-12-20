package com.smousseur.orbitlab.states.camera;

import com.jme3.math.Vector3f;
import com.smousseur.orbitlab.engine.view.JmeVectorAdapter;
import java.util.Objects;
import java.util.function.ToDoubleFunction;
import org.hipparchus.geometry.euclidean.threed.Vector3D;

/**
 * Keeps the camera over the ground of the body its pivot flies over, by raising it around that
 * pivot: pushed down against the ground it slides along it, and it never crosses a planet when it
 * is pulled back from under an orbit.
 *
 * <p>In metres and in double: a camera three hundred metres from a rocket is placed against a globe
 * six thousand kilometres wide.
 *
 * @param pivot what the camera turns about, from the body's centre, in the world's axes (m)
 * @param heightAbove the height (m) over the drawn ground of a place given the same way; {@code
 *     NaN} while the ground is not known, which then stops nothing
 */
record GroundStop(Vector3D pivot, ToDoubleFunction<Vector3D> heightAbove) {

  /** How high (m) over the drawn ground the camera stays. */
  static final double CLEARANCE_METERS = 10.0;

  /** Short of the zenith, as the camera's own limit. */
  private static final double MAX_ELEVATION_RAD = Math.toRadians(89.0);

  /** Raising the camera moves it over another ground; three looks settle it within centimetres. */
  private static final int LOOKS = 4;

  GroundStop {
    Objects.requireNonNull(pivot, "pivot");
    Objects.requireNonNull(heightAbove, "heightAbove");
  }

  /**
   * The orientation nearest to the one wanted that keeps the camera over the ground: the same one
   * when it already does, a higher one otherwise. The heading never changes.
   *
   * @param horizon the frame the orientation is counted in
   * @param wanted the orientation asked for
   * @param distanceMeters how far from its pivot the camera is
   * @return the orientation to apply
   */
  CameraOrientation above(LocalHorizon horizon, CameraOrientation wanted, double distanceMeters) {
    Vector3D level = axis(horizon, new CameraOrientation(wanted.yawRad(), 0f).offsetDirection());
    Vector3D up = axis(horizon, Vector3f.UNIT_Y);
    double alongLevel = pivot.dotProduct(level);
    double alongUp = pivot.dotProduct(up);
    double reach = Math.hypot(alongLevel, alongUp);
    double highest = Math.atan2(alongUp, alongLevel);

    double elevation = -wanted.pitchRad();
    boolean raised = false;
    for (int look = 0; look < LOOKS; look++) {
      Vector3D camera = placeAt(level, up, elevation, distanceMeters);
      double height = heightAbove.applyAsDouble(camera);
      if (!(height < CLEARANCE_METERS)) {
        break;
      }
      // The camera at elevation e is sqrt(p² + d² + 2·d·reach·cos(e − highest)) from the centre:
      // solved for the distance the ground under it asks for.
      double floor = camera.getNorm() - height + CLEARANCE_METERS;
      double needed =
          ((floor - pivot.getNorm()) * (floor + pivot.getNorm()) - distanceMeters * distanceMeters)
              / (2.0 * distanceMeters * reach);
      double lowest = needed >= 1.0 ? highest : highest - Math.acos(Math.max(-1.0, needed));
      if (lowest <= elevation) {
        break;
      }
      elevation = Math.min(lowest, MAX_ELEVATION_RAD);
      raised = true;
    }
    return raised ? new CameraOrientation(wanted.yawRad(), (float) -elevation) : wanted;
  }

  /**
   * How high what the camera turns about is over the drawn ground.
   *
   * @return its height, in metres; {@code NaN} while the ground is not known
   */
  double pivotHeight() {
    return heightAbove.applyAsDouble(pivot);
  }

  private Vector3D placeAt(Vector3D level, Vector3D up, double elevation, double distanceMeters) {
    return new Vector3D(
        1.0,
        pivot,
        distanceMeters * Math.cos(elevation),
        level,
        distanceMeters * Math.sin(elevation),
        up);
  }

  private static Vector3D axis(LocalHorizon horizon, Vector3f local) {
    return JmeVectorAdapter.toVector3D(horizon.toWorld(local)).normalize();
  }
}
