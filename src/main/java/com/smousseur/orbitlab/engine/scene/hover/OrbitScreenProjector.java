package com.smousseur.orbitlab.engine.scene.hover;

import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.core.SolarSystemBody;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Projects the orbit ribbons and the missions' traces onto the screen, as polylines in pixels for
 * {@link OrbitHoverDetector}. Of each, only what passes by the cursor is kept, see {@link
 * RibbonScan}.
 *
 * <p><b>It reads what is drawn, not what was computed.</b> The points come from the ribbon's own
 * position buffer and the transform from the geometry's world transform — which is what carries the
 * Moon's ring, whose node follows the Earth every frame, and the offset the floating origin puts on
 * the far root. No other source holds exactly the drawn polyline: {@code OrbitLineFactory} keeps no
 * copy of the points it writes, and the runtime window rewrites the buffer in place.
 *
 * <p>An orbit or a trace whose effective cull hint is {@link Spatial.CullHint#Always} — its own or
 * one inherited from the nodes above it — is not drawn and is left out.
 *
 * <p><b>Reuses its outputs.</b> The list and the {@link ProjectedOrbit}s it holds are the same
 * instances on every frame and are overwritten by the next one, so a frame allocates nothing once
 * each has grown to size. Render thread only.
 */
public final class OrbitScreenProjector {

  private static final SolarSystemBody[] BODIES = SolarSystemBody.values();

  /**
   * How many traces may have an output waiting to be reused. Deleted missions leave theirs behind,
   * small since they only hold what passed by the cursor; past this many all are dropped, and those
   * still drawn made anew.
   */
  private static final int MOST_TRACES_KEPT = 64;

  private final Map<SolarSystemBody, ProjectedOrbit> orbitOutputs =
      new EnumMap<>(SolarSystemBody.class);
  private final Map<HoverSubject, ProjectedOrbit> traceOutputs = new HashMap<>();
  private final List<ProjectedOrbit> projected = new ArrayList<>(BODIES.length);
  private final List<ProjectedOrbit> projectedView = Collections.unmodifiableList(projected);
  private final RibbonScan scan = new RibbonScan();

  /**
   * Starts a frame: empties the list, and sets where the lines to come are looked for.
   *
   * @param x horizontal cursor position, in pixels
   * @param y vertical cursor position, in pixels, from the bottom of the screen
   * @param marginPx how far from the cursor a line is kept, in pixels
   */
  public void lookAround(float x, float y, float marginPx) {
    projected.clear();
    if (traceOutputs.size() > MOST_TRACES_KEPT) {
      traceOutputs.clear();
    }
    scan.lookAround(x, y, marginPx);
  }

  /**
   * Adds the drawn orbits that pass by the cursor, in {@link SolarSystemBody} order.
   *
   * @param camera the camera the orbits are drawn with — the far camera
   * @param orbits the orbit geometries, by body; the map's own order is irrelevant
   * @param stride read one polyline point in {@code stride}; 1 reads them all
   */
  public void addOrbits(Camera camera, Map<SolarSystemBody, Geometry> orbits, int stride) {
    if (stride < 1) {
      throw new IllegalArgumentException("stride must be at least 1, got " + stride);
    }
    for (SolarSystemBody body : BODIES) {
      Geometry orbit = orbits.get(body);
      if (orbit != null) {
        add(
            camera,
            orbit,
            stride,
            orbitOutputs.computeIfAbsent(
                body, key -> new ProjectedOrbit(new HoverSubject.Body(key), true)));
      }
    }
  }

  /**
   * Adds a mission's trace, if it passes by the cursor. All its points are read.
   *
   * @param camera the camera the trace is drawn with — the near camera
   * @param subject what the trace belongs to
   * @param trace the trace's ribbon
   */
  public void addTrace(Camera camera, HoverSubject subject, Geometry trace) {
    add(
        camera,
        trace,
        1,
        traceOutputs.computeIfAbsent(subject, key -> new ProjectedOrbit(key, false)));
  }

  /**
   * @return what was added since {@link #lookAround}, in that order; valid until the next frame
   */
  public List<ProjectedOrbit> projected() {
    return projectedView;
  }

  private void add(Camera camera, Geometry ribbon, int stride, ProjectedOrbit output) {
    if (ribbon.getCullHint() == Spatial.CullHint.Always) {
      return;
    }
    scan.scan(camera, ribbon, stride, output);
    if (!output.isEmpty()) {
      projected.add(output);
    }
  }
}
