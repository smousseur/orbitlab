package com.smousseur.orbitlab.states.mission;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.view.AxisConvention;
import com.smousseur.orbitlab.app.view.FocusView;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.app.view.ViewMode;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.RetrogradeFlipConfig;
import com.smousseur.orbitlab.engine.scene.PlanetRadius;
import com.smousseur.orbitlab.engine.scene.body.BodyRenderConfig;
import com.smousseur.orbitlab.engine.scene.body.EclipseGeometry;
import com.smousseur.orbitlab.engine.scene.body.LodView;
import com.smousseur.orbitlab.engine.scene.hover.Hoverable;
import com.smousseur.orbitlab.engine.scene.planet.GroundCorrection;
import com.smousseur.orbitlab.engine.scene.planet.PlanetDrawnRotation;
import com.smousseur.orbitlab.engine.scene.spacecraft.LauncherAssets;
import com.smousseur.orbitlab.engine.scene.spacecraft.LauncherStackGeometry;
import com.smousseur.orbitlab.engine.scene.spacecraft.PayloadAssets;
import com.smousseur.orbitlab.engine.scene.spacecraft.PlumeDrive;
import com.smousseur.orbitlab.engine.view.JmeVectorAdapter;
import com.smousseur.orbitlab.simulation.ephemeris.service.EphemerisServiceRegistry;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.DebrisTrack;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SeparationImpulse;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryPolyline;
import com.smousseur.orbitlab.simulation.mission.statistics.BurnTimeline;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.CoreThrottle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;

/**
 * Encapsulates all rendering for a single mission: the primary spacecraft, its trajectory, and — as
 * of PHY-5 / L1 — each jettisoned object. This is NOT an AppState — it is a plain object managed by
 * {@link MissionOrchestratorAppState}.
 *
 * <p>Every drawn object is a {@link TrackedObjectView}; this class coordinates them. The primary is
 * the one built with a click handler and the one whose eclipse occluder is pushed; the debris are
 * lean views drawn each frame from their own ephemerides.
 */
public final class MissionRenderer {

  /**
   * Camera distance applied when the user clicks the spacecraft, expressed in solar-scale units (1
   * unit = 1e9 m). This value is consumed by the far camera via {@link
   * com.smousseur.orbitlab.states.camera.OrbitCameraAppState}; the near viewport tracks it through
   * {@link com.smousseur.orbitlab.states.camera.NearCameraSyncAppState} (position scaled by 1e6).
   *
   * <p><b>{@code 3.5e-7} ≈ 350 m is five times the tallest launcher of the catalog</b>, which is
   * what 500 m was back when every vehicle was drawn 100 m tall whatever it was. Holding the
   * distance instead of the ratio would have shrunk the Falcon Heavy by 30 % on screen and the
   * Ariane 64 by 38 % the day L5 gave them their real heights; holding the ratio per launcher would
   * have made every vehicle fill the frame identically, throwing away the size comparison those
   * heights just bought. So: one distance for all of them, set by the tallest, and a shorter
   * launcher honestly looks shorter. Only a satellite left alone, a few metres wide, is looked at
   * from nearer ({@link ObjectFraming#arrivalDistance}).
   *
   * <p>It still leaves the model outside the near viewport's clip plane — 70 m at this distance,
   * since {@code NearCameraSyncAppState} derives it from the focus distance — and well inside the
   * LOD switch, which promotes the 3D model once its projected radius passes 10 px.
   *
   * <p>Public because it is applied by {@link
   * com.smousseur.orbitlab.states.camera.CameraTransitionAppState} too, which falls back on it for
   * an object whose trajectory is being recomputed.
   */
  public static final float SPACECRAFT_FOCUS_DISTANCE_SOLAR_UNITS = 3.5e-7f;

  /**
   * How near (m) a released piece has to be for it to be drawn around the object it left: an upper
   * stage, the longest that leaves a satellite, and as much again for where the two are seated.
   */
  private static final double BESIDE_METERS = 60.0;

  /**
   * Mount radius (m) a jettisoned booster is drawn out to, along the flank it occupied on the stack
   * (the shared fan direction, {@link SeparationImpulse#fanDirection}), so it sits back where it
   * detached rather than piling on the axis. Sized to the measured mount ring (~0.06 of the stack
   * height, ≈ 4 m for the Ariane 64).
   */
  private static final double BOOSTER_LATERAL_SPREAD_METERS = 4.0;

  /**
   * Below this altitude (m) the last sample of an object — a debris, or the primary once its
   * payload has been deorbited — counts as an impact: it lands, its trajectory fades out and only
   * the object stays, pinned to the turning globe. Above it, the object ends at the mission horizon
   * in orbit and keeps its inertial trajectory.
   */
  private static final double LANDED_ALTITUDE_METERS = 1000.0;

  /**
   * How long (simulation seconds) a landed object's trajectory takes to fade out after touchdown —
   * and, for the primary, how long before touchdown its stack seat takes to shrink onto its ground
   * point. Measured in <em>simulation</em> time, not real time, so both are pure functions of the
   * clock: rewinding past the impact un-fades them symmetrically, with no state to reverse. Sized
   * so the fade reads over roughly a second of real time at the tens-of-× time warp a re-entry is
   * watched at; at extreme warp the whole fall is instant anyway.
   */
  private static final double TOUCHDOWN_FADE_SECONDS = 25.0;

  /**
   * Below this horizontal speed (m/s) an impact velocity gives a landed object no heading to lie
   * along. The Earth's rotation alone gives 465·cos φ m/s, so this is reached only within about a
   * tenth of a degree of a pole.
   */
  private static final double MIN_LANDED_HEADING_SPEED = 1.0;

  /**
   * Extra lift (m) above a landed object's own clearance. The globe is drawn about the Earth's
   * centre, some 6,378 km from the near origin where a followed landed object sits, and a float
   * there has a 0.49 m step: through the scene graph the drawn ground under the object moved by
   * −0.8 to +1.9 m from frame to frame (std 0.49 m, 600 frames of Earth rotation, measured), on top
   * of the 0.2 m the drawn globe keeps over the ellipsoid. Three metres clear the peak; the
   * residual tremor of the ground itself is only removed by rendering the globe relative to the
   * near origin.
   */
  private static final double LANDED_FLOAT_MARGIN_METERS = 3.0;

  /**
   * How high (m) a rocket has climbed when the last of the margin it stands on its pad with, {@link
   * #LANDED_FLOAT_MARGIN_METERS}, has gone: a ground that far below it can no longer swallow its
   * base, and the margin is spread thinly enough for the climb not to show it.
   */
  private static final double PAD_MARGIN_CLIMB_METERS = 100.0;

  /**
   * Below this speed (m/s) over the turning ground, the first sample of a trajectory is a rocket at
   * rest on its pad rather than a piece released in flight. Above the 1.2 m/s the angle between the
   * terrestrial and the inertial poles leaves in that speed, and far below any separation's.
   */
  private static final double MAX_PAD_SPEED = 10.0;

  /** The Earth's rotation (rad/s) about the pole of the inertial frame its arcs are flown in. */
  private static final Vector3D EARTH_ROTATION =
      new Vector3D(0.0, 0.0, Constants.WGS84_EARTH_ANGULAR_VELOCITY);

  /**
   * From this speed (m/s) toward the ground an object is coming back down, and gets no pad margin.
   */
  private static final double MIN_DESCENT_SPEED = 1.0;

  private final MissionEntry entry;
  private final ApplicationContext context;

  /**
   * The context this renderer was built with — the arc the mission <em>starts</em> in.
   *
   * <p><b>Scale, and nothing else.</b> L3 §3.1 left it serving two purposes; L5 took the second
   * away and SEL-1 / L2 the last — {@link #onSpacecraftSelected()} now delegates to {@code
   * FocusController}, which resolves the arc the object is in and falls back to the focused body,
   * not here. What remains is the metres-per-unit {@link LodView} sizes the spacecraft with, which
   * is the same for every planet-scale context whatever the body. Everything drawn per frame
   * derives its own context from the sample.
   */
  private final RenderContext renderContext;

  private final ColorRGBA trajectoryColor;

  private TrackedObjectView primary;
  private String modelPath;

  /** One view per jettisoned object, rebuilt when the entry's debris change (a recomputation). */
  private final List<TrackedObjectView> debrisViews = new ArrayList<>();

  /**
   * The debris list {@link #debrisViews} was built from, compared by identity to detect a change.
   */
  private List<DebrisTrack> builtDebris = List.of();

  /**
   * The re-entry heat profiles of the debris and of the primary, built off the render thread for
   * {@link #builtDebris} and the primary ephemeris published with it.
   */
  private final MissionHeatProfiles heatProfiles = new MissionHeatProfiles();

  /** The primary's burns, read off its raw ephemeris off the render thread, for its plumes. */
  private final MissionBurnTimelines burnTimelines = new MissionBurnTimelines();

  /**
   * How the launcher holds its core back while the boosters burn, from the catalog's ascent
   * profile; at full thrust for a launcher that does not throttle, or a mission with none.
   */
  private CoreThrottle coreThrottle = CoreThrottle.FULL_THRUST;

  /** The primary's silhouette timeline, derived from the debris (PHY-5 / L3). */
  private PrimarySilhouette silhouette = PrimarySilhouette.from(List.of());

  /**
   * When the primary is turned over for its retrograde burns; rebuilt by {@link #flipsFor} when the
   * burn timeline, the heat profile or the silhouette it was built from — each matched by identity
   * — has changed.
   */
  private RetrogradeFlips flips = RetrogradeFlips.NONE;

  private BurnTimeline flipsTimeline;
  private ReentryHeatProfile flipsHeat;
  private PrimarySilhouette flipsSilhouette;

  /** The payload's drawn asset (mesh + true size), resolved once — null when it has no mesh. */
  private PayloadAssets.PayloadAsset payloadAsset;

  /** Full stack height (m) — the launcher's own height — for the render-only stack seats (L6). */
  private double stackHeightMeters;

  /** The {@code after_s1} remnant's fraction of the full stack, for the primary's seat (L6). */
  private double afterS1Fraction;

  /** How many boosters are jettisoned in the block, for their lateral fan (L6). */
  private int boosterCount;

  /** The mesh currently drawn, compared each frame to detect a silhouette change (PHY-5 / L5). */
  private MeshTarget appliedTarget;

  /**
   * A silhouette's drawn mesh and its size. A {@code drawnSizeMeters} of {@code -1} means "use the
   * launcher config's own scale" (a launcher phase, whose asset is one unit tall); a positive value
   * is the payload's true catalog size, to which its bounding box is normalized.
   */
  private record MeshTarget(String path, double drawnSizeMeters) {}

  public MissionRenderer(
      MissionEntry entry,
      ApplicationContext context,
      RenderContext renderContext,
      ColorRGBA trajectoryColor) {
    this.entry = Objects.requireNonNull(entry, "entry");
    this.context = Objects.requireNonNull(context, "context");
    this.renderContext = Objects.requireNonNull(renderContext, "renderContext");
    this.trajectoryColor = Objects.requireNonNull(trajectoryColor, "trajectoryColor");
  }

  /** Initializes the primary object's view, and one view per jettisoned object. */
  public void initialize() {
    Mission mission = entry.mission();
    // Resolved once and kept: the mesh is baked into the LodView at construction, so modelPath()
    // is what actually flies — that is what MissionOrchestratorAppState compares against the
    // entry's current launcher to detect a wizard edit that swapped it.
    modelPath = modelPathFor(entry);
    stackHeightMeters = 2.0 * drawnRadiusOf(entry);
    afterS1Fraction =
        LauncherStackGeometry.afterS1Fraction(
            entry.spec().map(spec -> spec.configuration().launcher().id()).orElse(null));
    coreThrottle =
        entry
            .spec()
            .map(spec -> spec.configuration().launcher().ascentProfile().coreThrottle())
            .orElse(CoreThrottle.FULL_THRUST);
    payloadAsset =
        entry
            .spec()
            .map(spec -> spec.configuration().payloadId())
            .flatMap(PayloadAssets::forPayload)
            .orElse(null);
    appliedTarget = launcherTarget(modelPath);

    // The scene-graph id is derived from the mission id, not the name: names may be duplicated, and
    // two homonymous missions sharing a spatial id would collide in the graph. The name is still
    // carried as the display label (second argument).
    BodyRenderConfig config =
        new BodyRenderConfig(
            "mission-" + entry.id(),
            mission.getName(),
            trajectoryColor,
            drawnRadiusOf(entry),
            modelPath,
            renderContext);

    primary =
        TrackedObjectView.create(
            context,
            config,
            primaryObject(),
            entry.id().toString(),
            trajectoryColor,
            this::onSpacecraftSelected,
            context.sceneGraph().nearBodiesNode(),
            true);

    rebuildDebrisViews();
  }

  /**
   * Half the launcher's height, which is the number {@link BodyRenderConfig} asks for.
   *
   * <p><b>Half, and not the height</b>: {@code Model3dView} scales the mesh by twice it, and both
   * launcher assets are normalized to exactly one unit tall with their base at the origin — so the
   * vehicle comes out at its own height, and every detached piece of the same asset set comes out
   * at its own fraction of it, with no per-piece number anywhere. The same value is the radius
   * {@link LodView} projects to decide the 3D-versus-icon switch, so a shorter vehicle turns back
   * into its icon closer in. That is the whole of the per-object LOD threshold: it follows the
   * height rather than being configured.
   *
   * <p>A mission carrying no spec is the legacy path, drawn with {@code
   * LauncherAssets.DEFAULT_MODEL_PATH} — and {@link LauncherModel#DEFAULT_HEIGHT_METERS} is that
   * very mesh's height.
   */
  private static double drawnRadiusOf(MissionEntry entry) {
    return entry
            .spec()
            .map(spec -> spec.configuration().launcher().heightMeters())
            .orElse(LauncherModel.DEFAULT_HEIGHT_METERS)
        / 2.0;
  }

  /**
   * The mesh a mission is drawn with: the one paired with its launcher.
   *
   * <p>Read from the {@link com.smousseur.orbitlab.simulation.mission.operation.MissionSpec spec}
   * rather than from the built {@link Mission}, because the mission only keeps the assembled {@code
   * VehicleStack} — the stages' masses and propulsion, with the launcher identity already dissolved
   * into them. The spec is also stable across the recompositions {@link MissionEntry} performs on a
   * wizard edit or a stopped computation; a legacy entry carries none and falls back.
   *
   * <p>Static, and public, for the same reason as {@link #renderBodyOf}: {@link
   * MissionOrchestratorAppState} evaluates it on an entry whose renderer already exists, to find
   * out whether that renderer still draws the right vehicle.
   *
   * @param entry the mission entry
   * @return the GLTF asset path to draw that mission's spacecraft with
   */
  public static String modelPathFor(MissionEntry entry) {
    return entry
        .spec()
        .map(spec -> LauncherAssets.modelPath(spec.configuration().launcher().id()))
        .orElse(LauncherAssets.DEFAULT_MODEL_PATH);
  }

  /**
   * The GLTF asset this renderer's primary was initialized with. Fixed for its whole life —
   * swapping the mesh of a live {@link LodView} is not supported, so a launcher change is handled
   * by disposing the renderer and creating a new one.
   *
   * @return the asset path, or {@code null} before {@link #initialize()}
   */
  public String modelPath() {
    return modelPath;
  }

  /**
   * The body every drawn coordinate of a mission is expressed about, this frame.
   *
   * <p><b>It takes a point and not a mission entry</b>, and that is the whole of PHY-4 / L3's
   * rendering seam, which L5 extends rather than replaces. Three states convert the same spacecraft
   * position every frame — {@link com.smousseur.orbitlab.states.camera.FloatingOriginAppState}
   * negates it onto the near frame, {@code MissionOrchestratorAppState} places the anchor at it,
   * {@code CameraTransitionAppState} aims at it — and they must not disagree. All three already
   * call {@link
   * com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris#displayPointAt} at the
   * same date, so deriving this from the point they already share makes disagreement impossible
   * without them first disagreeing about the position, which would break everything anyway.
   * Publishing it once per frame instead would not work: {@code CameraTransitionAppState} is
   * attached before {@code FloatingOriginAppState}, so it would read the previous frame's value.
   *
   * <p><b>Why the arc in spacecraft view and the focus elsewhere</b>. Following a spacecraft, the
   * near scene is centred on the spacecraft and the one globe the near viewport can hold has to be
   * the body its coordinates are about, or the Earth would be drawn where the Moon should be — 1
   * 837 km from a spacecraft at perilune. Looking at a planet, the centre is that planet and the
   * trajectory has to come to it. The switch therefore happens at the arc boundary, atomically, and
   * reverses by itself when the clock is scrubbed backwards, because it is a function of the sample
   * and not an event.
   *
   * @param point the sample being drawn
   * @param view the current focus
   * @return the body that sample is drawn about
   */
  public static SolarSystemBody renderBodyOf(MissionEphemerisPoint point, FocusView view) {
    return view.renderCentreMode() == ViewMode.SPACECRAFT
        ? point.arc().body()
        : view.renderCentreBody();
  }

  /**
   * The render context a sample is drawn in: planet scale (1 unit = 1 km), centred on {@link
   * #renderBodyOf}.
   *
   * @param point the sample being drawn
   * @param view the current focus
   * @return the render context that sample is drawn in
   */
  public static RenderContext renderContextFor(MissionEphemerisPoint point, FocusView view) {
    return RenderContext.planet(renderBodyOf(point, view));
  }

  /**
   * A sample's position, expressed about {@code renderBody} rather than about its own arc.
   *
   * <p>The point-sized half of L5's conversion; {@link
   * com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryPolyline#positionAt} is the bulk
   * half. <b>Both go through {@code TrajectoryArc.convertPosition}</b>, and that is not tidiness:
   * the vertices are written relative to this very position, so a second conversion path would put
   * a visible kink between the last vertex and the spacecraft model — at the one place the eye is
   * looking.
   *
   * <p>Returns the argument untouched when the bodies agree, which is every trajectory that exists
   * before L6.
   *
   * @param point the sample
   * @param renderBody the body to express it about
   * @return the position in that body's frame, in metres
   */
  public static Vector3D renderPositionOf(MissionEphemerisPoint point, SolarSystemBody renderBody) {
    return point.arc().body() == renderBody
        ? point.position()
        : point
            .arc()
            .convertPosition(point.position(), point.time(), TrajectoryArc.forBody(renderBody));
  }

  /**
   * Follows the mission's primary — camera and telemetry both — through the shared {@code
   * FocusController}, which resolves the body the object is currently orbiting (SEL-1 / L2).
   * Clicking the spacecraft now also points the telemetry at it, where before it only moved the
   * camera.
   */
  private void onSpacecraftSelected() {
    context.focusController().select(primaryObject());
  }

  private FollowedObject primaryObject() {
    return new FollowedObject.Primary(entry.id());
  }

  private FollowedObject objectOf(DebrisTrack track) {
    return new FollowedObject.Debris(entry.id(), track.role(), track.exemplarIndex());
  }

  /**
   * The click handler a debris carries: it selects the debris (camera + telemetry) through the
   * shared {@code FocusController}, but only while the debris' icon — its handle — is actually
   * shown, i.e. the global "show debris" toggle is on. A decluttered debris is not selectable,
   * which is what lets L3 return the focus to the primary when the toggle is turned off.
   */
  private Runnable debrisSelectHandler(DebrisTrack track) {
    return () -> {
      if (context.displaySettings().isDebrisVisible()) {
        context.focusController().select(objectOf(track));
      }
    };
  }

  /**
   * Hands every object of this mission to the hover: the primary, then its pieces.
   *
   * @param action what to do with each
   */
  public void forEachHoverable(Consumer<Hoverable> action) {
    action.accept(primary);
    debrisViews.forEach(action);
  }

  /**
   * Shows/hides all visual elements (primary and debris).
   *
   * @param visible whether to show or hide
   */
  public void setVisible(boolean visible) {
    if (primary != null) {
      primary.setVisible(visible);
    }
    for (TrackedObjectView debris : debrisViews) {
      debris.setVisible(visible);
    }
  }

  /**
   * Updates display from a pre-computed ephemeris point. No propagation — pure rendering from
   * pre-calculated data.
   *
   * <p>Draws unconditionally: whether the mission belongs on screen at all is decided by {@link
   * MissionOrchestratorAppState}, which owns every visibility rule and skips this call entirely
   * when the answer is no. Re-testing it here is what previously let the two disagree.
   *
   * <p>The primary is drawn from the point the orchestrator interpolated; each debris is drawn from
   * its own ephemeris at {@code now}, and stays hidden until {@code now} reaches its jettison — a
   * debris does not exist before its separation, and reappears by itself when the clock is scrubbed
   * back, because visibility is a function of the date and not an event.
   *
   * <p>A primary whose trajectory ends on the ground — a deorbited payload — lands like a debris:
   * the orchestrator hands over {@link #renderedPointOf}, co-rotated once landed; its ribbon fades
   * out with a frozen tip ({@link #trailDisplay}); and its seat has shrunk to nothing by the
   * touchdown ({@link #touchdownSeatFactor}). On its way down it glows like a debris, from its own
   * heat profile ({@link MissionHeatProfiles}), its turbulence counted from its first glowing
   * sample rather than from the launch. Every other mission is drawn as before: its primary gets no
   * heat profile.
   *
   * <p>Before its launch the primary stands upright on its pad ({@link #standsOnItsPad}), with no
   * ribbon behind it.
   *
   * @param ephemeris the primary's display ephemeris — the very instance {@code point} was read
   *     from, passed rather than re-read from the entry, which the computation thread may replace
   *     between two reads
   * @param point the primary's raw point now, {@link #renderedPointOf} the ephemeris
   * @param upTo index of the last trail vertex flown at the current instant
   * @param now the current simulation date, for the debris' own interpolation
   * @param cam the active camera
   * @param tpf frame time in seconds, used for orientation smoothing
   */
  public void updateFromEphemeris(
      MissionEphemeris ephemeris,
      MissionEphemerisPoint point,
      int upTo,
      AbsoluteDate now,
      Camera cam,
      float tpf) {
    FocusView focus = context.focusView();
    // The primary is drawn at its seated point — the propagated sample lifted by the render-only
    // stack seat, baked into the point rather than carried as a separate model offset (SEL-1 / L2).
    // The mesh, its ribbon, the debris reference and the floating origin all key on this one point,
    // so the near frame frames the drawn silhouette — down to a bare payload — instead of the empty
    // centre of mass the seat lifts it off. The light of the Sun stays on the raw point, which is
    // already co-rotated once landed, so a payload on the ground is shaded where it lies.
    MissionEphemerisPoint drawnPrimary = renderedPrimaryPoint(ephemeris, point, now);
    boolean landed = hasLanded(ephemeris, now);
    Vector3D rollReference =
        landed ? landedAttitudeAt(point, now).map(LandedAttitude::up).orElse(null) : null;
    boolean trajectoriesVisible = context.displaySettings().isTrajectoriesVisible();
    TrailDisplay trailDisplay =
        trailDisplay(
            landed,
            primaryTrailShown(ephemeris, trajectoriesVisible, now),
            now,
            ephemeris.endDate());
    primary.setInertialTrail(trailDisplay.visible());
    primary.setTrailOpacity(trailDisplay.opacity());
    primary.setTrailTipFrozen(trailDisplay.tipFrozen());
    primary.setLabelShownAtRest(context.displaySettings().isLabelsVisible());
    ReentryHeatProfile heat = heatProfiles.primaryProfile(builtDebris, ephemeris);
    primary.setHeat(
        heat.intensityAt(now), heat.axisAt(now), heat.speedAt(now), heat.altitudeAt(now));
    primary.setFlowClock(heat.firstHeatDate().map(now::durationFrom).orElse(0.0), clockRate());
    primary.setPlume(plumeDriveAt(ephemeris, point, now));
    primary.setTurn(landed ? 0.0 : flipsFor(ephemeris, heat).angleAt(now));
    Vector3D noseAxis = landed ? drawnPrimary.velocity() : axisBeforeLanding(ephemeris, now);
    primary.updateFromPoint(
        drawnPrimary,
        noseAxis,
        Vector3D.ZERO,
        rollReference,
        null,
        ephemeris.displayTrail(),
        upTo,
        cam,
        tpf,
        focus,
        now);
    pushSunlight(point, focus);
    updatePrimarySilhouette(now);
    updateDebris(drawnPrimary, now, cam, tpf, focus, trajectoriesVisible);
  }

  /**
   * The primary silhouette's seat, along the flight direction, this frame: {@code H − drawnHeight},
   * so the nose stays fixed and the stack shrinks from the bottom as it sheds pieces. {@code FULL}
   * and {@code AFTER_BOOSTERS} keep the full height (boosters are shed laterally), so their seat is
   * zero.
   */
  private double primaryAxialSeat(PrimarySilhouette.SilhouettePhase phase) {
    return switch (phase) {
      case FULL, AFTER_BOOSTERS -> 0.0;
      case AFTER_S1 -> (1.0 - afterS1Fraction) * stackHeightMeters;
      case PAYLOAD -> stackHeightMeters - payloadDrawnHeightMeters();
    };
  }

  /**
   * The drawn height of the payload silhouette above its seat: the part of its true catalog size
   * that stands above its engine's exit plane, the origin its mounted mesh is drawn from — so the
   * seat {@code H − L} keeps its nose at the stack's nose — or the {@code after_s1} remnant's
   * height when the payload has no mesh.
   */
  private double payloadDrawnHeightMeters() {
    return payloadAsset != null
        ? payloadAsset.heightAboveExitMeters()
        : afterS1Fraction * stackHeightMeters;
  }

  /**
   * The primary's drawn point at {@code now}: the propagated sample lifted along the flight
   * direction by the render-only stack seat (PHY-5 / L6, {@link #primaryAxialSeat}). Baking the
   * seat into the <em>point</em> — rather than carrying it as a model offset added on top of a raw
   * anchor — is what lets the near frame centre on the silhouette the eye sees: once the stack has
   * shed down to a bare payload the seat has lifted the mesh a whole launcher-height toward the
   * nose, off the centre of mass the propagation tracks, and centring on the raw sample framed that
   * empty point instead of the payload (SEL-1 / L2).
   *
   * <p>Called with the very same raw sample by this renderer (to place the anchor, its ribbon and
   * the debris reference) and by {@link
   * com.smousseur.orbitlab.states.camera.FloatingOriginAppState} (to offset the near frame): both
   * add a bit-identical seat, so the anchor and the offset stay exact opposites and the silhouette
   * neither jitters nor drifts. The seat is zero in the {@code FULL} and {@code AFTER_BOOSTERS}
   * phases, where the returned sample is {@code raw} itself, so early flight is untouched. On a
   * trajectory that ends on the ground it shrinks to zero just before the touchdown ({@link
   * #touchdownSeatFactor}); once landed the payload lies on the ground instead ({@link
   * #landedAttitude}), raised by its own clearance so the near frame centres on its axis.
   *
   * @param ephemeris the primary's display ephemeris {@code raw} was read from
   * @param raw the primary's raw point at {@code now}, {@link #renderedPointOf} the ephemeris
   * @param now the current simulation date, for the silhouette phase
   * @return the seated sample the primary is drawn at, or {@code raw} when the seat is zero
   */
  public MissionEphemerisPoint renderedPrimaryPoint(
      MissionEphemeris ephemeris, MissionEphemerisPoint raw, AbsoluteDate now) {
    if (hasLanded(ephemeris, now)) {
      return landedAttitudeAt(raw, now)
          .map(lying -> lying(raw, lying, landedLiftMeters(primary.groundClearanceMeters())))
          .orElse(raw);
    }
    double axialSeat =
        primaryAxialSeat(silhouette.phaseAt(now)) * touchdownSeatFactor(ephemeris, now);
    if (axialSeat == 0.0) {
      return raw;
    }
    Vector3D seat =
        StackSeat.offset(
            DrawnFlightAxis.of(raw), raw.velocity(), raw.position(), axialSeat, 0.0, 1, 1);
    return new MissionEphemerisPoint(
        raw.time(),
        raw.position().add(seat),
        raw.velocity(),
        raw.stageName(),
        raw.propulsive(),
        raw.mass(),
        raw.altitudeMeters(),
        raw.arc());
  }

  /**
   * How one of this mission's objects is drawn at {@code now}, for the camera that follows it. A
   * function of the date but for the middle of what is drawn, taken from the mesh as it was last
   * posed: that is what makes it right for a satellite whose body lies beside its engine, turned
   * over or lying on the ground. Until its mesh is there, the primary's is worked out from its
   * height along its axis. Its shape says which of the two it is, and for a piece whether that last
   * pose had it on the ground: the middle moves with both.
   *
   * @param object the object followed, one of this mission's
   * @param ephemeris its display ephemeris
   * @param now the current simulation date
   * @return its framing
   */
  public ObjectFraming framingOf(
      FollowedObject object, MissionEphemeris ephemeris, AbsoluteDate now) {
    MissionEphemerisPoint flown = renderedPointOf(ephemeris, now);
    boolean landed = hasLanded(ephemeris, now);
    if (object instanceof FollowedObject.Debris debris) {
      Optional<TrackedObjectView> view = debrisViewOf(debris);
      Optional<Vector3f> middle = view.flatMap(TrackedObjectView::middle);
      boolean lying = view.map(TrackedObjectView::isLying).orElse(landed);
      return new ObjectFraming(
          flown,
          new Vector3f(),
          middle.orElseGet(Vector3f::new),
          new ObjectFraming.Shape(null, middle.isPresent(), lying),
          false,
          false);
    }
    MissionEphemerisPoint drawn = renderedPrimaryPoint(ephemeris, flown, now);
    PrimarySilhouette.SilhouettePhase phase = silhouette.phaseAt(now);
    Vector3D axis = landed ? drawn.velocity().normalize() : axisBeforeLanding(ephemeris, now);
    Optional<Vector3f> middle = primary.middleOf(targetFor(phase).path());
    return new ObjectFraming(
        drawn,
        toRenderOffset(drawn.position().subtract(flown.position())),
        middle.orElseGet(() -> toRenderOffset(axis.scalarMultiply(drawnHeightMeters(phase) / 2.0))),
        new ObjectFraming.Shape(phase, middle.isPresent(), landed),
        phase == PrimarySilhouette.SilhouettePhase.PAYLOAD && payloadAsset != null,
        isBesideAPiece(flown, builtDebris, now));
  }

  /**
   * Whether a piece flies beside an object, which it does right after its release: the two then
   * part slowly.
   *
   * @param point the object's sample
   * @param pieces the released pieces
   * @param now the current simulation date
   * @return {@code true} while one of them may be drawn around the object
   */
  static boolean isBesideAPiece(
      MissionEphemerisPoint point, List<DebrisTrack> pieces, AbsoluteDate now) {
    return pieces.stream()
        .map(DebrisTrack::ephemeris)
        .filter(flight -> now.compareTo(flight.startDate()) >= 0)
        .map(flight -> flight.displayPointAt(now))
        .anyMatch(
            piece ->
                piece.arc().body() == point.arc().body()
                    && piece.position().distance(point.position()) < BESIDE_METERS);
  }

  private static Vector3f toRenderOffset(Vector3D icrfMeters) {
    return JmeVectorAdapter.toJmeBodyRelativePosition(
        icrfMeters, RenderContext.planet(SolarSystemBody.EARTH));
  }

  private double drawnHeightMeters(PrimarySilhouette.SilhouettePhase phase) {
    return switch (phase) {
      case FULL, AFTER_BOOSTERS -> stackHeightMeters;
      case AFTER_S1 -> afterS1Fraction * stackHeightMeters;
      case PAYLOAD -> payloadDrawnHeightMeters();
    };
  }

  private Optional<TrackedObjectView> debrisViewOf(FollowedObject.Debris debris) {
    for (int i = 0; i < debrisViews.size(); i++) {
      DebrisTrack track = builtDebris.get(i);
      if (track.role() == debris.role() && track.exemplarIndex() == debris.exemplar()) {
        return Optional.of(debrisViews.get(i));
      }
    }
    return Optional.empty();
  }

  /**
   * Swaps the primary's mesh to the silhouette {@code now} calls for, when it differs from the one
   * drawn (PHY-5 / L3). A function of the date, so scrubbing the clock back restores the fuller
   * stack by itself. The suffix glues onto the launcher path: {@code ""} is the full mesh.
   */
  private void updatePrimarySilhouette(AbsoluteDate now) {
    MeshTarget target = targetFor(silhouette.phaseAt(now));
    if (target.equals(appliedTarget)) {
      return;
    }
    if (target.drawnSizeMeters() > 0) {
      primary.swapMesh(target.path(), target.drawnSizeMeters());
    } else {
      primary.swapMesh(target.path());
    }
    appliedTarget = target;
  }

  /**
   * The mesh a silhouette phase resolves to. Launcher phases keep the launcher's own scale (the
   * assets are one unit tall, so {@code Model3dView} sizes them by the vehicle height); the payload
   * is drawn at its true catalog size by normalizing the mesh's bounding box. A payload with no
   * mesh — a cargo module, or a mission carrying no catalog payload — falls back to the {@code
   * after_s1} launcher stack, the very target {@code AFTER_S1} yields, so scrubbing across the
   * boundary swaps nothing.
   */
  private MeshTarget targetFor(PrimarySilhouette.SilhouettePhase phase) {
    return switch (phase) {
      case FULL -> launcherTarget(modelPath);
      case AFTER_BOOSTERS -> launcherTarget(withLauncherSuffix("-after_boosters"));
      case AFTER_S1 -> launcherTarget(withLauncherSuffix("-after_s1"));
      case PAYLOAD ->
          payloadAsset != null
              ? new MeshTarget(payloadAsset.meshPath(), payloadAsset.drawnSizeMeters())
              : launcherTarget(withLauncherSuffix("-after_s1"));
    };
  }

  private MeshTarget launcherTarget(String path) {
    return new MeshTarget(path, -1.0);
  }

  private String withLauncherSuffix(String suffix) {
    return modelPath.replace(".gltf", suffix + ".gltf");
  }

  /**
   * Draws each debris from its own ephemeris at {@code now}, hidden before its jettison. Each is
   * placed relative to {@code primaryPoint} — the object it hangs under in the scene graph — so its
   * position keeps full precision far from Earth (PHY-5, the GEO "tremble" fix, {@link
   * TrackedObjectView#updateFromPoint}), and carries its own seat so it is drawn where it detached
   * rather than piled on the axis. The reference is the primary's <em>drawn</em> point — the same
   * seated point that positions the shared anchor the debris hang under (SEL-1 / L2) — so that
   * anchor's position cancels out of each debris' world position exactly, and the primary's own
   * seat, baked into that shared point, cancels with it rather than being inherited.
   */
  private void updateDebris(
      MissionEphemerisPoint primaryPoint,
      AbsoluteDate now,
      Camera cam,
      float tpf,
      FocusView focus,
      boolean trajectoriesVisible) {
    syncDebrisViews();
    boolean debrisVisible = context.displaySettings().isDebrisVisible();
    boolean labelsVisible = context.displaySettings().isLabelsVisible();
    double clockRate = clockRate();
    for (int i = 0; i < debrisViews.size(); i++) {
      TrackedObjectView debrisView = debrisViews.get(i);
      DebrisTrack track = builtDebris.get(i);
      MissionEphemeris ephemeris = track.ephemeris();
      if (now.compareTo(ephemeris.startDate()) < 0) {
        debrisView.setVisible(false);
        continue;
      }
      TrajectoryPolyline trail = ephemeris.displayTrail();
      boolean within = now.compareTo(ephemeris.endDate()) <= 0;
      MissionEphemerisPoint raw = ephemeris.displayPointAt(now);
      boolean landed = hasLanded(ephemeris, now);
      Vector3D flightAxis = landed ? Vector3D.ZERO : DrawnFlightAxis.of(raw);
      Vector3D seat =
          debrisSeat(track, raw, flightAxis).scalarMultiply(touchdownSeatFactor(ephemeris, now));
      Vector3D upHint = debrisUpHint(track, raw);
      // The camera's own point — co-rotated and ground-corrected — so a followed debris sits
      // exactly where the floating origin centres the frame.
      MissionEphemerisPoint pt = renderedPointOf(ephemeris, now);
      if (landed) {
        Optional<LandedAttitude> lying = landedAttitudeAt(pt, now);
        if (lying.isPresent()) {
          // Lifted through the seat rather than the point: the camera centres a debris on
          // renderedPointOf, which must stay the ground point.
          pt = lying(pt, lying.get(), 0.0);
          seat =
              lying.get().up().scalarMultiply(landedLiftMeters(debrisView.groundClearanceMeters()));
          upHint = lying.get().up();
        }
      }
      int upTo = within ? trail.indexUpTo(now) : trail.size() - 1;
      ReentryHeatProfile heat = heatProfiles.profileFor(builtDebris, i);
      debrisView.setHeat(
          heat.intensityAt(now), heat.axisAt(now), heat.speedAt(now), heat.altitudeAt(now));
      debrisView.setFlowClock(now.durationFrom(ephemeris.startDate()), clockRate);
      debrisView.setVisible(true);
      boolean followed = isFollowed(track, focus);
      // The followed debris is promoted to the origin anchor — reparented under the near-bodies
      // node
      // and drawn absolutely (no reference point) — so the floating origin, centred on the same
      // point, cancels its position bit-for-bit: it stops jittering, and after impact both read the
      // co-rotated point so it no longer drifts as the Earth turns (SEL-1 / L2, approach A). Every
      // other debris keeps the precise arrangement PHY-5 built: hung under the primary, drawn
      // relative to it.
      debrisView.reparent(
          followed ? context.sceneGraph().nearBodiesNode() : (Node) primary.view().spatial());
      TrailDisplay trailDisplay =
          trailDisplay(
              landed,
              debrisTrailShown(trajectoriesVisible, debrisVisible, followed),
              now,
              ephemeris.endDate());
      debrisView.setInertialTrail(trailDisplay.visible());
      debrisView.setTrailOpacity(trailDisplay.opacity());
      debrisView.setTrailTipFrozen(trailDisplay.tipFrozen());
      debrisView.setSecondaryDisplay(debrisVisible);
      debrisView.setLabelShownAtRest(labelsVisible);
      debrisView.setLying(landed);
      Vector3D noseAxis = landed ? pt.velocity() : flightAxis;
      debrisView.updateFromPoint(
          pt,
          noseAxis,
          seat,
          upHint,
          followed ? null : primaryPoint,
          trail,
          upTo,
          cam,
          tpf,
          focus,
          now);
    }
  }

  /**
   * What drives the primary's plumes now: the burn firing at {@code now}, read off the timeline
   * built for this very ephemeris, nothing until it is.
   */
  /**
   * The primary's turn schedule for the ephemeris drawn: bounded by its silhouette changes and by
   * the first heated sample of its re-entry, whose plasma is placed on its nose. Built on the
   * render thread — it walks only the burns — and kept until one of its inputs changes; no turn
   * until the burn timeline has been published, as no plume either.
   */
  private RetrogradeFlips flipsFor(MissionEphemeris ephemeris, ReentryHeatProfile heat) {
    BurnTimeline timeline = burnTimelines.timelineFor(ephemeris).orElse(null);
    if (timeline == null) {
      return RetrogradeFlips.NONE;
    }
    if (timeline != flipsTimeline || heat != flipsHeat || silhouette != flipsSilhouette) {
      flips = flipsOf(timeline, silhouette, heat, ephemeris, context.getEngineConfig().flip());
      flipsTimeline = timeline;
      flipsHeat = heat;
      flipsSilhouette = silhouette;
    }
    return flips;
  }

  /**
   * The turn schedule of a primary: its burns, bounded by its silhouette changes, the first heated
   * sample of its re-entry and the ends of its ephemeris. Shared with the measurement probes, so
   * they measure the very schedule the renderer draws.
   *
   * @param timeline the primary's burns
   * @param silhouette the primary's silhouette timeline
   * @param heat the primary's heat profile, empty when it does not re-enter
   * @param ephemeris the primary's ephemeris
   * @param config the flip tuning
   * @return the schedule
   */
  static RetrogradeFlips flipsOf(
      BurnTimeline timeline,
      PrimarySilhouette silhouette,
      ReentryHeatProfile heat,
      MissionEphemeris ephemeris,
      RetrogradeFlipConfig config) {
    List<AbsoluteDate> barriers = new ArrayList<>(silhouette.transitionDates());
    heat.firstHeatDate().ifPresent(barriers::add);
    return RetrogradeFlips.of(
        timeline.burns(), barriers, ephemeris.startDate(), ephemeris.endDate(), config);
  }

  private PlumeDrive plumeDriveAt(
      MissionEphemeris ephemeris, MissionEphemerisPoint point, AbsoluteDate now) {
    BurnTimeline.Burn burn =
        burnTimelines.timelineFor(ephemeris).flatMap(timeline -> timeline.burnAt(now)).orElse(null);
    return NozzlePlumeSchedule.driveAt(
        burn,
        now,
        point.altitudeMeters(),
        clockRate(),
        coreThrottle,
        context.getEngineConfig().plume());
  }

  /**
   * The simulated seconds per real second the plasma's turbulence drifts at: the clock's speed,
   * negative when rewinding, and zero when paused.
   */
  private double clockRate() {
    return context.clock().isPlaying() ? context.clock().speed() : 0.0;
  }

  /**
   * A booster's roll reference: its separation (fan) direction, so its marked face turns outward
   * toward the flank it occupied on the stack — the orientation it had while mounted (PHY-5 / L7).
   * The seat and the kick share this direction ({@link SeparationImpulse#fanDirection}), so a
   * booster is drawn, seated and pushed off on the one flank. Other debris roll about world up
   * ({@code null}), as any single object does.
   */
  private Vector3D debrisUpHint(DebrisTrack track, MissionEphemerisPoint pt) {
    if (track.role() != StageRole.BOOSTER) {
      return null;
    }
    return SeparationImpulse.fanDirection(
        pt.velocity(), pt.position(), track.exemplarIndex(), boosterCount);
  }

  /**
   * Whether an object lies on the ground at {@code now}: its trajectory ends on the ground and the
   * clock is past that end. The one test behind every landed rule — the co-rotated point, the trail
   * fade and the frozen trail tip — for the primary and each debris alike. A pure function of the
   * date, so scrubbing back before the touchdown lifts the object off the ground by itself.
   *
   * @param ephemeris the object's display ephemeris
   * @param now the current simulation date
   * @return {@code true} once a trajectory ending on the ground is over
   */
  static boolean hasLanded(MissionEphemeris ephemeris, AbsoluteDate now) {
    return now.compareTo(ephemeris.endDate()) > 0 && endsOnTheGround(ephemeris);
  }

  /**
   * Whether a trajectory reaches the ground — its last sample is at (near) zero altitude. The one
   * test behind {@link #hasLanded} and behind which primary gets a re-entry heat profile.
   *
   * @param ephemeris the object's raw or display ephemeris
   * @return {@code true} when its last sample lies on the ground
   */
  static boolean endsOnTheGround(MissionEphemeris ephemeris) {
    return ephemeris.lastPoint().altitudeMeters() < LANDED_ALTITUDE_METERS;
  }

  /**
   * The fraction of the primary's render-only stack seat still drawn at {@code now}: whole, then
   * shrinking linearly to zero over the {@link #TOUCHDOWN_FADE_SECONDS} before a touchdown, so the
   * object reaches the ground on its own ground point.
   *
   * <p>The seat lifts the drawn silhouette along the inertial velocity, which near the ground is
   * almost all Earth rotation: left whole, it would lay a bare payload tens of metres east of where
   * it fell and part of the way underground. Shrinking it over the fade window, rather than
   * dropping it at the touchdown, keeps the drawn object from jumping while the camera follows it;
   * the ribbon's hook to the seated tip shrinks with it. One duration governs the whole touchdown,
   * seat before and trail fade after.
   *
   * @param ephemeris the object's display ephemeris
   * @param now the current simulation date
   * @return 1 for a trajectory that never reaches the ground, else the remaining seat fraction
   */
  static double touchdownSeatFactor(MissionEphemeris ephemeris, AbsoluteDate now) {
    if (!endsOnTheGround(ephemeris)) {
      return 1.0;
    }
    double fraction = ephemeris.endDate().durationFrom(now) / TOUCHDOWN_FADE_SECONDS;
    return Math.min(1.0, Math.max(0.0, fraction));
  }

  /**
   * How an object's trajectory ribbon is drawn this frame.
   *
   * @param visible whether the ribbon may be drawn at all — {@link TrackedObjectView} still hides
   *     it while its object is shown in 3D, a decision only its LOD view takes, later in the frame
   * @param opacity the ribbon's alpha multiplier
   * @param tipFrozen whether the ribbon stops on its last sample instead of reaching the object
   */
  record TrailDisplay(boolean visible, float opacity, boolean tipFrozen) {}

  /**
   * The ribbon of an object, in flight or landed. In flight it is opaque and reaches the object.
   * Once landed it fades out over {@link #TOUCHDOWN_FADE_SECONDS} and its tip freezes on the last
   * sample: the ribbon is inertial while the landed object rides the turning globe, so a tip still
   * reaching the object would stretch a segment across the ground as the Earth turns — the length
   * the globe carries a ground point in the fade window, some ten kilometres near the equator.
   *
   * @param landed whether the object lies on the ground, from {@link #hasLanded}
   * @param shown whether the object shows its ribbon at all — for the primary, the "show
   *     trajectories" toggle; for a debris, {@link #debrisTrailShown}
   * @param now the current simulation date
   * @param touchdown the date the object reached the ground, its ephemeris' end
   * @return the ribbon's display this frame
   */
  static TrailDisplay trailDisplay(
      boolean landed, boolean shown, AbsoluteDate now, AbsoluteDate touchdown) {
    float opacity = landed ? touchdownFade(now, touchdown) : 1f;
    return new TrailDisplay(shown && opacity > 0f, opacity, landed);
  }

  /**
   * Whether the primary shows its ribbon at all this frame — the {@code shown} of its {@link
   * #trailDisplay}: the global "show trajectories" toggle, and nothing before the launch, where
   * there is no flight to trace yet.
   *
   * @param ephemeris the primary's display ephemeris
   * @param trajectoriesVisible the global "show trajectories" toggle
   * @param now the current simulation date
   * @return whether the primary's ribbon may be drawn
   */
  static boolean primaryTrailShown(
      MissionEphemeris ephemeris, boolean trajectoriesVisible, AbsoluteDate now) {
    return trajectoriesVisible && now.compareTo(ephemeris.startDate()) >= 0;
  }

  /**
   * Whether a debris shows its ribbon at all this frame — the {@code shown} of its {@link
   * #trailDisplay}. The global "show trajectories" toggle wins over everything, the followed object
   * included: off, no mission ribbon is drawn, and the menu's check mark says why. On, a debris
   * shows its ribbon when the "show debris" toggle is on or when it is the followed object.
   *
   * @param trajectoriesVisible the global "show trajectories" toggle
   * @param debrisVisible the global "show debris" toggle
   * @param followed whether this debris is the object the view follows
   * @return whether the debris' ribbon may be drawn
   */
  static boolean debrisTrailShown(
      boolean trajectoriesVisible, boolean debrisVisible, boolean followed) {
    return trajectoriesVisible && (debrisVisible || followed);
  }

  /**
   * The trajectory's alpha at {@code now} for a piece that touched down at {@code impactDate}: full
   * until impact, then ramping to zero over {@link #TOUCHDOWN_FADE_SECONDS} of simulation time. A
   * pure function of the clock, so rewinding past the impact un-fades it symmetrically.
   */
  private static float touchdownFade(AbsoluteDate now, AbsoluteDate impactDate) {
    double fraction = now.durationFrom(impactDate) / TOUCHDOWN_FADE_SECONDS;
    return (float) (1.0 - Math.min(1.0, Math.max(0.0, fraction)));
  }

  /**
   * Whether a rocket waits on its pad at {@code now}: the clock is before its launch, and its
   * trajectory starts at rest on the turning Earth. A piece released in flight never does: it does
   * not exist before its release. A pure function of the date, so rewinding past the launch puts
   * the rocket back on its pad by itself.
   *
   * <p>Read on the speed and not on the altitude, which the user types: a pad can be anywhere.
   *
   * @param ephemeris the object's display ephemeris
   * @param now the current simulation date
   * @return {@code true} until the launch of a rocket that starts from the ground
   */
  static boolean standsOnItsPad(MissionEphemeris ephemeris, AbsoluteDate now) {
    return now.compareTo(ephemeris.startDate()) < 0 && startsFromAPad(ephemeris);
  }

  private static boolean startsFromAPad(MissionEphemeris ephemeris) {
    MissionEphemerisPoint first = ephemeris.firstPoint();
    if (first.arc().body() != SolarSystemBody.EARTH) {
      return false;
    }
    Vector3D groundVelocity = EARTH_ROTATION.crossProduct(first.position());
    return first.velocity().distance(groundVelocity) < MAX_PAD_SPEED;
  }

  /**
   * The axis the primary is drawn along until it lands: {@link DrawnFlightAxis} in flight, and on
   * its pad the vertical of the place, carried with the globe. The first sample of its flight has
   * the same one, so the launch does not turn it.
   *
   * <p>In flight it is read off the flown sample and never off the drawn one: the latter is moved
   * down to the drawn ground, by up to half a kilometre, with the velocity it was flown at, and the
   * few centimetres per second the turning ground loses on the way would lay a rocket that has only
   * just left its pad flat.
   *
   * @param ephemeris the primary's display ephemeris
   * @param now the current simulation date
   * @return the unit axis, in the frame of the arc the primary is in
   */
  static Vector3D axisBeforeLanding(MissionEphemeris ephemeris, AbsoluteDate now) {
    return standsOnItsPad(ephemeris, now)
        ? renderedPointOf(ephemeris, now).position().normalize()
        : DrawnFlightAxis.of(ephemeris.displayPointAt(now));
  }

  /**
   * How far (m) a rocket is raised off the ground it leaves: {@link #LANDED_FLOAT_MARGIN_METERS} on
   * its pad, so the drawn ground's frame-to-frame float noise never swallows its base, then less
   * and less over the first {@link #PAD_MARGIN_CLIMB_METERS} of its climb. None for a piece
   * released in flight, nor for an object coming back down, which {@link #landedLiftMeters} looks
   * after.
   *
   * @param ephemeris the object's display ephemeris
   * @param point its sample now
   * @return the lift, in metres
   */
  static double padMarginMeters(MissionEphemeris ephemeris, MissionEphemerisPoint point) {
    double climb = point.altitudeMeters() - ephemeris.firstPoint().altitudeMeters();
    if (climb >= PAD_MARGIN_CLIMB_METERS || !startsFromAPad(ephemeris)) {
      return 0.0;
    }
    double verticalSpeed = point.velocity().dotProduct(point.position().normalize());
    if (verticalSpeed < -MIN_DESCENT_SPEED) {
      return 0.0;
    }
    return LANDED_FLOAT_MARGIN_METERS * (1.0 - Math.max(0.0, climb) / PAD_MARGIN_CLIMB_METERS);
  }

  /**
   * The sample an object — the primary or a debris — is <em>drawn</em> from now: its interpolated
   * sample, carried into the globe's current drawn rotation before its launch and once it has
   * landed (position and velocity, so the attitude it lies in, {@link #landedAttitude}, turns with
   * it), so an object on the ground rides the turning Earth instead of hanging at the frozen
   * inertial point of its launch or its impact; then brought onto the drawn ground once it is
   * within {@link GroundCorrection#BLEND_HEIGHT_METERS} of it, and raised by {@link
   * #padMarginMeters} around its launch. In flight or in orbit away from the ground it is {@link
   * MissionEphemeris#displayPointAt} itself.
   *
   * <p>It is the one raw point every reader of an object's position starts from — the renderer
   * (model, ribbon tip, every debris and the primary's eclipse occluder), the camera's {@code
   * FloatingOriginAppState}, and the {@code CameraTransitionAppState} fly-in — so the frame is
   * centred on exactly where the object is drawn: it neither jitters nor drifts as the Earth turns,
   * a fly-in to a landed object does not hop on its last frame, and a camera ten metres from a
   * piece on the ground sees it on the drawn surface rather than hundreds of metres off it.
   *
   * @param ephemeris the object's display ephemeris
   * @param now the current simulation date
   * @return the sample to draw
   */
  public static MissionEphemerisPoint renderedPointOf(
      MissionEphemeris ephemeris, AbsoluteDate now) {
    MissionEphemerisPoint drawn = groundCorrected(coRotatedPointOf(ephemeris, now), now);
    double margin = padMarginMeters(ephemeris, drawn);
    return margin == 0.0 ? drawn : raised(drawn, margin);
  }

  private static MissionEphemerisPoint raised(MissionEphemerisPoint point, double meters) {
    return new MissionEphemerisPoint(
        point.time(),
        point.position().add(meters, point.position().normalize()),
        point.velocity(),
        point.stageName(),
        point.propulsive(),
        point.mass(),
        point.altitudeMeters(),
        point.arc());
  }

  /**
   * {@code point} brought onto the drawn Earth ground at {@code now}; unchanged for another arc, a
   * point beyond reach of the ground, or before the drawn rotation is available.
   */
  private static MissionEphemerisPoint groundCorrected(
      MissionEphemerisPoint point, AbsoluteDate now) {
    if (point.arc().body() != SolarSystemBody.EARTH
        || !GroundCorrection.mayReach(point.position())) {
      return point;
    }
    return GroundCorrection.at(now)
        .map(correction -> groundCorrected(point, correction))
        .orElse(point);
  }

  /**
   * {@code point} brought onto the drawn Earth ground by a correction already in hand.
   *
   * @param point a drawn sample
   * @param correction the correction of the frame
   * @return the sample with its position corrected, or {@code point} itself for another arc
   */
  static MissionEphemerisPoint groundCorrected(
      MissionEphemerisPoint point, GroundCorrection correction) {
    if (point.arc().body() != SolarSystemBody.EARTH) {
      return point;
    }
    return new MissionEphemerisPoint(
        point.time(),
        correction.correct(point.position()),
        point.velocity(),
        point.stageName(),
        point.propulsive(),
        point.mass(),
        point.altitudeMeters(),
        point.arc());
  }

  /**
   * {@link #renderedPointOf} before the ground correction: co-rotated before the launch and once
   * landed. A rocket on its pad is stamped with the clock's date, not its launch's: the shadow it
   * may stand in is today's.
   */
  private static MissionEphemerisPoint coRotatedPointOf(
      MissionEphemeris ephemeris, AbsoluteDate now) {
    MissionEphemerisPoint pt = ephemeris.displayPointAt(now);
    boolean waiting = standsOnItsPad(ephemeris, now);
    if (!waiting && !hasLanded(ephemeris, now)) {
      return pt;
    }
    Optional<Quaternion> atContact =
        PlanetDrawnRotation.atAnyDate(SolarSystemBody.EARTH, pt.time());
    Optional<Quaternion> atNow = PlanetDrawnRotation.at(SolarSystemBody.EARTH, now);
    if (atContact.isEmpty() || atNow.isEmpty()) {
      return pt;
    }
    return new MissionEphemerisPoint(
        waiting ? now : pt.time(),
        rotateWithGlobe(pt.position(), atContact.get(), atNow.get()),
        rotateWithGlobe(pt.velocity(), atContact.get(), atNow.get()),
        pt.stageName(),
        pt.propulsive(),
        pt.mass(),
        pt.altitudeMeters(),
        pt.arc());
  }

  /**
   * Whether {@code track} is the object the rendered frame is centred on: the one the view follows,
   * or is about to, at the end of its flight to it.
   */
  private boolean isFollowed(DebrisTrack track, FocusView focus) {
    return focus.renderCentreObject() instanceof FollowedObject.Debris debris
        && debris.mission().equals(entry.id())
        && debris.role() == track.role()
        && debris.exemplar() == track.exemplarIndex();
  }

  /**
   * How a landed object lies on the ground: its axis along {@code heading}, horizontal, its roll
   * referenced to the vertical {@code up}, so {@code SpacecraftPresenter} turns the model's {@code
   * +Z} side — the one {@code Model3dView.groundClearanceMeters} measures — to the ground.
   *
   * @param heading the unit horizontal direction its nose points to
   * @param up the drawn globe's unit geodetic vertical under it
   */
  record LandedAttitude(Vector3D heading, Vector3D up) {}

  /**
   * The attitude a landed object lies in, from its impact velocity and the vertical under it.
   *
   * <p>The impact velocity always dips below the horizon — a fall ends on a downward crossing of
   * the ground — so an object drawn along it, base on its ground point, runs into the ground: 11.7°
   * down for a payload's fall, measured. Its horizontal part keeps the heading the object flew, so
   * the object only pitches up onto the ground. A fall at terminal speed has no ground-relative
   * heading (0.1 m/s measured on that fall), so the heading is the inertial one, which the Earth's
   * rotation dominates; near a pole that vanishes, and the object lies along celestial north, or
   * along any horizontal at the pole itself.
   *
   * @param impactVelocity the object's velocity, co-rotated with the globe
   * @param up the drawn globe's unit geodetic vertical under the object
   * @return the lying attitude
   */
  static LandedAttitude landedAttitude(Vector3D impactVelocity, Vector3D up) {
    Vector3D horizontal = impactVelocity.subtract(impactVelocity.dotProduct(up), up);
    if (horizontal.getNorm() < MIN_LANDED_HEADING_SPEED) {
      horizontal = Vector3D.PLUS_K.subtract(up.getZ(), up);
    }
    if (horizontal.getNorm() < 1e-9) {
      horizontal = up.orthogonal();
    }
    return new LandedAttitude(horizontal.normalize(), up);
  }

  /**
   * {@code point} lying in {@code attitude}: lifted by {@code liftMeters} along the vertical and
   * turned to the heading at its own speed — the direction is all the drawn pose reads, and the
   * speed stays true for anything that shows it.
   *
   * @param point a landed object's drawn sample
   * @param attitude the attitude it lies in
   * @param liftMeters how far to raise it off its ground point
   * @return the sample to draw
   */
  static MissionEphemerisPoint lying(
      MissionEphemerisPoint point, LandedAttitude attitude, double liftMeters) {
    return new MissionEphemerisPoint(
        point.time(),
        point.position().add(liftMeters, attitude.up()),
        attitude.heading().scalarMultiply(point.velocity().getNorm()),
        point.stageName(),
        point.propulsive(),
        point.mass(),
        point.altitudeMeters(),
        point.arc());
  }

  /**
   * How far a landed object is raised off its ground point: its mesh's clearance, plus {@link
   * #LANDED_FLOAT_MARGIN_METERS} so the drawn ground's frame-to-frame float noise never swallows
   * its underside.
   *
   * @param groundClearanceMeters the object's mesh clearance below its axis
   * @return the lift, in metres
   */
  static double landedLiftMeters(double groundClearanceMeters) {
    return groundClearanceMeters + LANDED_FLOAT_MARGIN_METERS;
  }

  /**
   * The attitude a landed Earth object lies in at {@code now}, from its co-rotated drawn sample;
   * empty for another arc, or before the drawn rotation is available.
   */
  private static Optional<LandedAttitude> landedAttitudeAt(
      MissionEphemerisPoint point, AbsoluteDate now) {
    if (point.arc().body() != SolarSystemBody.EARTH) {
      return Optional.empty();
    }
    return GroundCorrection.at(now)
        .map(correction -> landedAttitude(point.velocity(), correction.up(point.position())));
  }

  /**
   * Turns an ICRF vector — a position about the geocentre or a direction — by the globe's drawn
   * rotation between two dates: de-rotates by {@code atImpact} into the body-fixed frame and
   * re-rotates by {@code atNow}. Uses the same drawn rotation ({@link PlanetDrawnRotation}) that
   * turns the globe, so a landed piece stays on its ground point as the Earth turns. The uniform
   * render scale cancels under the rotation, leaving pure axis-mapping and quaternion.
   * Package-private and taking the rotations explicitly (rather than reading {@link
   * PlanetDrawnRotation}) so the frame algebra is testable off the ephemeris runtime.
   *
   * @param icrf the vector in ICRF axes (metres for a position, any scale for a direction)
   * @param atImpact the globe's drawn rotation at impact
   * @param atNow the globe's drawn rotation now
   * @return the vector turned by the drawn rotation since impact
   */
  static Vector3D rotateWithGlobe(Vector3D icrf, Quaternion atImpact, Quaternion atNow) {
    AxisConvention axes = RenderContext.planet(SolarSystemBody.EARTH).axisConvention();
    Quaternion drawnSinceImpact = atNow.mult(atImpact.inverse());
    Vector3f rotated = drawnSinceImpact.mult(JmeVectorAdapter.toVector3f(axes.icrfToJme(icrf)));
    return axes.jmeToIcrf(JmeVectorAdapter.toVector3D(rotated));
  }

  /**
   * A jettisoned piece's seat, at the place it detached from: a booster on the exact flank it was
   * mounted on (lateral fan, shared with the separation kick — {@link
   * SeparationImpulse#fanDirection}), the upper stage up where it sat within {@code after_s1} —
   * lifted along {@code axis}, the one it is drawn along — the core at the base (no seat).
   */
  private Vector3D debrisSeat(DebrisTrack track, MissionEphemerisPoint pt, Vector3D axis) {
    return switch (track.role()) {
      case BOOSTER ->
          StackSeat.offset(
              axis,
              pt.velocity(),
              pt.position(),
              0.0,
              BOOSTER_LATERAL_SPREAD_METERS,
              track.exemplarIndex(),
              boosterCount);
      case UPPER ->
          StackSeat.offset(
              axis,
              pt.velocity(),
              pt.position(),
              (1.0 - afterS1Fraction) * stackHeightMeters,
              0.0,
              1,
              1);
      case CORE, KICK -> Vector3D.ZERO;
    };
  }

  /** Rebuilds the debris views when a recomputation replaced the entry's debris list. */
  private void syncDebrisViews() {
    if (entry.getDebris() == builtDebris) {
      return;
    }
    rebuildDebrisViews();
  }

  private void rebuildDebrisViews() {
    for (TrackedObjectView debris : debrisViews) {
      debris.cleanup();
    }
    debrisViews.clear();
    builtDebris = entry.getDebris();
    MissionEphemeris primaryEphemeris = entry.getEphemeris().orElse(null);
    if (primaryEphemeris != null) {
      heatProfiles.request(
          builtDebris,
          primaryEphemeris,
          entry.mission().getAtmosphere(),
          context.getEngineConfig().reentry(),
          AssetFactory.get().assetLoadingExecutor());
      burnTimelines.request(
          primaryEphemeris,
          entry.mission().getVehicle(),
          AssetFactory.get().assetLoadingExecutor());
    }
    silhouette = PrimarySilhouette.from(builtDebris);
    boosterCount = (int) builtDebris.stream().filter(t -> t.role() == StageRole.BOOSTER).count();
    for (int i = 0; i < builtDebris.size(); i++) {
      DebrisTrack track = builtDebris.get(i);
      BodyRenderConfig config = debrisConfig(i, track);
      TrackedObjectView view =
          TrackedObjectView.create(
              context,
              config,
              objectOf(track),
              entry.id() + "-debris-" + i,
              trajectoryColor,
              debrisSelectHandler(track),
              (Node) primary.view().spatial(),
              false);
      // The trail is decided per frame in updateDebris (inertial ribbon in flight, faded after
      // touchdown); off until then, so a just-built debris never flashes a full trace.
      view.setInertialTrail(false);
      debrisViews.add(view);
    }
  }

  /**
   * The render config for one debris: the piece's own mesh derived from the launcher's, its label,
   * a neutral colour, the <em>launcher's</em> own draw scale, and the scale context of the arc it
   * starts in.
   *
   * <p><b>Same radius as the primary, on purpose.</b> Every piece mesh ({@code booster<i>}, {@code
   * core}, {@code S2}) is exported in the launcher's frame — one unit is the full stack, and a
   * piece fills its true fraction of it (measured: a Falcon Heavy booster is 0.65 unit, so 45 m of
   * the 70 m stack; the S2 is 0.21 unit). {@code Model3dView} scales a mesh by the vehicle height
   * and by the mesh's own extent, so feeding it the launcher height draws each piece at its true
   * size, in step with the primary and the {@code after_*} silhouettes. A per-piece radius was the
   * L2 placeholder that drew every piece at one fixed size regardless of the mesh.
   */
  private BodyRenderConfig debrisConfig(int index, DebrisTrack track) {
    RenderContext scale = RenderContext.planet(track.ephemeris().firstPoint().arc().body());
    String debrisMeshPath = modelPath.replace(".gltf", meshSuffixFor(track));
    return new BodyRenderConfig(
        "mission-" + entry.id() + "-debris-" + index,
        labelFor(track),
        trajectoryColor,
        drawnRadiusOf(entry),
        debrisMeshPath,
        scale);
  }

  /**
   * The mesh-path suffix for a jettisoned piece, glued onto the launcher's path — {@code
   * heavy_falcon.gltf} becomes {@code heavy_falcon-booster.gltf}. This is the render layer's own
   * asset mapping; the simulation carries only the role and index.
   *
   * <p><b>All boosters share one {@code -booster} mesh.</b> A block's exemplars are the same
   * physical booster, drawn as standalone debris (each spread to its own flank by the seat, PHY-5 /
   * L6). The per-exemplar meshes {@code -booster<i>} were exported as slices of the full stack and
   * carried each mount's own baked rotation, which drew them mis-oriented (PHY-5 / L7); the single
   * {@code -booster} is a recentered, un-rotated booster in the shared one-unit-stack frame.
   *
   * <p><b>The upper stage leaves as {@code after_s1}, not {@code S2}.</b> The primary flies the
   * {@code after_s1} silhouette (upper stage <em>and</em> fairing) right up to this separation,
   * because the fairing has no jettison of its own. Drawing the debris as the bare {@code S2} would
   * make it 12 m shorter than the remnant it detached from, so the piece would appear to shrink as
   * it separates; drawing it as {@code after_s1} makes it fill exactly the box the remnant
   * occupied, and it peels away seamlessly while the payload is revealed (PHY-5 / L6).
   */
  private static String meshSuffixFor(DebrisTrack track) {
    return switch (track.role()) {
      case BOOSTER -> "-booster.gltf";
      case CORE -> "-core.gltf";
      case UPPER -> "-after_s1.gltf";
      case KICK -> "-core.gltf";
    };
  }

  /** The label a jettisoned piece's icon shows — shared with the telemetry identity line (L2). */
  private static String labelFor(DebrisTrack track) {
    return FollowedObject.debrisLabel(track.role(), track.exemplarIndex());
  }

  /**
   * Pushes what the arc's own central body does to the light of the Sun on the primary spacecraft:
   * it may hide it, and its air colours it — the render body follows physics, not the camera. The
   * three quantities derived here — the render body, the converted position, and the context — are
   * pure functions of the sample and the focus, so recomputing them beside {@link
   * TrackedObjectView#updateFromPoint} cannot disagree with it. Debris push neither: they are lit
   * white and by the whole Sun.
   */
  private void pushSunlight(MissionEphemerisPoint point, FocusView focus) {
    SolarSystemBody renderBody = renderBodyOf(point, focus);
    RenderContext ctx = RenderContext.planet(renderBody);
    Vector3D position = renderPositionOf(point, renderBody);

    SolarSystemBody occluderBody = point.arc().body();
    Vector3D occluderCentreInRenderFrame =
        point.arc().convertPosition(Vector3D.ZERO, point.time(), TrajectoryArc.forBody(renderBody));
    Vector3D occluderPositionMeters = occluderCentreInRenderFrame.subtract(position);
    Vector3f occluderPositionRender =
        JmeVectorAdapter.toJmeBodyRelativePosition(occluderPositionMeters, ctx);
    float occluderRadiusRender =
        (float) (PlanetRadius.radiusFor(occluderBody) * ctx.unitsPerMeter());

    EphemerisServiceRegistry.get()
        .orElseThrow(() -> new OrbitlabException("Cannot get EphemerisService"))
        .trySampleHelioIcrf(occluderBody, point.time())
        .ifPresent(
            occluderHelio -> {
              Vector3D occluderHelioPosition = occluderHelio.getKey();
              double sunDistanceMeters = occluderHelioPosition.getNorm();
              Vector3D sunDirectionIcrf = occluderHelioPosition.negate().normalize();
              Vector3f sunDirectionRender =
                  JmeVectorAdapter.toVector3f(ctx.axisConvention().icrfToJme(sunDirectionIcrf));
              float sunApparentRadius =
                  (float) EclipseGeometry.sunApparentRadius(sunDistanceMeters);
              primary
                  .view()
                  .setOccluder(
                      occluderPositionRender,
                      occluderRadiusRender,
                      sunDirectionRender,
                      sunApparentRadius);
              primary
                  .view()
                  .setSunColour(
                      context
                          .air(occluderBody)
                          .map(
                              air ->
                                  air.sunColour(
                                      occluderPositionRender.negate(), sunDirectionRender))
                          .orElse(Vector3f.UNIT_XYZ));
            });
  }

  /**
   * Detaches all visual elements from the scene. Registration in {@link ApplicationContext} is
   * owned by {@link MissionOrchestratorAppState}, which deregisters this renderer before calling
   * here.
   */
  public void cleanup() {
    if (primary != null) {
      primary.cleanup();
    }
    for (TrackedObjectView debris : debrisViews) {
      debris.cleanup();
    }
    debrisViews.clear();
  }
}
