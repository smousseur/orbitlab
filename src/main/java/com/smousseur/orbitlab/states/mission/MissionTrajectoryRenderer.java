package com.smousseur.orbitlab.states.mission;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.app.view.RenderTransform;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.HoverConfig;
import com.smousseur.orbitlab.engine.scene.GlobeShape;
import com.smousseur.orbitlab.engine.scene.RibbonMeshBuilder;
import com.smousseur.orbitlab.engine.scene.hover.OrbitHalo;
import com.smousseur.orbitlab.engine.scene.planet.GroundCorrection;
import com.smousseur.orbitlab.engine.view.JmeVectorAdapter;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryPolyline;
import com.smousseur.orbitlab.ui.mission.MissionPhaseShading;
import java.nio.FloatBuffer;
import java.util.Objects;
import java.util.function.IntFunction;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.orekit.time.AbsoluteDate;

/**
 * Renders a mission's trajectory as a camera-facing ribbon. Receives the pre-computed {@link
 * TrajectoryPolyline} and a prefix bound, and flushes that prefix to a JME mesh each frame. This is
 * a plain object managed by {@link MissionRenderer}, not an AppState.
 *
 * <p>The primitive is a {@code TriangleStrip} expanded by {@code MatDefs/Fx/Ribbon.j3md} rather
 * than a {@code LineStrip}. The architecture below is unchanged — one allocation, a prefix written
 * each frame, an identity guard on the polyline for the colours — and what changes is that two
 * vertices are written per point instead of one, with a tangent, and that the width finally means
 * something: {@code glLineWidth(2)} was clamped back to 1 px by the core profile, which also made
 * the per-run shading of {@code RND-3} nearly unreadable on a trace one pixel wide.
 */
public final class MissionTrajectoryRenderer {

  /**
   * Point capacity: the polyline's budget plus one slot for the interpolated tip at {@code now}.
   * Sized from {@link TrajectoryPolyline#MAX_POINTS} rather than from a constant of its own, so the
   * producer and the buffer cannot drift apart.
   */
  private static final int MAX_POINTS = TrajectoryPolyline.MAX_POINTS + 1;

  /**
   * Width of a mission trace, in screen pixels. Wider than a planetary orbit: it is the object of
   * attention, it carries the phase colours, and it is drawn against a planet rather than against
   * the sky.
   */
  private static final float TRAJECTORY_WIDTH_PX = 1.5f;

  private final String id;
  private final ColorRGBA color;
  private final HoverConfig hover;

  /**
   * Staging for one frame's points, in render units, before the builder expands them into pairs.
   *
   * <p>It exists because a tangent needs its two neighbours: the conversion can no longer stream
   * straight into the vertex buffer one point at a time. Allocated once — the whole point of this
   * class is that the per-frame path allocates nothing but the {@code Vector3D} the conversion
   * already produced.
   */
  private final float[] points = new float[MAX_POINTS * 3];

  private Geometry lineGeometry;
  private TrajectoryPolyline boundTrail;
  private TrailGroundCorrection groundedTrail;
  private CoRotatingTrail coRotatingTrail;

  /** This frame's ground correction, or {@code null} when no vertex can near the ground. */
  private GroundCorrection correctionNow;

  /** This frame's displacements of the low vertices, or {@code null} when none moves. */
  private CoRotatingTrail.Frame carriedNow;

  /** {@link #shiftAt}, bound once so handing it to the markers allocates nothing per frame. */
  private final IntFunction<Vector3D> shiftOfVertex = this::shiftAt;

  private ColorRGBA[] runColors;
  private PhaseNodeMarkers markers;
  private TraceEdge edge;

  /** The ribbon's halo, which owns the opacity of the whole ribbon. */
  private OrbitHalo halo;

  /**
   * @param id the owning object's id, for the names of the geometries
   * @param color the mission's colour, shaded per phase along the ribbon
   * @param hover the hover configuration, for the look of a lit trace
   */
  public MissionTrajectoryRenderer(String id, ColorRGBA color, HoverConfig hover) {
    this.id = Objects.requireNonNull(id, "id");
    this.color = Objects.requireNonNull(color, "color");
    this.hover = Objects.requireNonNull(hover, "hover");
  }

  /**
   * Creates the ribbon mesh, material, and geometry, and attaches them to the given node.
   *
   * @param nearOrbitsNode the scene node for near-viewport orbit lines
   */
  public void initialize(Node nearOrbitsNode) {
    Mesh mesh = RibbonMeshBuilder.allocate(MAX_POINTS, false, true);

    // White, because the ribbon shader multiplies Color by the vertex colour just as Unshaded did:
    // keeping the mission colour here would turn the buffer into a multiplier, and a burn has to
    // brighten *above* the mission colour, which a multiplier cannot do.
    Material mat = AssetFactory.get().createRibbon(ColorRGBA.White, TRAJECTORY_WIDTH_PX, true);

    // Keyed on the id, not the name: duplicate names must not produce colliding geometry names.
    lineGeometry = new Geometry("MissionTrajectory-" + id, mesh);
    lineGeometry.setMaterial(mat);
    // The edge fade is an alpha ramp, so the trace belongs in the transparent bucket — where it is
    // still depth-tested, and therefore still disappears behind a spacecraft.
    lineGeometry.setQueueBucket(RenderQueue.Bucket.Transparent);
    edge = new TraceEdge(nearOrbitsNode, id, lineGeometry);
    nearOrbitsNode.attachChild(lineGeometry);
    halo = new OrbitHalo(mat, hover);

    markers = new PhaseNodeMarkers();
    markers.initialize(nearOrbitsNode, id);
  }

  /**
   * Shows/hides the trajectory line.
   *
   * @param visible whether to show or hide
   */
  public void setVisible(boolean visible) {
    if (lineGeometry != null) {
      lineGeometry.setCullHint(visible ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
      edge.setVisible(visible);
    }
    if (markers != null) {
      markers.setVisible(visible);
    }
  }

  /**
   * Shows how this trace is hovered: lit as a planet's orbit is, or faded back with the markers it
   * carries while something else is.
   *
   * @param intensity the hover intensity, 0 at rest and 1 fully lit
   * @param dim the opacity factor, 1 for a trace that is not dimmed
   */
  void setHoverLook(float intensity, float dim) {
    halo.setIntensity(intensity);
    halo.setDim(dim);
    edge.matchLook();
    markers.setDim(dim);
  }

  /**
   * @return the ribbon, culled while the trace is not drawn
   */
  Geometry geometry() {
    return lineGeometry;
  }

  /**
   * Scales the whole ribbon's alpha, for the debris touchdown fade. The base {@code Color} is white
   * and the shader multiplies it into every vertex colour, so its alpha scales the trace uniformly
   * without disturbing the per-phase shading. The dimming of the hover adds to it.
   *
   * @param opacity the alpha multiplier, 1 opaque and 0 invisible
   */
  public void setOpacity(float opacity) {
    if (halo != null) {
      halo.setOpacity(opacity);
      edge.matchLook();
    }
  }

  /**
   * Flushes the flown prefix of {@code trail} to the mesh vertex buffer.
   *
   * <p>Walks <b>forward</b> from the first vertex — the trajectory is drawn from launch to the
   * current instant, which is what makes {@code upTo} a prefix bound at all. The previous
   * implementation walked backwards from the end and stopped after the budget, so on a mission
   * longer than the budget the ascent silently disappeared from the line.
   *
   * <p><b>Vertices are written relative to the spacecraft, and the geometry carries the
   * spacecraft's position.</b> Writing them in absolute GCRF units put ~6778 in a {@code float} —
   * one {@code ulp} is already half a metre there — while the near frame translated the geometry by
   * {@code −p} of the same magnitude, so the GPU cancelled two large operands and what survived was
   * the rounding: about a metre, redrawn <em>differently</em> on every frame because {@code p}
   * moves ~130 m per frame. Seen from 500 m away that is some four pixels of shimmer, and it is why
   * the line danced around a spacecraft model that was itself rock steady.
   *
   * <p>Subtracting the tip in {@code double} first bounds a vertex's error by its distance to the
   * spacecraft instead of by its distance to the geocentre, which is the standard camera-relative
   * property: the error a vertex subtends at the camera stays bounded wherever the mission flies.
   * The translation put back on the geometry goes through {@link
   * JmeVectorAdapter#toJmeBodyRelativePosition}, the same path {@code SpacecraftPresenter} and
   * {@code FloatingOriginAppState} use, so {@code nearFrame(−p) + line(+p)} is exactly zero rather
   * than nearly zero. It costs nothing — the whole buffer was already rewritten every frame — and
   * it needs no branch per view mode: in {@code PLANET} view the near frame sits at the origin and
   * the geometry's own translation carries the line to its absolute position.
   *
   * @param trail the display polyline, already bounded to the vertex budget
   * @param upTo index of the last vertex to draw, from {@link TrajectoryPolyline#indexUpTo}
   * @param tip the interpolated position at the current instant — the object's own drawn position,
   *     which the ribbon ends on (one {@code seat} off it, see below)
   * @param reference the point the vertices are expressed against and the geometry is translated
   *     by, so the near frame cancels that translation exactly rather than nearly. Usually the
   *     object's own {@code tip}, so the near frame — centred on that object — cancels it bit for
   *     bit. A debris drawn while <em>another</em> object of its mission holds the focus passes
   *     that focused object's position instead (the primary it hangs under), so its line cancels
   *     the same offset the mesh does and stays steady up close, where its own geocentre-relative
   *     ground track jitters (SEL-1 / L2). {@code null} falls back to {@code tip}
   * @param seat the render-only stack seat (PHY-5 / L6): the tip vertex is drawn one seat off the
   *     object's drawn position, so the ribbon meets the seated mesh base while the historical
   *     vertices stay on the true path — a small hook at the very end rather than a whole trail
   *     that swims. {@link Vector3D#ZERO} for an unseated object
   * @param groundFollowing how much the low part of the ribbon follows the ground this frame, from
   *     {@link CoRotatingTrail#groundFollowing} of the object's own sample: 1 while it is in the
   *     air, 0 once it is above the inertial floor, where the ribbon is the inertial one untouched
   * @param renderContext the context of the sample being drawn, derived from its arc by {@code
   *     MissionRenderer.renderContextFor} — a parameter and no longer a field of this class, so
   *     that the line and the near-frame offset cannot be built from two different contexts
   * @param now the current simulation date, which the low vertices are carried to and the vertices
   *     near the ground are corrected at
   */
  public void update(
      TrajectoryPolyline trail,
      int upTo,
      Vector3D tip,
      Vector3D reference,
      Vector3D seat,
      double groundFollowing,
      RenderContext renderContext,
      AbsoluteDate now) {
    if (trail == null || trail.size() == 0) return;

    if (trail != boundTrail) {
      bindColors(trail);
      groundedTrail = new TrailGroundCorrection(trail);
      coRotatingTrail = new CoRotatingTrail(trail);
      boundTrail = trail;
    }

    // The body every coordinate of this frame is expressed about — the vertices, the origin they
    // are subtracted from, and the translation the geometry carries. Derived once and passed down,
    // so nothing below can read a different table than the one the origin came from.
    SolarSystemBody renderBody =
        renderContext
            .targetBody()
            .orElseThrow(() -> new IllegalStateException("a mission is drawn at planet scale"));

    int last = Math.min(upTo, trail.size() - 1);
    // Fall back to the last drawn sample when there is no tip: the current position the ribbon ends
    // on has to be a point of the line, not the geocentre.
    Vector3D tipPos = tip != null ? tip : trail.positionAt(last, renderBody);
    // The frame the whole line is expressed and translated about, so the geometry's translation
    // cancels the near-frame offset exactly. Defaults to the object's own position; a debris drawn
    // relative to its focused primary passes the primary here (SEL-1 / L2).
    Vector3D origin = reference != null ? reference : tipPos;

    correctionNow = groundedTrail.isEmpty() ? null : GroundCorrection.at(now).orElse(null);
    carriedNow = coRotatingTrail.at(now, groundFollowing);
    int count = 0;
    for (int i = 0; i <= last; i++) {
      Vector3D vertex = trail.positionAt(i, renderBody);
      Vector3D shift = shiftAt(i);
      if (shift != Vector3D.ZERO) {
        vertex = vertex.add(shift);
      }
      putPoint(points, count++, vertex.subtract(origin), renderContext);
    }
    if (tip != null) {
      // The tip sits one seat off the object's drawn position (L6): the mesh base is drawn there
      // too, so the ribbon stays glued to it while every historical vertex keeps its true-path
      // position. Expressed about the reference like every other vertex, so it lands correctly even
      // when the reference is not the tip itself.
      putPoint(points, count++, tipPos.subtract(origin).add(seat), renderContext);
    }
    if (count == 1) {
      // One point is not a ribbon. Repeating it gives a band of zero area — nothing rasterises,
      // which is what a single-vertex LineStrip did too, and the builder's degenerate-tangent
      // guard keeps it free of NaN.
      System.arraycopy(points, 0, points, 3, 3);
      count = 2;
    }

    Mesh mesh = lineGeometry.getMesh();
    RibbonMeshBuilder.write(mesh, points, count, false);

    lineGeometry.setLocalTranslation(
        JmeVectorAdapter.toJmeBodyRelativePosition(origin, renderContext));
    hideBehindGlobe(lineGeometry, renderBody);
    edge.follow();
    hideBehindGlobe(edge.geometry(), renderBody);

    // The line's own local translation, not a second computation of it: reusing the value that was
    // just set is what makes it impossible for the two geometries to disagree about the origin.
    markers.update(
        trail,
        runColors,
        last,
        origin,
        lineGeometry.getLocalTranslation(),
        renderContext,
        renderBody,
        shiftOfVertex);
  }

  /**
   * Has the body a trace is drawn about hide it, its edge or its markers. That body's globe stands
   * on the origin of the node they hang under, so its centre is told from their own translation.
   *
   * @param drawn the ribbon, its edge or its markers, already placed for this frame
   * @param renderBody the body its coordinates are about
   */
  static void hideBehindGlobe(Geometry drawn, SolarSystemBody renderBody) {
    AssetFactory.hideBehindGlobe(
        drawn.getMaterial(), GlobeShape.of(renderBody), drawn.getLocalTranslation().negate());
  }

  /**
   * How far vertex {@code index} is drawn from its inertial place this frame: carried with the
   * Earth while the object is in the air ({@link CoRotatingTrail}), then brought onto the drawn
   * ground where it is drawn ({@link TrailGroundCorrection}). The very {@link Vector3D#ZERO}
   * instance when it is not moved, so the caller can skip the addition.
   */
  private Vector3D shiftAt(int index) {
    Vector3D shift = carriedNow == null ? Vector3D.ZERO : carriedNow.displacementAt(index);
    if (correctionNow != null && groundedTrail.isNearGround(index)) {
      shift = shift.add(groundedTrail.displacementAt(index, shift, correctionNow));
    }
    return shift;
  }

  /**
   * Writes the whole colour buffer for a newly bound trail.
   *
   * <p>Once per trail, not once per frame. The colours depend only on the polyline, which is
   * immutable and handed out as one shared instance ({@code MissionEphemeris.displayTrail()}), so
   * an identity check is both sufficient and cheap — and it re-fires exactly when it should, on the
   * new ephemeris a wizard edit produces.
   *
   * <p>Slot {@code size()} is filled too. It is the slot the interpolated tip occupies once the
   * spacecraft reaches the end of the trail, and leaving it black would put one dark vertex at the
   * head of a completed mission's line. Each colour lands in the buffer twice, once per edge of the
   * ribbon, which {@link RibbonMeshBuilder#writeColors} does; the tail of the buffer is padded with
   * the last colour rather than left at zero, for the same reason.
   *
   * <p><b>The tip's own colour is an approximation, deliberately.</b> The tip sits between vertices
   * {@code last} and {@code last + 1} and is drawn with the colour written at slot {@code last +
   * 1}, which is the colour of the <em>next</em> sample. Those differ only across a phase boundary,
   * for at most one sampling step, over the final two pixels of the line. Tracking it exactly would
   * mean re-uploading the buffer whenever the head advances, which is the per-frame cost this
   * design exists to avoid.
   */
  private void bindColors(TrajectoryPolyline trail) {
    runColors = MissionPhaseShading.shade(color, trail.runs());
    int count = trail.size() + 1;
    float[] rgba = new float[count * 4];
    for (int i = 0; i < trail.size(); i++) {
      putColor(rgba, i, runColors[trail.runOf(i)]);
    }
    putColor(rgba, trail.size(), runColors[trail.runOf(trail.size() - 1)]);
    RibbonMeshBuilder.writeColors(lineGeometry.getMesh(), rgba, count);
  }

  private static void putColor(float[] rgba, int i, ColorRGBA c) {
    rgba[i * 4] = c.r;
    rgba[i * 4 + 1] = c.g;
    rgba[i * 4 + 2] = c.b;
    rgba[i * 4 + 3] = c.a;
  }

  /**
   * Converts one origin-relative offset into render units and stores it at slot {@code i}.
   *
   * <p>Shares its conversion with {@link PhaseNodeMarkers} through {@link #toRenderUnits}: a marker
   * has to be produced by the very same arithmetic as the ribbon it sits on, or it drifts off the
   * trace by the difference between the two.
   */
  private static void putPoint(
      float[] xyz, int i, Vector3D offsetFromOrigin, RenderContext renderContext) {
    Vector3D jme = toRenderUnits(offsetFromOrigin, renderContext);
    xyz[i * 3] = (float) jme.getX();
    xyz[i * 3 + 1] = (float) jme.getY();
    xyz[i * 3 + 2] = (float) jme.getZ();
  }

  /** Converts one origin-relative offset into render units and appends it to the buffer. */
  static void putVertex(FloatBuffer fb, Vector3D offsetFromOrigin, RenderContext renderContext) {
    Vector3D jme = toRenderUnits(offsetFromOrigin, renderContext);
    fb.put((float) jme.getX()).put((float) jme.getY()).put((float) jme.getZ());
  }

  private static Vector3D toRenderUnits(Vector3D offsetFromOrigin, RenderContext renderContext) {
    Vector3D scaled = RenderTransform.scaleMetersToUnits(offsetFromOrigin, renderContext);
    return renderContext.axisConvention().icrfToJme(scaled);
  }

  /** Detaches the trajectory geometry from the scene. */
  public void cleanup() {
    if (lineGeometry != null) {
      lineGeometry.removeFromParent();
      edge.cleanup();
    }
    if (markers != null) {
      markers.cleanup();
    }
  }
}
