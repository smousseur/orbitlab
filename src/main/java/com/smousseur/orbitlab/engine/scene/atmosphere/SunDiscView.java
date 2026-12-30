package com.smousseur.orbitlab.engine.scene.atmosphere;

import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.scene.GlobeShape;
import com.smousseur.orbitlab.engine.scene.body.Sunlight;

/**
 * The Sun as it is seen from a globe without air: a white disc of its real apparent size, which the
 * globe hides, and the body that may pass in front of it.
 *
 * <p>Where there is air the sky draws the Sun itself, see {@link AirView}: it knows what the air
 * lets through of it. Both read the disc in {@code MatDefs/Fx/Sun.glsllib}.
 */
public final class SunDiscView {

  private final SkyTriangle disc;

  /**
   * Creates the disc, hidden until it is shown.
   *
   * @param nearRoot the root of the near view
   */
  public SunDiscView(Node nearRoot) {
    disc = new SkyTriangle(nearRoot, "SunDisc", AssetFactory.get().createSunDisc());
  }

  /**
   * Draws the Sun.
   *
   * @param globe the shape of the globe it is seen from
   * @param centre the centre of that globe, in world space
   * @param sunlight the light of the globe
   * @param sunSight unit vector toward the Sun from the eye
   */
  public void show(GlobeShape globe, Vector3f centre, Sunlight sunlight, Vector3f sunSight) {
    Material material = disc.material();
    material.setVector3("GlobeCentre", centre);
    material.setFloat("GlobeRadius", (float) globe.coverRadius());
    sunlight.shineOn(material);
    material.setVector3("SunSight", sunSight);
    disc.show();
  }

  /** Draws no Sun. */
  public void hide() {
    disc.hide();
  }

  /** Takes the disc out of the scene. */
  public void detach() {
    disc.detach();
  }
}
