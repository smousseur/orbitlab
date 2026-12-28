package com.smousseur.orbitlab.simulation.mission.attitude;

import org.hipparchus.CalculusFieldElement;
import org.hipparchus.geometry.euclidean.threed.FieldRotation;
import org.hipparchus.geometry.euclidean.threed.FieldVector3D;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.orekit.attitudes.Attitude;
import org.orekit.attitudes.AttitudeProvider;
import org.orekit.attitudes.FieldAttitude;
import org.orekit.frames.Frame;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.FieldAbsoluteDate;
import org.orekit.utils.AngularCoordinates;
import org.orekit.utils.FieldAngularCoordinates;
import org.orekit.utils.FieldPVCoordinates;
import org.orekit.utils.FieldPVCoordinatesProvider;
import org.orekit.utils.PVCoordinates;
import org.orekit.utils.PVCoordinatesProvider;

/**
 * Attitude provider of a launch ascent: the thrust turns from the vertical towards the horizontal
 * for a given time, then keeps the angle above the horizon it has reached.
 *
 * <p>The turn follows a power-law profile: the interpolation factor between the zenith and the
 * horizontal is the share of the turn flown, raised to the configured exponent, times the {@code
 * hold} it ends on. A hold of 1 ends on the horizontal; under 1, the thrust stays {@code atan((1 −
 * hold) / hold)} above it.
 *
 * <p><b>Two modes, and the difference is the whole of MIS-7 §4.</b> By default the horizontal
 * target is {@code vTangential.normalize()}: the thrust stays in the instantaneous {@code (r, v)}
 * plane, which is structurally incapable of changing the orbital plane — measured at ≤ 0.02 % of
 * authority over the commanded azimuth. Given a commanded plane normal {@code ĥ}, the horizontal
 * target becomes {@code (ĥ × r̂).normalize()} instead — the prograde direction <em>in that
 * plane</em> — so the thrust acquires an out-of-plane component for as long as the flown plane
 * differs from it. That is what gives the azimuth authority at last. The thrust never leaves the
 * commanded plane, so whoever builds {@code ĥ} must already have made up for the speed the Earth's
 * rotation gives across the target plane.
 *
 * <p><b>The default mode is byte-for-byte the pre-MIS-7 code</b>. The two horizontal targets are
 * not numerically identical even when the planes coincide, so the commanded mode is strictly opt-in
 * and the calibrated due-east trajectories never take it.
 */
public class GravityTurnAttitudeProvider implements AttitudeProvider {

  private final AbsoluteDate kickDate;
  private final double turnDuration;
  private final double exponent;
  private final double hold;

  /**
   * Unit normal of the commanded orbital plane, or {@code null} in the historical mode. Nullable
   * rather than {@code Optional}: it is read on every integrator substep.
   */
  private final Vector3D commandedPlaneNormal;

  /**
   * Creates a gravity turn attitude provider following the flown plane — the historical behaviour.
   *
   * @param kickDate the date at which the pitch-over begins
   * @param turnDuration how long the thrust turns (s); it then keeps its angle
   * @param exponent the power-law exponent controlling the pitch-over profile (1.0 = linear)
   * @param hold where the turn ends, from 0 for the vertical to 1 for the horizontal
   */
  public GravityTurnAttitudeProvider(
      AbsoluteDate kickDate, double turnDuration, double exponent, double hold) {
    this(kickDate, turnDuration, exponent, hold, null);
  }

  /**
   * Creates a gravity turn attitude provider steering into a commanded orbital plane.
   *
   * @param kickDate the date at which the pitch-over begins
   * @param turnDuration how long the thrust turns (s); it then keeps its angle
   * @param exponent the power-law exponent controlling the pitch-over profile (1.0 = linear)
   * @param hold where the turn ends, from 0 for the vertical to 1 for the horizontal
   * @param commandedPlaneNormal the unit normal of the plane the thrust is held in, or {@code null}
   *     to follow the flown plane
   */
  public GravityTurnAttitudeProvider(
      AbsoluteDate kickDate,
      double turnDuration,
      double exponent,
      double hold,
      Vector3D commandedPlaneNormal) {
    this.kickDate = kickDate;
    this.turnDuration = turnDuration;
    this.exponent = exponent;
    this.hold = hold;
    this.commandedPlaneNormal = commandedPlaneNormal;
  }

  @Override
  public Attitude getAttitude(PVCoordinatesProvider pvProv, AbsoluteDate date, Frame frame) {

    PVCoordinates pv = pvProv.getPVCoordinates(date, frame);
    Vector3D pos = pv.getPosition();
    Vector3D vel = pv.getVelocity();

    Vector3D zenith = pos.normalize();

    // Horizontal (tangential) component of velocity — this is the "orbit plane" direction
    double vRadial = Vector3D.dotProduct(vel, zenith);
    Vector3D vTangential = vel.subtract(new Vector3D(vRadial, zenith));
    Vector3D horizDir;
    if (commandedPlaneNormal != null) {
      // Prograde direction IN the commanded plane, not in the flown one: this is what carries the
      // thrust out of the current plane.
      horizDir = Vector3D.crossProduct(commandedPlaneNormal, zenith).normalize();
    } else if (vTangential.getNormSq() > 1e-6) {
      horizDir = vTangential.normalize();
    } else {
      // Fallback: use velocity direction if no tangential component yet
      horizDir = vel.normalize();
    }

    double dt = date.durationFrom(kickDate);
    double alpha = FastMath.min(1.0, FastMath.max(0.0, dt / turnDuration));
    alpha = hold * Math.pow(alpha, exponent);

    // Interpolate between zenith (vertical) and horizontal (tangential) direction
    // alpha=0 → pure zenith, alpha=1 → pure horizontal (prograde orbit direction)
    Vector3D thrustDir = new Vector3D(1.0 - alpha, zenith, alpha, horizDir).normalize();

    // Build rotation: map spacecraft +X to thrustDir
    Vector3D secondaryHint = Vector3D.crossProduct(thrustDir, zenith);
    if (secondaryHint.getNormSq() < 1e-10) {
      secondaryHint = Vector3D.crossProduct(thrustDir, horizDir);
    }
    Vector3D yDir = secondaryHint.normalize();

    Rotation rot = new Rotation(thrustDir, yDir, Vector3D.PLUS_I, Vector3D.PLUS_J);

    return new Attitude(date, frame, new AngularCoordinates(rot, Vector3D.ZERO));
  }

  @Override
  public <T extends CalculusFieldElement<T>> FieldAttitude<T> getAttitude(
      FieldPVCoordinatesProvider<T> pvProv, FieldAbsoluteDate<T> date, Frame frame) {

    FieldPVCoordinates<T> pv = pvProv.getPVCoordinates(date, frame);
    FieldVector3D<T> pos = pv.getPosition();
    FieldVector3D<T> vel = pv.getVelocity();

    FieldVector3D<T> zenith = pos.normalize();

    // Horizontal (tangential) component of velocity
    T vRadial = FieldVector3D.dotProduct(vel, zenith);
    FieldVector3D<T> vTangential = vel.subtract(new FieldVector3D<>(vRadial, zenith));
    FieldVector3D<T> horizDir;
    if (commandedPlaneNormal != null) {
      // Same commanded-plane target as the real-valued path above.
      horizDir =
          FieldVector3D.crossProduct(
                  new FieldVector3D<>(pos.getX().getField(), commandedPlaneNormal), zenith)
              .normalize();
    } else if (vTangential.getNormSq().getReal() > 1e-6) {
      horizDir = vTangential.normalize();
    } else {
      horizDir = vel.normalize();
    }

    T dt = date.durationFrom(kickDate);
    T zero = dt.getField().getZero();
    T one = dt.getField().getOne();
    T alphaRaw = FastMath.min(one, FastMath.max(zero, dt.divide(turnDuration)));
    T alpha = FastMath.pow(alphaRaw, exponent).multiply(hold);
    T oneMinusAlpha = one.subtract(alpha);

    // Interpolate between zenith and horizontal direction
    FieldVector3D<T> thrustDir =
        new FieldVector3D<>(oneMinusAlpha, zenith, alpha, horizDir).normalize();

    // Secondary axis
    FieldVector3D<T> secondaryHint = FieldVector3D.crossProduct(thrustDir, zenith);
    if (secondaryHint.getNormSq().getReal() < 1e-10) {
      secondaryHint = FieldVector3D.crossProduct(thrustDir, horizDir);
    }
    FieldVector3D<T> yDir = secondaryHint.normalize();

    FieldRotation<T> rot =
        new FieldRotation<>(
            thrustDir,
            yDir,
            new FieldVector3D<>(dt.getField(), Vector3D.PLUS_I),
            new FieldVector3D<>(dt.getField(), Vector3D.PLUS_J));

    return new FieldAttitude<>(
        date,
        frame,
        new FieldAngularCoordinates<>(
            rot,
            new FieldVector3D<>(dt.getField(), Vector3D.ZERO),
            new FieldVector3D<>(dt.getField(), Vector3D.ZERO)));
  }
}
