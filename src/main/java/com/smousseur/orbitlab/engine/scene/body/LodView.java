package com.smousseur.orbitlab.engine.scene.body;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.engine.HoverConfig;
import com.smousseur.orbitlab.engine.scene.atmosphere.Air;
import com.smousseur.orbitlab.engine.scene.body.lod.BillboardIconView;
import com.smousseur.orbitlab.engine.scene.body.lod.Model3dAttacher;
import com.smousseur.orbitlab.engine.scene.body.lod.Model3dView;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Level-of-detail view for a body (planet or spacecraft) that switches between a 3D model and a 2D
 * icon based on the camera distance relative to the body's radius.
 *
 * <p>When the camera is close enough (within {@code radius * lodMultiplier}), the full 3D model is
 * displayed. When farther away, a simple colored icon with a label is shown instead, unless the
 * body is drawn there as a disc, see {@link #setDiscDrawn}.
 */
public final class LodView implements BodyView {
  private final Node farAnchor;
  private final Node anchor3d;
  private final BillboardIconView iconView;
  private final Model3dView model3dView;
  private final BodyRenderConfig config;
  private final Consumer<Boolean> onLodChanged;
  private boolean lastShow3d = false;
  private boolean iconFallbackEnabled = true;
  private boolean discDrawn;

  /**
   * Creates a new LOD view for a body, setting up both the 3D model view and the icon view.
   *
   * @param guiNode the GUI node for attaching the 2D icon overlay
   * @param config the render configuration for this body
   * @param hoverConfig the hover tuning of the icon
   * @param onClick optional click handler for the icon; null for no click behavior
   * @param onHover optional hover handler for the icon; receives {@code true} when the cursor
   *     enters it, {@code false} when it leaves it or the icon is hidden under it. May be null.
   * @param onLodChanged optional callback invoked when LOD state changes; receives {@code true}
   *     when the 3D model is shown, {@code false} when the icon is shown. May be null.
   */
  public LodView(
      Node guiNode,
      BodyRenderConfig config,
      HoverConfig hoverConfig,
      Model3dAttacher model3dAttacher,
      Runnable onClick,
      Consumer<Boolean> onHover,
      Consumer<Boolean> onLodChanged) {
    Objects.requireNonNull(guiNode, "guiNode");
    Objects.requireNonNull(config, "config");
    Objects.requireNonNull(hoverConfig, "hoverConfig");
    this.config = config;
    this.onLodChanged = onLodChanged;
    this.farAnchor = new Node("Anchor-" + config.id());
    this.anchor3d = new Node("BodyAnchor-" + config.id());
    this.iconView = new BillboardIconView(guiNode, config, hoverConfig, onClick, onHover);
    this.model3dView = new Model3dView(model3dAttacher, anchor3d, config);
  }

  @Override
  public Spatial spatial() {
    return farAnchor;
  }

  @Override
  public Spatial nearSpatial() {
    return anchor3d;
  }

  @Override
  public void setPositionWorld(Vector3f position) {
    farAnchor.setLocalTranslation(position);
  }

  @Override
  public void setRotationWorld(Quaternion rotation) {
    model3dView.getModelBucket().setLocalRotation(rotation);
  }

  @Override
  public void setModelOffset(Vector3f offset) {
    model3dView.getModelBucket().setLocalTranslation(offset);
  }

  @Override
  public void setVisible(boolean visible) {
    model3dView.setVisible(visible);
    iconView.setVisible(visible);
  }

  @Override
  public void setShellSpin(float angleRad) {
    model3dView.setShellSpin(angleRad);
  }

  @Override
  public void setRingSunlight(Vector3f sunDirectionWorld, float sunApparentRadiusRadians) {
    model3dView.setRingSunlight(sunDirectionWorld, sunApparentRadiusRadians);
  }

  @Override
  public void setHoverIntensity(float intensity) {
    iconView.setHoverIntensity(intensity);
  }

  @Override
  public void setHoverDim(float dim) {
    iconView.setHoverDim(dim);
  }

  @Override
  public void setLabelShownAtRest(boolean shown) {
    iconView.setLabelShownAtRest(shown);
  }

  /**
   * Returns the 3D model view component for this body.
   *
   * @return the body's 3D model view
   */
  public Model3dView getModel3dView() {
    return model3dView;
  }

  /**
   * Updates the LOD state by switching between the 3D model and icon views based on the camera's
   * distance to the body anchor.
   *
   * <p><b>{@code allow3d} is a veto, not a hint.</b> Every planet's 3D model is parked on the near
   * viewport's origin and {@code SceneGraph.showBodySpatial} culls all but the one the scene is
   * centred on, so a body this view promotes without permission is dropped by that cull — while the
   * branch below has already taken its icon away. The body then draws nowhere at all. That is
   * invisible in a static view, where the only body you can get close to is the focused one, and
   * plainly visible during a camera transition, which flies at a body that will not be focused
   * until the last frame: it used to vanish partway through the approach and pop back on arrival.
   *
   * @param cam the active camera used for distance calculation and screen projection
   * @param allow3d whether this body is allowed to occupy the near viewport
   */
  @Override
  public void updateScreen(Camera cam, boolean allow3d) {
    Vector3f bodyPos = farAnchor.getWorldTranslation();
    float distance = cam.getLocation().distance(bodyPos);
    if (distance <= 0f) distance = 1e-6f;
    double radiusUnits = config.radiusMeters() * config.renderContext().unitsPerMeter();

    // Perspective projection: tan(halfFovY) = frustumTop / frustumNear
    float tanHalfFov = Math.max(1e-6f, cam.getFrustumTop() / cam.getFrustumNear());
    float projectedRadiusPx =
        (float) (radiusUnits / distance) * (cam.getHeight() * 0.5f) / tanHalfFov;

    // Icon is 16 px wide => 8 px half-size. Hysteresis band 6↔10 px prevents
    // boundary flicker when the projected radius hovers around the threshold.
    float threshold = lastShow3d ? 6f : 10f;
    boolean show3d = allow3d && projectedRadiusPx >= threshold;
    lastShow3d = show3d;

    if (show3d) {
      model3dView.setVisible(true);
      iconView.setVisible(false);
    } else if (iconFallbackEnabled) {
      model3dView.setVisible(false);
      iconView.setVisible(!discDrawn);
      iconView.updateScreenPosition(cam, farAnchor);
    } else {
      // No icon fallback: a decluttered debris shows its 3D mesh up close and nothing when it is
      // too small to draw in 3D — no icon, no label.
      model3dView.setVisible(false);
      iconView.setVisible(false);
    }
    if (onLodChanged != null) {
      onLodChanged.accept(show3d);
    }
  }

  /**
   * Whether the last {@link #updateScreen} chose the 3D model over the icon — the decision itself,
   * hysteresis included, rather than the model's visibility, which {@link #setVisible} also drives.
   * Read in the same frame, after {@code updateScreen}, it is that frame's decision.
   *
   * @return {@code true} when the 3D model was chosen, {@code false} before the first update
   */
  @Override
  public boolean isShowing3d() {
    return lastShow3d;
  }

  /**
   * Whether this view falls back to its 2D icon when it is too small to draw in 3D. Default {@code
   * true} (planets and the mission primary always keep an icon); a decluttered debris sets it
   * {@code false} so it shows nothing beyond its close-range 3D mesh (PHY-5 / L7).
   *
   * @param enabled whether the far-range icon may be shown
   */
  public void setIconFallbackEnabled(boolean enabled) {
    this.iconFallbackEnabled = enabled;
  }

  @Override
  public void detach() {
    iconView.detach();
  }

  @Override
  public void setOccluder(
      Vector3f occluderPositionWorld,
      float occluderRadiusWorld,
      Vector3f sunDirectionWorld,
      float sunApparentRadiusRadians) {
    model3dView.setOccluder(
        occluderPositionWorld, occluderRadiusWorld, sunDirectionWorld, sunApparentRadiusRadians);
  }

  @Override
  public void setSunColour(Vector3f colour) {
    model3dView.setSunColour(colour);
  }

  @Override
  public Optional<Sunlight> sunlight() {
    return model3dView.sunlight();
  }

  @Override
  public void setDiscDrawn(boolean drawn) {
    discDrawn = drawn;
  }

  @Override
  public Optional<Sunlight> wearAir(Air air, Vector3f eye) {
    return lastShow3d ? model3dView.wearAir(air, eye) : Optional.empty();
  }
}
