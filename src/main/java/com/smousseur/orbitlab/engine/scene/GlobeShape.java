package com.smousseur.orbitlab.engine.scene;

import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.core.SolarSystemBody;
import org.orekit.utils.Constants;

/**
 * The globe at the centre of the near view, as what it hides is worked out from: an ellipsoid of
 * revolution, a sphere when its two radii are equal.
 *
 * <p>Space is stretched along the pole until the globe is a sphere, where a line of sight meets it
 * by the usual quadratic. Both the hover ({@code GlobeCover}) and the shaders of a mission's trace
 * ({@code MatDefs/Fx/GlobeCover.glsllib}) read it from here: a trace is designated where it is
 * drawn, and nowhere else. So does the sky of a planet ({@code MatDefs/Fx/AirSky.frag}), which
 * stops where the globe starts.
 *
 * @param equatorialRadius the radius at the equator, in the units of the view it is drawn in
 * @param polarRadius the radius at the poles, in the same units
 */
public record GlobeShape(double equatorialRadius, double polarRadius) {

  /**
   * How much smaller than the globe its cover is: 1.3 km on the Earth, against the 0.5 km its
   * facets sink by.
   */
  private static final double SHRINK = 1 - 2e-4;

  /**
   * A body as the near view draws it: the Earth as its ellipsoid, any other as a sphere.
   *
   * @param body the body
   * @return its shape, in the units of the near view
   */
  public static GlobeShape of(SolarSystemBody body) {
    double radius = PlanetRadius.radiusFor(body) * RenderContext.planet(body).unitsPerMeter();
    double flattening = body == SolarSystemBody.EARTH ? Constants.WGS84_EARTH_FLATTENING : 0.0;
    return new GlobeShape(radius, radius * (1 - flattening));
  }

  /**
   * What a length along the pole is lengthened by, as a part of itself, for the globe to be a
   * sphere of its equatorial radius.
   *
   * @return that part, zero for a sphere
   */
  public double stretch() {
    return equatorialRadius / polarRadius - 1;
  }

  /**
   * The radius of the sphere that hides, in the stretched space. <b>It stops short of the
   * ground.</b> The globe drawn is made of flat facets, up to half a kilometre under the ellipsoid
   * of the Earth, and a trace is laid on them where it starts and lands: taken at its full size,
   * the globe would hide the ground end of the traces it carries.
   *
   * @return that radius, in the units of the view
   */
  public double coverRadius() {
    return equatorialRadius * SHRINK;
  }
}
