package com.smousseur.orbitlab.states.camera;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.engine.Easing;
import java.util.Objects;

/**
 * What the camera turns about while it follows an object: the middle of what is drawn of it, in the
 * frame of the place it is at ({@link LocalHorizon}).
 *
 * <p>Both follow the object at once, whatever the speed of the clock. Both also jump at times: the
 * middle when a stage is gone, the frame when the object passes from the Earth's arc to the Moon's,
 * whose vertical has nothing to do with it. Over those jumps the view glides, for one second of
 * real time and not of the clock's, so it is as long to look at in fast motion. The camera stays
 * free meanwhile: the glide moves the frame the mouse turns it in, never its place in that frame.
 *
 * <p>No scene graph and no clock here: the caller hands over a {@link Subject} per frame.
 */
final class FollowedView {

  /** How long (real seconds) the view takes to glide over a jump. */
  static final float GLIDE_SECONDS = 1f;

  private static final float KM_TO_SOLAR =
      (float) (1.0 / RenderContext.ratioSolarToPlanetPerUnit());

  /**
   * An object as it is drawn this frame. Every offset is in the world's axes, in km.
   *
   * @param object the object followed; another one is looked at afresh
   * @param body the body it flies about: the view turns to its new frame when it changes
   * @param shape what is drawn of it: the view glides to its new middle when it changes
   * @param horizon the frame of the place it is at
   * @param seat from the point it flies through to the point it is drawn at, the camera's origin
   * @param middle from the point it is drawn at to the middle of what is drawn
   */
  record Subject(
      Object object,
      Object body,
      Object shape,
      LocalHorizon horizon,
      Vector3f seat,
      Vector3f middle) {
    Subject {
      Objects.requireNonNull(object, "object");
      Objects.requireNonNull(body, "body");
      Objects.requireNonNull(shape, "shape");
      Objects.requireNonNull(horizon, "horizon");
      Objects.requireNonNull(seat, "seat");
      Objects.requireNonNull(middle, "middle");
    }
  }

  private Subject subject;

  /** The frame shown: the subject's own, but for what is left of a glide. */
  private LocalHorizon horizon = LocalHorizon.WORLD;

  /**
   * Where the view aims, from the point the object flies through (km), in the object's own frame
   * and not the one shown: what is drawn of it turns at once with that frame.
   */
  private Vector3f aim = new Vector3f();

  /** How far aside of the object the user moved the view, in the frame shown (solar units). */
  private final Vector3f aside = new Vector3f();

  private Quaternion turnLeft = new Quaternion();
  private Vector3f aimLeft = new Vector3f();
  private float glided = GLIDE_SECONDS;

  /**
   * Follows an object for one more frame.
   *
   * @param next the object as it is drawn this frame
   * @param tpf the frame's duration, in real seconds
   */
  void follow(Subject next, float tpf) {
    Vector3f nextAim = next.horizon().toLocal(next.seat().add(next.middle()));
    if (subject == null || !subject.object().equals(next.object())) {
      stop();
    } else if (!subject.body().equals(next.body())) {
      // What is drawn of it has turned around already, its nose following a flight counted from
      // the new body: where the view aimed at is no longer on it.
      glideFrom(next.horizon(), new Vector3f());
    } else if (!subject.shape().equals(next.shape())) {
      glideFrom(next.horizon(), aim.subtract(nextAim));
    }
    subject = next;
    glided = Math.min(GLIDE_SECONDS, glided + Math.max(0f, tpf));
    float left = 1f - Easing.SMOOTHSTEP.apply(glided / GLIDE_SECONDS);
    horizon = next.horizon().turnedBy(turnLeft, left);
    aim = nextAim.add(aimLeft.mult(left));
  }

  private void glideFrom(LocalHorizon next, Vector3f aimToLeave) {
    turnLeft = horizon.turnFrom(next);
    aimLeft = aimToLeave;
    glided = 0f;
  }

  /** Forgets the object: the next one, be it the same, is looked at afresh. */
  void stop() {
    subject = null;
    aside.set(Vector3f.ZERO);
    glided = GLIDE_SECONDS;
  }

  /**
   * Moves the view aside of the object, for as long as it is followed.
   *
   * @param delta by how much, in the world's axes, in solar units
   */
  void pan(Vector3f delta) {
    aside.addLocal(horizon.toLocal(delta));
  }

  LocalHorizon horizon() {
    return horizon;
  }

  /**
   * What the camera turns about, from the point the object is drawn at.
   *
   * @return the pivot, in the world's axes, in solar units
   */
  Vector3f pivot() {
    return onTheObject().addLocal(horizon.toWorld(aside));
  }

  /**
   * What the camera would turn about had the user moved nothing aside.
   *
   * @return that point, given as {@link #pivot()} is
   */
  Vector3f onTheObject() {
    return subject.horizon().toWorld(aim).subtractLocal(subject.seat()).multLocal(KM_TO_SOLAR);
  }
}
