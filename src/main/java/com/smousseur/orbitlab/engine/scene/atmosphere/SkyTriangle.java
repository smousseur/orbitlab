package com.smousseur.orbitlab.engine.scene.atmosphere;

import com.jme3.material.Material;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;

/**
 * One triangle over the whole near view, drawn once the globe and the rocket are, on the pixels
 * they leave, and laid over the stars and the orbits of the views behind.
 */
final class SkyTriangle {

  private final Geometry triangle;

  /**
   * Creates the triangle, hidden until it is shown.
   *
   * @param nearRoot the root of the near view
   * @param name its name in the scene
   * @param material what it is drawn with, whose vertex shader is {@code MatDefs/Fx/AirSky.vert}
   */
  SkyTriangle(Node nearRoot, String name, Material material) {
    Mesh mesh = new Mesh();
    mesh.setBuffer(
        VertexBuffer.Type.Position, 3, new float[] {-1f, -1f, 0f, 3f, -1f, 0f, -1f, 3f, 0f});
    mesh.updateBound();
    triangle = new Geometry(name, mesh);
    triangle.setMaterial(material);
    triangle.setQueueBucket(RenderQueue.Bucket.Sky);
    hide();
    nearRoot.attachChild(triangle);
  }

  Material material() {
    return triangle.getMaterial();
  }

  /** Never culled while it is shown: its corners are those of the picture, not places. */
  void show() {
    triangle.setCullHint(Spatial.CullHint.Never);
  }

  void hide() {
    triangle.setCullHint(Spatial.CullHint.Always);
  }

  void detach() {
    triangle.removeFromParent();
  }
}
