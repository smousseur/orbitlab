package com.smousseur.orbitlab.engine.scene.atmosphere;

import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.scene.body.Sunlight;

/**
 * The sky: the light of the air wherever nothing nearer is drawn, from the blue overhead on the
 * ground to the thin halo of the globe seen from afar. And the Sun in it, yellow where it shines
 * through much air and white over it.
 *
 * <p>The globe draws the air in front of itself: see {@link Air}.
 */
public final class AirView {

  private final SkyTriangle sky;

  /**
   * Creates the sky, hidden until it is shown.
   *
   * @param nearRoot the root of the near view
   */
  public AirView(Node nearRoot) {
    sky = new SkyTriangle(nearRoot, "AirSky", AssetFactory.get().createAirSky());
  }

  /**
   * Draws the sky of a planet.
   *
   * @param air its air
   * @param centre its centre, in world space
   * @param sunlight the light its globe is drawn under
   * @param eye where it is seen from, in world space
   * @param sunSight unit vector toward the Sun from there
   */
  public void show(Air air, Vector3f centre, Sunlight sunlight, Vector3f eye, Vector3f sunSight) {
    Material material = sky.material();
    air.wear(material, centre, sunlight, eye);
    sunlight.shineOn(material);
    material.setVector3("SunSight", sunSight);
    sky.show();
  }

  /** Draws no sky. */
  public void hide() {
    sky.hide();
  }

  /** Takes the sky out of the scene. */
  public void detach() {
    sky.detach();
  }
}
