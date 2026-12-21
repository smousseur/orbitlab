package com.smousseur.orbitlab.states.camera;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.util.Objects;

/**
 * The frame the camera is turned in: {@code x} ahead, {@code y} up, {@code z} to the right of the
 * flight. A {@link CameraOrientation} is counted in it, so a camera that stays put in this frame
 * keeps its place around what it follows while that object goes round its planet.
 *
 * <p>The planets and the solar system are looked at in {@link #WORLD}, north up. A followed object
 * has the frame of the place it is at: up is the vertical there, ahead the level direction it flies
 * in.
 *
 * @param rotation the rotation from this frame to the world's axes
 */
record LocalHorizon(Quaternion rotation) {

  /** The frame of the planet and solar views: the world's own axes. */
  static final LocalHorizon WORLD = new LocalHorizon(new Quaternion());

  /** Below this level speed (m/s) a flight has no heading. */
  private static final float MIN_HEADING_SPEED = 0.01f;

  /** How far over the centre of the screen the horizon lies when the camera arrives. */
  private static final float ARRIVAL_HORIZON_RAD = (float) Math.toRadians(5.0);

  /** Short of the zenith, where the camera would have no way up: the limit the mouse has too. */
  private static final float MAX_ARRIVAL_ELEVATION_RAD = (float) Math.toRadians(89.0);

  LocalHorizon {
    Objects.requireNonNull(rotation, "rotation");
  }

  /**
   * The frame of a place an object flies over.
   *
   * @param up the vertical there, in the world's axes; any length but zero
   * @param flight the object's velocity, in the world's axes, in m/s
   * @param last the frame the object was seen in so far, whose heading is kept when the flight has
   *     none; {@code null} for none
   * @return the frame
   */
  static LocalHorizon of(Vector3f up, Vector3f flight, LocalHorizon last) {
    Vector3f vertical = up.normalize();
    Vector3f ahead = levelPart(flight, vertical);
    if (ahead.length() < MIN_HEADING_SPEED) {
      LocalHorizon known = last == null ? WORLD : last;
      ahead = levelPart(known.toWorld(Vector3f.UNIT_X), vertical);
      if (ahead.length() < MIN_HEADING_SPEED) {
        ahead = levelPart(known.up(), vertical);
      }
    }
    ahead.normalizeLocal();
    return new LocalHorizon(
        new Quaternion().fromAxes(ahead, vertical, ahead.cross(vertical)).normalizeLocal());
  }

  private static Vector3f levelPart(Vector3f vector, Vector3f vertical) {
    return vector.subtract(vertical.mult(vector.dot(vertical)));
  }

  /**
   * Where the camera stands when it arrives on an object: across its flight, so that it advances to
   * the right of the screen, and just high enough for the horizon to show a little over the centre.
   *
   * @param dipRad how far the horizon lies under the level there, in radians: nothing on the
   *     ground, more and more with the altitude
   * @return the orientation to arrive at, in the object's own frame
   */
  static CameraOrientation arrivalAt(double dipRad) {
    float elevation = Math.min((float) dipRad + ARRIVAL_HORIZON_RAD, MAX_ARRIVAL_ELEVATION_RAD);
    return new CameraOrientation(0f, -elevation);
  }

  /** The vertical, in the world's axes. */
  Vector3f up() {
    return toWorld(Vector3f.UNIT_Y);
  }

  Vector3f toWorld(Vector3f local) {
    return rotation.mult(local);
  }

  Vector3f toLocal(Vector3f world) {
    return rotation.inverse().mult(world);
  }

  /**
   * The orientation that puts the camera in a given direction of the world.
   *
   * @param offset where the camera sits relative to its pivot, in the world's axes
   * @return the matching orientation, counted in this frame
   */
  CameraOrientation orientationOf(Vector3f offset) {
    return CameraOrientation.fromOffsetDirection(toLocal(offset));
  }

  /** What turns {@code from} into this frame, applied on the left: {@code this = turn · from}. */
  Quaternion turnFrom(LocalHorizon from) {
    return rotation.mult(from.rotation.inverse()).normalizeLocal();
  }

  /** This frame turned by a part of a rotation: all of it at 1, nothing at 0. */
  LocalHorizon turnedBy(Quaternion turn, float part) {
    if (part <= FastMath.ZERO_TOLERANCE) {
      return this;
    }
    Quaternion partial = new Quaternion().slerp(new Quaternion(), turn, part).normalizeLocal();
    return new LocalHorizon(partial.mult(rotation).normalizeLocal());
  }
}
