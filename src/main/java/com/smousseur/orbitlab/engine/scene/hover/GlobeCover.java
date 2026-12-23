package com.smousseur.orbitlab.engine.scene.hover;

import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.scene.PlanetRadius;
import org.orekit.utils.Constants;

/**
 * What the globe at the centre of the near view hides: everything deeper than its near face, on the
 * disc it is drawn on.
 *
 * <p>The globe is an ellipsoid of revolution, a sphere when its two radii are equal. Space is
 * stretched along its pole until it is a sphere, where a ray through a pixel meets it by the usual
 * quadratic; the stretching leaves the place along the ray unchanged, so the root is the view depth
 * itself.
 *
 * <p><b>It stops short of the ground.</b> The globe drawn is made of flat facets, up to half a
 * kilometre under the ellipsoid of the Earth, and a trace is laid on them where it starts and
 * lands: taken at its full size, the globe would hide the ground end of the traces it carries.
 *
 * <p>Holds the camera's pose as it was when built: one is made each time the cursor is looked up.
 */
public final class GlobeCover implements ScreenCover {

  /**
   * How much smaller than the globe the cover is: 1.3 km on the Earth, against the 0.5 km its
   * facets sink by.
   */
  private static final double SHRINK = 1 - 2e-4;

  private final double left;
  private final double bottom;
  private final double slopePerPixelX;
  private final double slopePerPixelY;

  /** The ray through a pixel, in the stretched space: forward + slopeX right + slopeY up. */
  private final double[] forward;

  private final double[] right;
  private final double[] up;

  /** From the globe's centre to the camera, in the stretched space. */
  private final double[] eye;

  /** The part of the quadratic no pixel changes; negative with the camera inside the globe. */
  private final double outside;

  /**
   * @param camera the camera the globe is drawn with, a perspective one
   * @param centre the globe's centre, in the world of that camera
   * @param pole the direction of the globe's pole there, a unit vector
   * @param equatorialRadius the radius at the equator, in the units of that world
   * @param polarRadius the radius at the poles
   */
  public GlobeCover(
      Camera camera, Vector3f centre, Vector3f pole, double equatorialRadius, double polarRadius) {
    double near = camera.getFrustumNear();
    slopePerPixelX =
        (camera.getFrustumRight() - camera.getFrustumLeft())
            / near
            / ((camera.getViewPortRight() - camera.getViewPortLeft()) * camera.getWidth());
    slopePerPixelY =
        (camera.getFrustumTop() - camera.getFrustumBottom())
            / near
            / ((camera.getViewPortTop() - camera.getViewPortBottom()) * camera.getHeight());
    left =
        camera.getViewPortLeft() * camera.getWidth()
            - camera.getFrustumLeft() / near / slopePerPixelX;
    bottom =
        camera.getViewPortBottom() * camera.getHeight()
            - camera.getFrustumBottom() / near / slopePerPixelY;

    double stretch = equatorialRadius / polarRadius - 1;
    forward = stretched(camera.getDirection(), pole, stretch);
    right = stretched(camera.getLeft().negate(), pole, stretch);
    up = stretched(camera.getUp(), pole, stretch);
    eye = stretched(camera.getLocation().subtract(centre), pole, stretch);
    double radius = equatorialRadius * SHRINK;
    outside = dot(eye, eye) - radius * radius;
  }

  /**
   * The cover of a body as the near view draws it: the Earth as its ellipsoid, any other as a
   * sphere. The Earth's pole is taken where the inertial frame has it, up in the scene: the two are
   * a fraction of a degree apart, some fifty metres on the flattening.
   *
   * @param camera the near camera
   * @param body the body
   * @param centre its centre, in the world of the near view
   * @return its cover
   */
  public static GlobeCover of(Camera camera, SolarSystemBody body, Vector3f centre) {
    double radius = PlanetRadius.radiusFor(body) * RenderContext.planet(body).unitsPerMeter();
    double flattening = body == SolarSystemBody.EARTH ? Constants.WGS84_EARTH_FLATTENING : 0.0;
    return new GlobeCover(camera, centre, Vector3f.UNIT_Y, radius, radius * (1 - flattening));
  }

  @Override
  public float depthAt(float x, float y) {
    if (outside <= 0) {
      return Float.POSITIVE_INFINITY;
    }
    double slopeX = (x - left) * slopePerPixelX;
    double slopeY = (y - bottom) * slopePerPixelY;
    double dx = forward[0] + slopeX * right[0] + slopeY * up[0];
    double dy = forward[1] + slopeX * right[1] + slopeY * up[1];
    double dz = forward[2] + slopeX * right[2] + slopeY * up[2];
    double squared = dx * dx + dy * dy + dz * dz;
    double approach = -(dx * eye[0] + dy * eye[1] + dz * eye[2]);
    double discriminant = approach * approach - squared * outside;
    if (approach <= 0 || discriminant < 0) {
      return Float.POSITIVE_INFINITY;
    }
    return (float) ((approach - Math.sqrt(discriminant)) / squared);
  }

  private static double[] stretched(Vector3f vector, Vector3f pole, double stretch) {
    double along =
        ((double) vector.x * pole.x + (double) vector.y * pole.y + (double) vector.z * pole.z)
            * stretch;
    return new double[] {
      vector.x + along * pole.x, vector.y + along * pole.y, vector.z + along * pole.z
    };
  }

  private static double dot(double[] a, double[] b) {
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
  }
}
