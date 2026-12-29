package com.smousseur.orbitlab.states.camera;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.view.FocusView;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.app.view.ViewMode;
import java.util.Objects;

/**
 * Synchronizes the near viewport camera with the main (far) camera every frame.
 *
 * <p>The far camera works in solar-scale units (1 unit = 1e9 m) while the near camera works in
 * km-scale units (1 unit = 1e3 m). This state copies the far camera's position (scaled by {@link
 * #SOLAR_TO_KM}) and rotation so both viewports share the same viewpoint, and derives the
 * field-of-view angle from the far camera so they stay angularly aligned.
 *
 * <p>The near camera's near/far clip planes are <em>not</em> scaled from the far camera: doing so
 * would multiply the far cam's ~100 km minimum near plane by 1e6, producing an unusable near
 * frustum when the far camera is close to its pivot (e.g. when focused on a spacecraft). Instead,
 * the near viewport owns its own depth range, sized for planet/spacecraft scale content from the
 * camera's distance to the near-view origin — see {@link #nearPlane}, which is where the viewport's
 * depth precision is actually decided.
 */
public final class NearCameraSyncAppState extends BaseAppState {

  /**
   * Conversion factor: 1 solar unit = 1e9 m, 1 km unit = 1e3 m → ratio = 1e6. Multiply far camera
   * position by this to get near camera position in km units.
   */
  private static final float SOLAR_TO_KM = (float) RenderContext.ratioSolarToPlanetPerUnit();

  /** Safety floor for the near plane, 5 m: only ever reached if the camera lands on the origin. */
  private static final float NEAR_MIN = 0.005f;

  private static final float NEAR_MAX = 500f;

  /**
   * Floor on the near viewport's far clip plane, in km units.
   *
   * <p><b>Sized by the content, not by the camera.</b> In spacecraft view {@code distToOrigin} is
   * half a kilometre, so {@code distToOrigin · 10} is nothing and this floor is what the far plane
   * actually is. At 100 000 km it cut a lunar transfer at a quarter of its length: the trace
   * reaches 384 400 km and everything past the floor was clipped away before any depth question
   * arose.
   *
   * <p><b>And raising it is free.</b> The near viewport's depth resolution is {@code Δz = 2⁻²⁴ · z²
   * · (1/near − 1/far)}, and with {@code near = 0.1} the two terms are {@code 10} against {@code 2
   * × 10⁻⁶}: going from 100 000 to 500 000 km moves the depth step by 8 × 10⁻⁷ %. {@code
   * NearFrustumDepthTest.loweringTheFarPlaneChangesNothing} already pinned that property in the
   * other direction, and it is what licenses this value.
   */
  static final float FAR_MIN = 500_000f;

  private static final float FAR_MAX = 100_000_000f;

  /**
   * Near-plane factor in spacecraft view. The depth resolution of the near viewport is {@code Δz =
   * 2⁻²⁴ · z² · (1/near − 1/far)}, so with {@code far ≫ near} the near plane alone decides it — the
   * far plane contributes nothing measurable, which is why it is left alone here.
   *
   * <p>At the focus distance the old factor of {@code 5e-4} pinned the near plane to its floor,
   * giving ~274 km per depth step at the Earth's distance: a 400 km LEO trajectory sat about one
   * and a half steps above the surface and won or lost the depth test per pixel and per frame — the
   * line scintillating over the Earth's disc. At {@code 0.2} the near plane is a fifth of the focus
   * distance — 70 m since PHY-8 / L5 brought that distance to 350 m — one step is ~39 km, and the
   * orbit clears the surface by ten of them. The margin narrowed with the distance and the reason
   * it was raised is still met by an order of magnitude.
   *
   * <p>Nothing is given up for it: in spacecraft view the closest content <em>is</em> the focused
   * spacecraft, sitting on the near origin, so {@code distToOrigin} is the distance to it. A factor
   * of 0.2 keeps the whole model in front of the plane whatever the launcher's height, the plane
   * being derived from a distance that is itself five times the tallest of them.
   */
  private static final float SPACECRAFT_NEAR_FACTOR = 0.2f;

  /**
   * Ceiling on what {@link #SPACECRAFT_NEAR_FACTOR} may produce, in km units.
   *
   * <p>"The closest content is the spacecraft at the origin" is only true while the camera stays
   * near it. Pull the camera {@code d} km towards the nadir from a spacecraft 400 km up and the
   * ground beneath it is {@code 400 − d} km away — shrinking as {@code 0.2·d} grows, the two
   * crossing at ~334 km. Past that the near plane would cut a hole in the planet under the camera:
   * one artefact traded for a worse one.
   *
   * <p>1 km pushes that crossing out to the last kilometre before the surface, and costs nothing
   * where it matters: the cap is inactive below 5 km of zoom, so the whole spacecraft view keeps
   * the proportional plane, and even when it does engage the depth step at the Earth's distance is
   * ~2.7 km against the 274 km this fix set out to remove.
   */
  private static final float SPACECRAFT_NEAR_MAX = 1f;

  /**
   * How near the plane comes to a satellite flying alone, in km units: thirty metres from the
   * camera, or ten metres short of the satellite when the camera is nearer than that. Its solar
   * arrays and its antennas hold in those ten metres.
   *
   * <p>The launchers are framed from 350 m, a satellite from 40 m: a fifth of that is a plane at 8
   * m, where a depth step at the Earth's distance from a geostationary orbit is wider than the
   * Earth is deep, and its far side shows through the near one.
   *
   * <p>Thirty metres is enough for the globe and not for what turns low about it: the step is still
   * 2 500 km there. No plane that leaves the satellite in the image can do better, so the missions'
   * traces do not rely on it to know what the globe hides, see {@code
   * AssetFactory.hideBehindGlobe}.
   */
  private static final float SATELLITE_NEAR = 0.030f;

  private static final float SATELLITE_CLEARANCE = 0.010f;

  /**
   * How near the plane comes to the ground, as a part of the camera's height over it. The ground
   * right under a camera that looks down is met at that height, and in the corners of the widest
   * field of view at two thirds of it.
   */
  private static final float GROUND_NEAR_FACTOR = 0.5f;

  /**
   * Near-plane factor everywhere else. Deliberately far more conservative than {@link
   * #SPACECRAFT_NEAR_FACTOR}, because the assumption that licenses that one does not hold here: in
   * planet view the origin is the body's <em>centre</em> and the closest content is its surface, a
   * planetary radius nearer. The two factors merge the day the near plane is driven by the actual
   * content of the viewport.
   */
  private static final float DEFAULT_NEAR_FACTOR = 0.0005f;

  private final ApplicationContext context;
  private final Camera nearCam;
  private Camera farCam;

  /**
   * Creates a sync state for the given near viewport camera.
   *
   * @param context the application context, read for the active view mode
   * @param nearCam the near viewport camera to keep in sync with the main camera
   */
  public NearCameraSyncAppState(ApplicationContext context, Camera nearCam) {
    this.context = Objects.requireNonNull(context, "context");
    this.nearCam = Objects.requireNonNull(nearCam, "nearCam");
  }

  @Override
  protected void initialize(Application app) {
    farCam = app.getCamera();
  }

  @Override
  public void update(float tpf) {
    // Convert position from solar-scale (1 unit = 1e9 m) to km-scale (1 unit = 1e3 m).
    Vector3f farPos = farCam.getLocation();
    nearCam.setLocation(farPos.mult(SOLAR_TO_KM));
    nearCam.setRotation(farCam.getRotation());

    // Derive the vertical FoV angle from the far cam's current (possibly adaptive) frustum
    // and apply it to the near cam with our own fixed near/far planes. This keeps the two
    // viewports angularly locked while decoupling their depth ranges.
    float farNear = farCam.getFrustumNear();
    float farTop = farCam.getFrustumTop();
    float halfFovY = FastMath.atan2(farTop, farNear);
    float fovYDeg = halfFovY * 2f * FastMath.RAD_TO_DEG;
    float aspect = (float) nearCam.getWidth() / Math.max(1, nearCam.getHeight());

    float distToOrigin = nearCam.getLocation().length();
    // The mode of the frame and not of the focus: a flight brings the camera down to an object
    // before the focus is on it.
    FocusView view = context.focusView();
    float near =
        view.renderCentreMode() != ViewMode.SPACECRAFT
            ? nearPlane(view.renderCentreMode(), distToOrigin)
            : FollowedSight.of(context, view.renderCentreObject())
                .map(sight -> nearPlaneAround(sight, farPos, distToOrigin))
                .orElseGet(() -> nearPlane(ViewMode.SPACECRAFT, distToOrigin));
    float far = FastMath.clamp(distToOrigin * 10f, FAR_MIN, FAR_MAX);
    nearCam.setFrustumPerspective(fovYDeg, aspect, near, far);
  }

  private static float nearPlaneAround(FollowedSight sight, Vector3f farPos, float distToOrigin) {
    float toTheObject =
        sight.framing().inEmptySpace()
            ? nearPlaneToASatellite(distToOrigin)
            : nearPlane(ViewMode.SPACECRAFT, distToOrigin);
    return nearPlaneOverTheGround(toTheObject, sight.heightOverTheGround(farPos) / 1000.0);
  }

  /**
   * The near clip plane to use, given how far the camera sits from the near-view origin. Package
   * private so the depth budget it buys can be pinned by a test without a GL context.
   *
   * @param mode the active view mode, which decides what the origin means and therefore how close
   *     the plane may safely be pulled
   * @param distToOrigin the camera's distance to the near-view origin, in km units
   * @return the near plane distance, in km units
   */
  static float nearPlane(ViewMode mode, float distToOrigin) {
    if (mode == ViewMode.SPACECRAFT) {
      return FastMath.clamp(distToOrigin * SPACECRAFT_NEAR_FACTOR, NEAR_MIN, SPACECRAFT_NEAR_MAX);
    }
    return FastMath.clamp(distToOrigin * DEFAULT_NEAR_FACTOR, NEAR_MIN, NEAR_MAX);
  }

  /**
   * The near clip plane to use around a satellite alone in empty space, where nothing is drawn
   * nearer than the satellite itself: no launcher stage beside it, no plasma.
   *
   * @param distToOrigin the camera's distance to the satellite, in km units
   * @return the near plane distance, in km units
   */
  static float nearPlaneToASatellite(float distToOrigin) {
    return Math.max(
        nearPlane(ViewMode.SPACECRAFT, distToOrigin),
        Math.min(distToOrigin - SATELLITE_CLEARANCE, SATELLITE_NEAR));
  }

  /**
   * The near clip plane to use over the ground: a camera that rests on it has it nearer than what
   * it looks at, and would see through it.
   *
   * @param near the plane what is looked at asks for, in km units
   * @param heightKm the camera's height over the drawn ground; {@code NaN} while it is not known
   * @return the near plane distance, in km units
   */
  static float nearPlaneOverTheGround(float near, double heightKm) {
    return heightKm > 0.0
        ? Math.max(NEAR_MIN, Math.min(near, (float) heightKm * GROUND_NEAR_FACTOR))
        : near;
  }

  @Override
  protected void cleanup(Application app) {}

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}
}
