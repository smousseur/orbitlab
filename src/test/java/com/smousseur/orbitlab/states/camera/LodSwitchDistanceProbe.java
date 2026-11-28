package com.smousseur.orbitlab.states.camera;

import com.jme3.math.FastMath;
import com.jme3.renderer.Camera;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.OrbitCameraConfig;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import com.smousseur.orbitlab.states.mission.MissionRenderer;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Measures, per launcher of the catalog, the camera distance at which a mission object swaps its
 * icon for its 3D mesh and back. It is a probe, not a gate: it asserts nothing. Run with {@code
 * -Dorbitlab.probe=true --tests '*LodSwitchDistanceProbe*'}; the report is written to {@code
 * build/lod-switch-distance.txt}.
 *
 * <p>The projection is {@code LodView.updateScreen}'s own formula, restated here because a {@code
 * LodView} cannot be built without Lemur's GUI globals and an asset manager. Everything it reads is
 * the production value: the orbit camera configuration, the adaptive field of view {@link
 * FarFrustum} derives from the zoom, the near camera's copy of that field of view (as {@link
 * NearCameraSyncAppState} makes it), the 1280×720 window the application opens, and the drawn
 * radius every object of a mission is configured with — half its launcher's height, kept for the
 * whole flight, payload phase and debris included.
 *
 * <p>The switch has a hysteresis: zooming in from the icon, the mesh appears once the projected
 * radius reaches {@value #ENTER_3D_PX} px; zooming out from the mesh, the icon comes back once it
 * falls under {@value #LEAVE_3D_PX} px. Both distances are reported.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class LodSwitchDistanceProbe {

  private static final int WINDOW_WIDTH = 1280;
  private static final int WINDOW_HEIGHT = 720;
  private static final float ENTER_3D_PX = 10f;
  private static final float LEAVE_3D_PX = 6f;

  /** Upper end of the sweep, in solar units: 10 000 km, far beyond any switch. */
  private static final float SWEEP_MAX_SOLAR = 1e-2f;

  private static final int SWEEP_STEPS = 4_000;

  private final List<String> report = new ArrayList<>();

  @Test
  void switchDistancePerLauncher() throws IOException {
    OrbitCameraConfig config = OrbitCameraConfig.defaultForSystemRadius(1f);
    double unitsPerMeter = RenderContext.planet(SolarSystemBody.EARTH).unitsPerMeter();
    float solarToNear = (float) RenderContext.ratioSolarToPlanetPerUnit();
    float focus = MissionRenderer.SPACECRAFT_FOCUS_DISTANCE_SOLAR_UNITS;

    report.add(
        String.format(
            Locale.ROOT,
            "window %dx%d, spacecraft focus %.0f m, hysteresis %.0f px in / %.0f px out",
            WINDOW_WIDTH,
            WINDOW_HEIGHT,
            focus * solarToNear * 1000.0,
            ENTER_3D_PX,
            LEAVE_3D_PX));
    report.add(
        "launcher | height m | px at focus | fov at focus | 3D on below (km, fov) | icon back above"
            + " (km, fov)");

    for (LauncherModel launcher : Launchers.all()) {
      double radiusUnits = launcher.heightMeters() / 2.0 * unitsPerMeter;
      Sample atFocus = sample(config, focus, solarToNear, radiusUnits);
      Sample enter = null;
      Sample leave = null;
      double ratio = Math.pow(SWEEP_MAX_SOLAR / focus, 1.0 / SWEEP_STEPS);
      for (int i = 0; i <= SWEEP_STEPS; i++) {
        float distance = (float) (focus * Math.pow(ratio, i));
        Sample s = sample(config, distance, solarToNear, radiusUnits);
        if (enter == null && s.projectedPx < ENTER_3D_PX) {
          enter = s;
        }
        if (leave == null && s.projectedPx < LEAVE_3D_PX) {
          leave = s;
        }
      }
      report.add(
          String.format(
              Locale.ROOT,
              "%s | %.1f | %.1f | %.2f° | %s | %s",
              launcher.id(),
              launcher.heightMeters(),
              atFocus.projectedPx,
              atFocus.fovDegrees,
              describe(enter),
              describe(leave)));
    }

    Path out = Path.of("build/lod-switch-distance.txt");
    Files.createDirectories(out.getParent());
    Files.write(out, report, StandardCharsets.UTF_8);
    report.forEach(System.out::println);
  }

  /**
   * One camera distance: the far frustum the orbit camera would apply, the near camera's field of
   * view derived from it, and the projected radius {@code LodView} computes from that near camera.
   */
  private static Sample sample(
      OrbitCameraConfig config, float distanceSolar, float solarToNear, double radiusUnits) {
    Camera far = new Camera(WINDOW_WIDTH, WINDOW_HEIGHT);
    FarFrustum.of(config, distanceSolar, 0f).applyTo(far);

    float halfFovY = FastMath.atan2(far.getFrustumTop(), far.getFrustumNear());
    Camera near = new Camera(WINDOW_WIDTH, WINDOW_HEIGHT);
    near.setFrustumPerspective(
        halfFovY * 2f * FastMath.RAD_TO_DEG, (float) WINDOW_WIDTH / WINDOW_HEIGHT, 0.001f, 1_000f);

    float distance = distanceSolar * solarToNear;
    float tanHalfFov = Math.max(1e-6f, near.getFrustumTop() / near.getFrustumNear());
    float projectedPx = (float) (radiusUnits / distance) * (near.getHeight() * 0.5f) / tanHalfFov;
    return new Sample(distance, halfFovY * 2f * FastMath.RAD_TO_DEG, projectedPx);
  }

  private static String describe(Sample s) {
    return s == null
        ? "beyond sweep"
        : String.format(Locale.ROOT, "%.2f km, %.2f°", s.distanceKm, s.fovDegrees);
  }

  private record Sample(float distanceKm, float fovDegrees, float projectedPx) {}
}
