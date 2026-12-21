package com.smousseur.orbitlab.states.camera;

import com.jme3.math.Vector3f;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.scene.PlanetRadius;
import com.smousseur.orbitlab.engine.scene.planet.GroundCorrection;
import com.smousseur.orbitlab.engine.view.JmeVectorAdapter;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.states.mission.MissionRenderer;
import com.smousseur.orbitlab.states.mission.ObjectFraming;
import java.util.Optional;
import java.util.function.ToDoubleFunction;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.orekit.time.AbsoluteDate;

/**
 * An object of a mission as the camera states see it this frame: where it is drawn, the frame of
 * the place it is at, and the ground under it.
 *
 * <p>The one reading the floating origin, the orbit camera and the flights share. They centre the
 * frame on the object, turn about it and fly to it, and what each reads has to be what the others
 * read: the same sample, at the same date.
 *
 * @param object the object
 * @param framing how it is drawn
 * @param now the date it was read at
 */
record FollowedSight(FollowedObject object, ObjectFraming framing, AbsoluteDate now) {

  /**
   * How near the Earth's equatorial radius (m) a place has to be for its height to be read off the
   * drawn globe: well over the 21 km its poles are flattened by. Further out, or deep underground,
   * the height is counted from the ground at that radius, on the same line from the centre.
   */
  private static final double NEAR_THE_GROUND_METERS = 50_000.0;

  /**
   * Reads an object at the clock's date.
   *
   * @param context the application context
   * @param object the object, may be {@code null}
   * @return what is seen of it, or empty when there is no object or its trajectory is being
   *     recomputed
   */
  static Optional<FollowedSight> of(ApplicationContext context, FollowedObject object) {
    if (object == null) {
      return Optional.empty();
    }
    AbsoluteDate now = context.clock().now();
    return context
        .missionContext()
        .ephemerisOf(object)
        .map(
            ephemeris ->
                new FollowedSight(object, framingOf(context, object, ephemeris, now), now));
  }

  private static ObjectFraming framingOf(
      ApplicationContext context,
      FollowedObject object,
      MissionEphemeris ephemeris,
      AbsoluteDate now) {
    MissionRenderer renderer = context.getMissionRenderer(object.mission());
    return renderer == null
        ? ObjectFraming.of(MissionRenderer.renderedPointOf(ephemeris, now))
        : renderer.framingOf(object, ephemeris, now);
  }

  /** The body its coordinates are about. */
  SolarSystemBody body() {
    return framing.point().arc().body();
  }

  /** Where it is drawn, from that body's centre, in the world's axes, in solar units. */
  Vector3f position() {
    return JmeVectorAdapter.toJmeBodyRelativePosition(
            framing.point().position(), RenderContext.planet(body()))
        .divideLocal((float) RenderContext.ratioSolarToPlanetPerUnit());
  }

  /** The middle of what is drawn of it, from where it is drawn, in solar units. */
  Vector3f middle() {
    return framing.middle().divide((float) RenderContext.ratioSolarToPlanetPerUnit());
  }

  /**
   * The frame of the place it is at.
   *
   * @param last the frame it was seen in so far, or {@code null}
   */
  LocalHorizon horizon(LocalHorizon last) {
    return LocalHorizon.of(
        world(framing.point().position().normalize()), world(framing.point().velocity()), last);
  }

  private Vector3f world(Vector3D icrf) {
    return JmeVectorAdapter.toVector3f(
        RenderContext.planet(body()).axisConvention().icrfToJme(icrf));
  }

  /** Where the camera settles around it when it flies to it. */
  CameraStation arrival() {
    double fromCentre = framing.point().position().getNorm();
    double ground = fromCentre - Math.max(0.0, framing.point().altitudeMeters());
    return new CameraStation(
        framing.arrivalDistance(), LocalHorizon.arrivalAt(Math.acos(ground / fromCentre)));
  }

  /** What the view that follows it has to know of it. */
  FollowedView.Subject subject(LocalHorizon last) {
    return new FollowedView.Subject(
        object, body(), framing.shape(), horizon(last), framing.seat(), framing.middle());
  }

  /**
   * The ground a camera turning about a point near the object has to stay over.
   *
   * @param pivot that point, from where the object is drawn, in the world's axes, in solar units
   */
  GroundStop ground(Vector3f pivot) {
    Vector3D drawnAt =
        RenderContext.planet(body()).axisConvention().icrfToJme(framing.point().position());
    return new GroundStop(
        drawnAt.add(RenderContext.SOLAR_METERS_PER_UNIT, JmeVectorAdapter.toVector3D(pivot)),
        heightOverTheGroundOf(body()));
  }

  /**
   * How high a place near the object is over the drawn ground.
   *
   * @param place the place, from where the object is drawn, in the world's axes, in solar units
   * @return its height, in metres; {@code NaN} while the ground is not known
   */
  double heightOverTheGround(Vector3f place) {
    return ground(place).pivotHeight();
  }

  private ToDoubleFunction<Vector3D> heightOverTheGroundOf(SolarSystemBody body) {
    double radius = PlanetRadius.radiusFor(body);
    if (body != SolarSystemBody.EARTH) {
      return place -> place.getNorm() - radius;
    }
    Optional<GroundCorrection> drawnGround = GroundCorrection.at(now);
    return place -> {
      if (drawnGround.isEmpty()) {
        return Double.NaN;
      }
      double overTheEquator = place.getNorm() - radius;
      double beyond = Math.abs(overTheEquator) > NEAR_THE_GROUND_METERS ? overTheEquator : 0.0;
      Vector3D near = beyond == 0.0 ? place : place.scalarMultiply(radius / place.getNorm());
      return beyond
          + drawnGround
              .get()
              .heightAbove(RenderContext.planet(body).axisConvention().jmeToIcrf(near));
    };
  }
}
