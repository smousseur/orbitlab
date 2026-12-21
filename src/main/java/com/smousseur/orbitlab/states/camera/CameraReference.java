package com.smousseur.orbitlab.states.camera;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.util.Objects;

/**
 * What the camera is placed about, this frame: everything but the orientation and the distance the
 * user chose.
 *
 * @param pivot what it turns about and looks at, in the rendered frame, in solar units
 * @param horizon the frame its orientation is counted in, and whose vertical is up on the screen
 * @param ground the ground it stays over, or {@code null} where there is none to meet
 * @param departure the attitude it had when it took off, or {@code null} outside a flight
 * @param turned how much of the way from that attitude to the pivot it has turned, up to 1
 */
record CameraReference(
    Vector3f pivot, LocalHorizon horizon, GroundStop ground, Quaternion departure, float turned) {

  CameraReference {
    Objects.requireNonNull(pivot, "pivot");
    Objects.requireNonNull(horizon, "horizon");
  }

  /** A point looked at north up, as the planets and the solar system are. */
  static CameraReference northUp(Vector3f pivot) {
    return new CameraReference(pivot, LocalHorizon.WORLD, null, null, 1f);
  }

  /** An object followed over its ground. */
  static CameraReference following(Vector3f pivot, LocalHorizon horizon, GroundStop ground) {
    return new CameraReference(pivot, horizon, ground, null, 1f);
  }
}
