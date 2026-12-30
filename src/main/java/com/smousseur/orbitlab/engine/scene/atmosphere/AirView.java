package com.smousseur.orbitlab.engine.scene.atmosphere;

import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.scene.body.Sunlight;

/**
 * The sky: the light of the air wherever nothing nearer is drawn, from the blue overhead on the
 * ground to the thin halo of the globe seen from afar.
 *
 * <p>It is one triangle over the whole near view, drawn once the globe and the rocket are, on the
 * pixels they leave, and laid over the stars and the orbits of the views behind. The globe draws
 * the air in front of itself: see {@link Air}.
 */
public final class AirView {

  private final Geometry sky;

  /**
   * Creates the sky, hidden until it is shown.
   *
   * @param nearRoot the root of the near view
   */
  public AirView(Node nearRoot) {
    Mesh triangle = new Mesh();
    triangle.setBuffer(
        VertexBuffer.Type.Position, 3, new float[] {-1f, -1f, 0f, 3f, -1f, 0f, -1f, 3f, 0f});
    triangle.updateBound();
    sky = new Geometry("AirSky", triangle);
    sky.setMaterial(AssetFactory.get().createAirSky());
    sky.setQueueBucket(RenderQueue.Bucket.Sky);
    hide();
    nearRoot.attachChild(sky);
  }

  /**
   * Draws the sky of a planet.
   *
   * @param air its air
   * @param centre its centre, in world space
   * @param sunlight the light its globe is drawn under
   * @param eye where it is seen from, in world space
   */
  public void show(Air air, Vector3f centre, Sunlight sunlight, Vector3f eye) {
    Material material = sky.getMaterial();
    air.wear(material, centre, sunlight, eye);
    sunlight.shineOn(material);
    // Never culled: its corners are those of the picture, not places of the scene.
    sky.setCullHint(Spatial.CullHint.Never);
  }

  /** Draws no sky. */
  public void hide() {
    sky.setCullHint(Spatial.CullHint.Always);
  }

  /** Takes the sky out of the scene. */
  public void detach() {
    sky.removeFromParent();
  }
}
