package com.smousseur.orbitlab.engine.scene.body;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.engine.scene.atmosphere.Air;
import java.util.Optional;

/**
 * Interface for rendering a body (planet or spacecraft) in the 3D scene. Implementations manage the
 * body's spatial node, position, rotation, screen-space updates, and visibility.
 */
public interface BodyView {

  /**
   * Returns the root spatial node anchored in the 3D world that represents this body.
   *
   * @return the body's spatial node
   */
  Spatial spatial();

  /**
   * Near spatial spatial.
   *
   * @return the spatial
   */
  Spatial nearSpatial();

  /**
   * Sets the body's position in world coordinates.
   *
   * @param position the world position to apply
   */
  void setPositionWorld(Vector3f position);

  /**
   * Sets the body's rotation in world coordinates.
   *
   * @param rotation the world rotation to apply
   */
  void setRotationWorld(Quaternion rotation);

  /**
   * Offsets this body's drawn mesh from its anchor, in the near frame — the render-only stack seat
   * . Applied to the model and not to the anchor on purpose: the anchor is what the floating origin
   * cancels, so moving it would lose the small seat to float cancellation far from Earth (the GEO
   * jitter), and anything hung under the anchor — a mission's debris — would inherit the primary's
   * seat. Default no-op.
   *
   * @param offset the offset in near-view units, or {@link Vector3f#ZERO} for none
   */
  default void setModelOffset(Vector3f offset) {}

  /**
   * Updates screen-space dependent state such as LOD switching and billboard positioning based on
   * the current camera.
   *
   * @param cam the active camera
   * @param allow3d whether this body may be promoted to its 3D model at all. The near viewport
   *     draws a single body, sitting on its origin, so only the body the scene is currently centred
   *     on can be shown in 3D; every other one has to stay an icon however large it projects. A
   *     view that answers {@code false} here keeps its icon regardless of the camera distance.
   */
  void updateScreen(Camera cam, boolean allow3d);

  /**
   * Whether the last {@link #updateScreen} chose this body's 3D model over its icon.
   *
   * @return {@code true} when the model was chosen; {@code false} by default, for views without one
   */
  default boolean isShowing3d() {
    return false;
  }

  /**
   * Sets the visibility of this body view.
   *
   * @param visible {@code true} to show, {@code false} to hide
   */
  void setVisible(boolean visible);

  /** Detaches this body view from the scene graph, cleaning up any GUI or 3D nodes. */
  void detach();

  /**
   * Provides a hint for level-of-detail adjustments based on the camera distance and screen-space
   * size. Default implementation is a no-op.
   *
   * @param distanceToCamera the distance from the camera to the body in world units
   * @param screenSizePx the approximate screen size of the body in pixels
   */
  default void updateLodHint(float distanceToCamera, float screenSizePx) {}

  /**
   * Turns a shell of this body's model independently of the model as a whole — a cloud deck that
   * does not keep the body's own rotation. Default implementation is a no-op, for the bodies whose
   * model is a single globe, which is all of them but Venus.
   *
   * @param angleRad the angle in radians about the body's measured pole
   */
  default void setShellSpin(float angleRad) {}

  /**
   * Lights this body's ring system for the frame, so its planet casts a shadow across it.
   *
   * <p>Only the Sun is passed. The occulter of a ring is its own planet, whose centre and drawn
   * radius the view already holds — see {@code Model3dView.setRingSunlight}, which fills them in.
   * Default implementation is a no-op, for the nine bodies whose model carries no ring.
   *
   * @param sunDirectionWorld unit vector toward the Sun, in this body's world space
   * @param sunApparentRadiusRadians the Sun's angular radius as seen from this body, in radians
   */
  default void setRingSunlight(Vector3f sunDirectionWorld, float sunApparentRadiusRadians) {}

  /**
   * Shows how strongly this body is hovered: its icon grows and brightens with the intensity.
   * Default implementation is a no-op, for views without an icon.
   *
   * @param intensity the hover intensity, 0 at rest and 1 fully lit
   */
  default void setHoverIntensity(float intensity) {}

  /**
   * Shows how far this body fades back while another one is lit: its icon fades, keeping its colour
   * and size. Default implementation is a no-op, for views without an icon.
   *
   * @param dim the opacity factor, 1 for a body that is not dimmed
   */
  default void setHoverDim(float dim) {}

  /**
   * Sets whether this body's name is drawn while its icon is not hovered; a hovered icon shows it
   * all the same. To be called before {@link #updateScreen}, which places the icon from its size.
   * Default implementation is a no-op, for views without an icon.
   *
   * @param shown {@code true} to draw the name at rest, {@code false} to draw it only while hovered
   */
  default void setLabelShownAtRest(boolean shown) {}

  /**
   * Sets the occulter used by this body's per-fragment eclipse shading . {@code
   * occluderPositionWorld} and {@code occluderRadiusWorld} are in this body's own world space —
   * world units, relative to this body's own anchor. {@code sunDirectionWorld} is a unit vector in
   * that same world space, not view space: pushing the occulter and light direction together as
   * world-space data avoids needing a camera or view matrix at the call site, since the
   * per-fragment test only ever compares vectors expressed about this body's own anchor. Default
   * implementation is a no-op, for bodies that never receive an occulter (most planets: nothing in
   * this application ever eclipses them).
   *
   * @param occluderPositionWorld the occulting body's centre, in this body's world space
   * @param occluderRadiusWorld the occulting body's radius, in world units
   * @param sunDirectionWorld unit vector toward the Sun, in this body's world space
   * @param sunApparentRadiusRadians the Sun's angular radius as seen from this body, in radians
   */
  default void setOccluder(
      Vector3f occluderPositionWorld,
      float occluderRadiusWorld,
      Vector3f sunDirectionWorld,
      float sunApparentRadiusRadians) {}

  /**
   * Sets the colour of the Sun where this body is, for a craft lit through a planet's air. Default
   * implementation is a no-op, for bodies the Sun always lights white.
   *
   * @param colour that colour, 1 for white
   */
  default void setSunColour(Vector3f colour) {}

  /**
   * The light this body is under, as {@link #setOccluder} last gave it.
   *
   * @return that light, or empty for a body nothing may hide the Sun from
   */
  default Optional<Sunlight> sunlight() {
    return Optional.empty();
  }

  /**
   * Says whether a disc of this body's real apparent size is drawn where its icon is, for the icon
   * to step aside. Default implementation is a no-op, for views without an icon.
   *
   * @param drawn {@code true} from the frame the disc is drawn, {@code false} once it is not
   */
  default void setDiscDrawn(boolean drawn) {}

  /**
   * Draws this body's globe through its air, from this frame on, and says under which light it is
   * drawn: that of the sky around it.
   *
   * @param air the air, that of this body
   * @param eye where the globe is seen from, in world space
   * @return the light of the globe, or empty while there is no globe to be drawn — which is the
   *     default, for views without one
   */
  default Optional<Sunlight> wearAir(Air air, Vector3f eye) {
    return Optional.empty();
  }
}
