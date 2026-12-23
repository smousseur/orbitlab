package com.smousseur.orbitlab.states.mission;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HoverState;
import com.smousseur.orbitlab.app.view.FocusView;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.HoverConfig;
import com.smousseur.orbitlab.engine.ReentryFxConfig;
import com.smousseur.orbitlab.engine.scene.body.BodyRenderConfig;
import com.smousseur.orbitlab.engine.scene.body.LodView;
import com.smousseur.orbitlab.engine.scene.body.lod.Model3dView;
import com.smousseur.orbitlab.engine.scene.hover.HoverSubject;
import com.smousseur.orbitlab.engine.scene.hover.Hoverable;
import com.smousseur.orbitlab.engine.scene.spacecraft.NozzlePlumeView;
import com.smousseur.orbitlab.engine.scene.spacecraft.PayloadMounts;
import com.smousseur.orbitlab.engine.scene.spacecraft.PieceGeometry;
import com.smousseur.orbitlab.engine.scene.spacecraft.PlumeDrive;
import com.smousseur.orbitlab.engine.scene.spacecraft.ReentryVolumeView;
import com.smousseur.orbitlab.engine.scene.spacecraft.SpacecraftPresenter;
import com.smousseur.orbitlab.engine.view.JmeVectorAdapter;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryPolyline;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.orekit.time.AbsoluteDate;

/**
 * One drawn object of a mission: a spacecraft model ({@link LodView} + {@link SpacecraftPresenter})
 * and its trajectory ribbon ({@link MissionTrajectoryRenderer}), driven each frame from a
 * pre-computed {@link MissionEphemerisPoint}. It is the unit {@link MissionRenderer} fans out over:
 * the mission's primary object and each jettisoned debris are one of these.
 *
 * <p>It carries only what is common to every tracked object. The mission-level concerns of the
 * <em>primary</em> — the click handler that focuses it, and the eclipse occluder it pushes — stay
 * in {@link MissionRenderer}, which builds the primary with a click handler and pushes the occluder
 * onto its {@link #view()}. A debris is built with no click handler (it is not focusable in L1) and
 * pushes no occluder.
 */
final class TrackedObjectView implements Hoverable {

  private final SpacecraftPresenter presenter;
  private final LodView view;
  private final MissionTrajectoryRenderer trajectoryRenderer;

  /** What the shared hover knows this object as; its icon reports the cursor under that name. */
  private final HoverSubject subject;

  /**
   * How lit the hover wants this object, kept with the two factors below until the next {@link
   * #updateFromPoint} shows them.
   */
  private float hoverIntensity;

  /** How far this object's icon and its trace fade back while something else is hovered. */
  private float iconDim = 1f;

  private float traceDim = 1f;

  /**
   * Whether this object shows its far-range icon on top of its close-range 3D mesh. Always {@code
   * true} for the primary; a debris sets it from the global "show debris" toggle, so a decluttered
   * debris is only its 3D mesh up close (PHY-5 / L7).
   */
  private boolean secondaryDisplay = true;

  /**
   * Whether the name of this object's icon is drawn while the icon is not hovered, from the global
   * "show labels" setting; a hovered icon shows its name all the same.
   */
  private boolean labelShownAtRest = true;

  /**
   * Whether this object may draw its inertial trajectory ribbon, decided per frame by {@link
   * MissionRenderer}: on while the object flies or orbits, faded out after a touchdown, and for a
   * debris also off when it is hidden. The ribbon is drawn only while the object is not shown in 3D
   * as well: up close the mesh, its plumes and its plasma carry the motion, and a ribbon that only
   * traces the past is noise there. Being a function of the LOD, it also comes back by itself as
   * soon as the object turns back into its icon.
   */
  private boolean inertialTrail = true;

  /**
   * Whether the ribbon stops on its last sample instead of reaching this object's drawn position —
   * set once the object has landed, when the ribbon stays inertial while the object rides the
   * turning globe.
   */
  private boolean trailTipFrozen;

  /**
   * This object's re-entry plasma volume. Every tracked object carries one; only the objects whose
   * heat {@link MissionRenderer} feeds through {@link #setHeat} ever light it.
   */
  private final ReentryVolumeView volume;

  /**
   * This object's exhaust plumes; {@code null} for a debris, which never fires. Lit only while
   * {@link MissionRenderer} feeds a burn through {@link #setPlume}.
   */
  private final NozzlePlumeView plume;

  /** What drives the plumes this frame; {@link PlumeDrive#OFF} between burns. */
  private PlumeDrive plumeDrive = PlumeDrive.OFF;

  /** The heat intensity set for this frame, in {@code [0, 1]}; zero keeps the volume out. */
  private float heatIntensity;

  /** The air-relative velocity's direction set for this frame, in the arc's frame; or zero. */
  private Vector3D heatAxis = Vector3D.ZERO;

  /** The air-relative speed set for this frame, in m/s; it shapes the plasma's shock. */
  private float heatSpeed;

  /** The altitude set for this frame, in metres; it shapes and tints the plasma. */
  private float heatAltitude;

  /**
   * The angle this object is turned over by for a retrograde burn this frame, from 0 to pi; only
   * the primary is ever turned.
   */
  private double turn;

  /** Whether the last pose laid this object on the ground; only a piece is told. */
  private boolean lying;

  /**
   * The last mesh's nose, base and axis, measured off the render thread as it loads; {@code null}
   * until the first one has. The turn pivots about its middle, and the camera aims at it.
   */
  private volatile Measured piece;

  /**
   * A mesh's measure, with the path it was loaded from: a mesh is swapped asynchronously, so the
   * one measured may not be the one the date calls for yet.
   */
  private record Measured(String path, PieceGeometry geometry) {}

  private TrackedObjectView(
      SpacecraftPresenter presenter,
      LodView view,
      MissionTrajectoryRenderer trajectoryRenderer,
      HoverSubject subject,
      ReentryVolumeView volume,
      NozzlePlumeView plume) {
    this.presenter = presenter;
    this.view = view;
    this.trajectoryRenderer = trajectoryRenderer;
    this.subject = subject;
    this.volume = volume;
    this.plume = plume;
  }

  /**
   * Builds a tracked-object view and attaches it to the scene, exactly as the mission's spacecraft
   * was set up before L1: a {@link LodView} on the near bodies node, its 3D model loaded
   * asynchronously, and a trajectory renderer on the near orbits node.
   *
   * @param context the application context
   * @param config the render configuration (id, name, colour, drawn radius, mesh, scale context)
   * @param object which object of the mission this is, for the hover its icon reports
   * @param trajectoryId the discriminator for this object's ribbon geometry name — unique per
   *     object
   * @param trajectoryColor the ribbon colour
   * @param onClick the focus handler, or {@code null} for an object that is not clickable (debris)
   * @param parent the scene node to hang the object's anchor under — the near bodies node for the
   *     primary, the primary's own anchor for a debris so it can be placed relative to it (PHY-5,
   *     the GEO "tremble" fix)
   * @param withPlume whether the object fires, and so carries exhaust plumes: the primary does, a
   *     debris never
   * @return the attached view
   */
  static TrackedObjectView create(
      ApplicationContext context,
      BodyRenderConfig config,
      FollowedObject object,
      String trajectoryId,
      ColorRGBA trajectoryColor,
      Runnable onClick,
      Node parent,
      boolean withPlume) {
    Node guiNode = context.guiGraph().getPlanetBillboardsNode();
    HoverConfig hoverConfig = context.getEngineConfig().hover();
    HoverState hoverState = context.hoverState();
    HoverSubject subject = new HoverSubject.Craft(object);
    LodView view =
        new LodView(
            guiNode,
            config,
            hoverConfig,
            context.model3dAttacher(),
            onClick,
            entered -> {
              if (entered) {
                hoverState.iconEntered(subject);
              } else {
                hoverState.iconExited(subject);
              }
            },
            null);
    SpacecraftPresenter presenter = new SpacecraftPresenter(config.id(), view);
    presenter.setVisible(true);

    Node anchor = (Node) view.spatial();
    anchor.attachChild(view.nearSpatial());
    parent.attachChild(anchor);

    ReentryFxConfig reentry = context.getEngineConfig().reentry();
    ReentryVolumeView volume =
        new ReentryVolumeView(
            (Node) view.nearSpatial(),
            AssetFactory.get().createReentryVolume(reentry),
            reentry.volume());

    NozzlePlumeView plume =
        withPlume
            ? new NozzlePlumeView((Node) view.nearSpatial(), context.getEngineConfig().plume())
            : null;

    MissionTrajectoryRenderer trajectoryRenderer =
        new MissionTrajectoryRenderer(trajectoryId, trajectoryColor, hoverConfig);
    trajectoryRenderer.initialize(context.sceneGraph().nearOrbitsNode());

    TrackedObjectView tracked =
        new TrackedObjectView(presenter, view, trajectoryRenderer, subject, volume, plume);
    tracked.loadModelAsync(config.modelPath());
    return tracked;
  }

  /**
   * Loads a GLTF path into a model view off the render thread, twilight-shaded, then attaches it.
   * The model is measured for the plasma volume on the way, while it is still detached, and its
   * mesh handed to the plumes.
   */
  private void loadModelAsync(String path) {
    Model3dView model3dView = view.getModel3dView();
    CompletableFuture.supplyAsync(
            () -> model3dView.loadModel(path), AssetFactory.get().assetLoadingExecutor())
        .thenApply(spatial -> measured(path, spatial))
        .thenApply(spatial -> AssetFactory.get().applyLambert(spatial, 0.3f))
        .thenAccept(model3dView::onModelLoaded);
  }

  /**
   * Loads a mesh at a given real-world size, off the render thread, then attaches it — the payload
   * silhouette the primary shrinks to (PHY-5 / L5), whose size comes from the catalog rather than
   * from the launcher's radius. The mesh is mounted on the launcher's convention first (see {@link
   * PayloadMounts}), so the plasma volume, the turn's pivot, the plumes and the ground clearance
   * all measure it as it is drawn; then measured like {@link #loadModelAsync}.
   */
  private void loadModelNormalizedAsync(String path, double sizeMeters) {
    Model3dView model3dView = view.getModel3dView();
    CompletableFuture.supplyAsync(
            () -> model3dView.loadModelNormalized(path, sizeMeters),
            AssetFactory.get().assetLoadingExecutor())
        .thenApply(spatial -> PayloadMounts.mount(path, spatial))
        .thenApply(spatial -> measured(path, spatial))
        .thenApply(spatial -> AssetFactory.get().applyLambert(spatial, 0.3f))
        .thenAccept(model3dView::onModelLoaded);
  }

  /**
   * Hands the plasma volume and the turn the nose and body of a freshly loaded model, and the
   * plumes its mesh and scale; returns the model unchanged.
   */
  private Spatial measured(String path, Spatial model) {
    PieceGeometry measured = PieceGeometry.measure(model);
    piece = new Measured(path, measured);
    volume.setPieceGeometry(measured);
    if (plume != null) {
      plume.setMesh(path, model.getLocalScale().y);
    }
    return model;
  }

  /**
   * Swaps this object's mesh for the one at {@code path} — the live silhouette change the primary
   * makes as it sheds pieces (PHY-5 / L3). The load is asynchronous, and the attach replaces the
   * previous model rather than overlapping it (see {@code OrbitLabApplication.attach}).
   *
   * @param path the GLTF asset path of the new silhouette
   */
  void swapMesh(String path) {
    loadModelAsync(path);
  }

  /**
   * Swaps this object's mesh for the one at {@code path}, drawn at {@code drawnSizeMeters} rather
   * than at the launcher's scale — the primary shrinking to its payload (PHY-5 / L5). The mesh is
   * normalized by its own bounding box, so a third-party asset with any intrinsic scale lands at
   * the right size.
   *
   * @param path the GLTF asset path of the payload mesh
   * @param drawnSizeMeters the size, in metres, the payload's largest dimension should span
   */
  void swapMesh(String path, double drawnSizeMeters) {
    loadModelNormalizedAsync(path, drawnSizeMeters);
  }

  /**
   * Sets how hot this object is for the next {@link #updateFromPoint}: its re-entry heat intensity,
   * the direction its plasma flows along, and the speed and altitude that shape and tint the
   * plasma, all read off its heat profile at the current date.
   *
   * @param intensity the heat intensity, in {@code [0, 1]}; zero keeps the volume out
   * @param axis the air-relative velocity's direction, in the arc's frame; {@link Vector3D#ZERO}
   *     when there is none
   * @param speedMs the air-relative speed, in m/s
   * @param altitudeM the altitude, in metres
   */
  void setHeat(double intensity, Vector3D axis, double speedMs, double altitudeM) {
    this.heatIntensity = (float) intensity;
    this.heatAxis = axis;
    this.heatSpeed = (float) speedMs;
    this.heatAltitude = (float) altitudeM;
  }

  /**
   * Sets the simulated clock the plasma's turbulence drifts with: frozen when paused, backward when
   * rewound, eased toward its mean when played fast.
   *
   * @param flowSeconds the simulated seconds since the start of this object's ephemeris
   * @param clockRate the simulated seconds per real second, negative when rewinding, zero when
   *     paused
   */
  void setFlowClock(double flowSeconds, double clockRate) {
    volume.setFlow((float) flowSeconds, clockRate);
  }

  /**
   * Sets what drives this object's exhaust plumes for the next {@link #updateFromPoint}; ignored by
   * an object that carries none.
   *
   * @param drive the plumes' drive at the current date
   */
  void setPlume(PlumeDrive drive) {
    this.plumeDrive = drive;
  }

  /**
   * Sets the angle this object is turned over by for a retrograde burn for the next {@link
   * #updateFromPoint}: it pitches through its local vertical about the middle of its mesh, so the
   * mesh turns in place while its drawn point, and everything keyed on it, stays put.
   *
   * @param angle the turn, from 0 (nose first) to pi (tail first)
   */
  void setTurn(double angle) {
    this.turn = angle;
  }

  /**
   * The middle of the current mesh along its axis, in its bucket's frame: the point a turn pivots
   * about. The origin until a mesh has been measured.
   */
  private Vector3f pivot() {
    Measured measured = piece;
    return measured == null ? new Vector3f() : pivotOf(measured.geometry());
  }

  /**
   * The middle of this object's mesh as it was last posed: its attitude, its seat and its turn over
   * for a retrograde burn all count.
   *
   * @return the middle, from the point the object is drawn at, in the world's axes, in km; empty
   *     until a mesh has been measured
   */
  Optional<Vector3f> middle() {
    return Optional.ofNullable(piece).map(this::middleOf);
  }

  /**
   * {@link #middle()}, provided the mesh it would be read off is the one expected.
   *
   * @param path the asset path of the mesh the date calls for
   * @return the middle, empty while another mesh is still there
   */
  Optional<Vector3f> middleOf(String path) {
    return Optional.ofNullable(piece)
        .filter(measured -> measured.path().equals(path))
        .map(this::middleOf);
  }

  private Vector3f middleOf(Measured measured) {
    Node bucket = view.getModel3dView().getModelBucket();
    return bucket
        .getLocalRotation()
        .mult(pivotOf(measured.geometry()))
        .addLocal(bucket.getLocalTranslation());
  }

  /**
   * Tells whether the pose to come lays this object on the ground.
   *
   * @param lying whether it lies there
   */
  void setLying(boolean lying) {
    this.lying = lying;
  }

  /** Whether it lay on the ground as last posed, which {@link #middle()} is read off. */
  boolean isLying() {
    return lying;
  }

  /**
   * The middle of a measured mesh along its axis, in its bucket's frame: halfway between its base
   * and its nose, on its axis — which a third-party payload puts anywhere about its own origin.
   *
   * @param piece the mesh's measure
   * @return the point a turn pivots about
   */
  static Vector3f pivotOf(PieceGeometry piece) {
    return new Vector3f(
        piece.axisXUnits(),
        0.5f * (piece.noseHeightUnits() + piece.baseHeightUnits()),
        piece.axisZUnits());
  }

  /** The LOD view, so {@link MissionRenderer} can push the primary's eclipse occluder onto it. */
  LodView view() {
    return view;
  }

  /**
   * How far this object's current mesh reaches below its axis once lying on the ground — the lift
   * that rests it on the surface when landed. Zero until the mesh has loaded.
   *
   * @return the ground clearance, in metres
   */
  double groundClearanceMeters() {
    return view.getModel3dView().groundClearanceMeters();
  }

  /**
   * Moves this object's anchor under {@code parent}, if it is not already there. Used to promote
   * the followed debris to the near-bodies node so the floating origin cancels its position
   * exactly, and to hang every other debris back under the primary (SEL-1 / L2, approach A). {@code
   * attachChild} detaches from the previous parent, and the guard keeps a steady frame a no-op.
   *
   * @param parent the node to hang this object's anchor under
   */
  void reparent(Node parent) {
    Node anchor = (Node) view.spatial();
    if (anchor.getParent() != parent) {
      parent.attachChild(anchor);
    }
  }

  /**
   * Draws this object from one sample: pose, screen, and trajectory prefix, all in the sample's own
   * render context. The velocity stays in the arc's own frame (see {@code
   * MissionRenderer.updateFromEphemeris}); the position is converted once, here, and serves both
   * the model pose and the ribbon tip.
   *
   * <p>The {@code seat} is <em>not</em> added to the anchor's position — that is left on the
   * propagated point, which is what the floating origin cancels, so the anchor keeps full precision
   * far from Earth. It is applied instead as a small near-frame offset on the model itself ({@link
   * com.smousseur.orbitlab.engine.scene.body.BodyView#setModelOffset}) and on the ribbon tip: each
   * piece is authored base-at-origin, so without a seat every piece and every shrunk silhouette
   * would pile on the one propagated point. Render-only — the sample's stored position is
   * untouched, keeping the gated trajectory clean.
   *
   * @param point the interpolated sample to draw
   * @param noseAxis the direction the nose points, in the arc's frame: {@link DrawnFlightAxis} for
   *     an object in flight, the lying heading for a landed one
   * @param seat the body-frame seat offset in metres (in the arc's frame), from {@link StackSeat};
   *     {@link Vector3D#ZERO} for an unseated object
   * @param upHint the roll reference in the arc's frame, or {@code null} to roll about world up. A
   *     booster passes its separation (fan) direction so its marked face turns outward, keeping the
   *     orientation it had while mounted (PHY-5 / L7)
   * @param referencePoint the object this one is drawn relative to — the primary, whose scene
   *     anchor a debris hangs under — or {@code null} for the primary itself, placed absolutely
   * @param trail this object's display polyline
   * @param upTo index of the last trail vertex flown at the current instant
   * @param cam the active camera
   * @param tpf frame time in seconds
   * @param view the current focus
   * @param now the current simulation date, for the ribbon's ground correction
   */
  void updateFromPoint(
      MissionEphemerisPoint point,
      Vector3D noseAxis,
      Vector3D seat,
      Vector3D upHint,
      MissionEphemerisPoint referencePoint,
      TrajectoryPolyline trail,
      int upTo,
      Camera cam,
      float tpf,
      FocusView view,
      AbsoluteDate now) {
    SolarSystemBody renderBody = MissionRenderer.renderBodyOf(point, view);
    RenderContext ctx = RenderContext.planet(renderBody);
    Vector3D position = MissionRenderer.renderPositionOf(point, renderBody);
    // The object this one is placed relative to — a debris relative to its primary, whose scene
    // anchor it now hangs under — or {@code null} when it has none (the primary, or a followed
    // debris the near frame is centred on). Subtracting it cancels the two large GCRF coordinates
    // in
    // double before the float conversion; otherwise, far from Earth (GEO), the float subtraction
    // the
    // scene graph does between two independently-rounded coordinates jitters the model by metres
    // each frame (PHY-5, the debris "tremble").
    Vector3D referencePosition =
        referencePoint == null
            ? null
            : MissionRenderer.renderPositionOf(referencePoint, renderBody);
    // The primary passes no reference: it is placed absolutely and cancels the near-frame offset
    // exactly, as before. A debris stays relative to its reference.
    Vector3D modelPosition =
        referencePosition == null ? position : position.subtract(referencePosition);
    Vector3f upWorld =
        upHint == null
            ? Vector3f.UNIT_Y
            : JmeVectorAdapter.toVector3f(ctx.axisConvention().icrfToJme(upHint.normalize()));
    presenter.updatePose(modelPosition, noseAxis, tpf, ctx, upWorld, turn, point.position());
    this.view.setModelOffset(
        JmeVectorAdapter.toJmeBodyRelativePosition(seat, ctx)
            .addLocal(presenter.flipCompensation(pivot())));
    this.view.setIconFallbackEnabled(secondaryDisplay);
    // Before the screen update, which places the icon from its size.
    this.view.setLabelShownAtRest(labelShownAtRest);
    this.view.setHoverIntensity(hoverIntensity);
    this.view.setHoverDim(iconDim);
    trajectoryRenderer.setHoverLook(hoverIntensity, traceDim);
    this.view.updateScreen(cam, true);
    Model3dView model = this.view.getModel3dView();
    volume.update(
        heatIntensity,
        heatAxis(ctx),
        heatSpeed,
        heatAltitude,
        model.getModelBucket(),
        model.isVisible());
    if (plume != null) {
      plume.update(plumeDrive, model.getModelBucket(), model.isVisible(), cam.getLocation());
    }
    // Read after updateScreen above, so this is this frame's LOD decision and not the last one's.
    if (inertialTrail && !this.view.isShowing3d()) {
      trajectoryRenderer.setVisible(true);
      // Expressed about the same reference as the mesh — the primary for a debris hung under it —
      // so
      // the line's geometry cancels the near-frame offset exactly and stays steady up close,
      // instead
      // of jittering the way a geocentre-relative line does (SEL-1 / L2). The primary and a
      // followed
      // debris have no reference and key on their own position, as before.
      Vector3D trailReference = referencePosition == null ? position : referencePosition;
      Vector3D trailTip = trailTipFrozen ? null : position;
      trajectoryRenderer.update(
          trail,
          upTo,
          trailTip,
          trailReference,
          seat,
          CoRotatingTrail.groundFollowing(point),
          ctx,
          now);
    } else {
      trajectoryRenderer.setVisible(false);
    }
  }

  /**
   * Sets whether this object shows its far-range icon. The primary keeps the default {@code true};
   * a debris is driven from the global "show debris" toggle (PHY-5 / L7).
   *
   * @param on whether the far-range icon is shown
   */
  void setSecondaryDisplay(boolean on) {
    this.secondaryDisplay = on;
  }

  /**
   * Sets whether the name of this object's icon is drawn while the icon is not hovered. Applied on
   * the next {@link #updateFromPoint}, before the icon is placed.
   *
   * @param shown {@code true} to draw the name at rest, {@code false} to draw it only while hovered
   */
  void setLabelShownAtRest(boolean shown) {
    this.labelShownAtRest = shown;
  }

  @Override
  public HoverSubject subject() {
    return subject;
  }

  @Override
  public Geometry trace() {
    return trajectoryRenderer.geometry();
  }

  @Override
  public void setHoverLook(float intensity, float iconDim, float traceDim) {
    this.hoverIntensity = intensity;
    this.iconDim = iconDim;
    this.traceDim = traceDim;
  }

  /**
   * Sets whether this object may draw its inertial trajectory ribbon — on in flight, off once it
   * has landed and faded, and for a debris off when it is hidden. The ribbon is still hidden while
   * the object is shown in 3D.
   *
   * @param on whether the inertial ribbon may be drawn
   */
  void setInertialTrail(boolean on) {
    this.inertialTrail = on;
  }

  /**
   * Sets whether the ribbon stops on its last sample rather than reaching this object. Frozen once
   * the object has landed: the ribbon is inertial and the object rides the turning globe, so a tip
   * still reaching it would stretch a segment across the ground as the Earth turns.
   *
   * @param frozen whether the ribbon ends on its last sample
   */
  void setTrailTipFrozen(boolean frozen) {
    this.trailTipFrozen = frozen;
  }

  /**
   * Scales the trajectory ribbon's alpha, for the touchdown fade of a landed object.
   *
   * @param opacity the alpha multiplier, 1 opaque and 0 invisible
   */
  void setTrailOpacity(float opacity) {
    trajectoryRenderer.setOpacity(opacity);
  }

  /** The heat axis in the render context's JME axes, or zero when there is none. */
  private Vector3f heatAxis(RenderContext ctx) {
    if (heatAxis.getNorm() == 0.0) {
      return Vector3f.ZERO;
    }
    return JmeVectorAdapter.toVector3f(ctx.axisConvention().icrfToJme(heatAxis));
  }

  void setVisible(boolean visible) {
    view.setVisible(visible);
    trajectoryRenderer.setVisible(visible);
    if (!visible) {
      volume.putOut();
      if (plume != null) {
        plume.putOut();
      }
    }
  }

  void cleanup() {
    view.spatial().removeFromParent();
    view.detach();
    trajectoryRenderer.cleanup();
  }
}
