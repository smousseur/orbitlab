package com.smousseur.orbitlab.states.mission;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.scene.DarkEdge;

/**
 * The dark edge of a mission's trace: a wider ribbon under it, on the same mesh.
 *
 * <p>It is a ribbon of its own, and not a border the trace would draw around itself, for the traces
 * that turn many times about their body: their turns lie side by side, a pixel apart, and the
 * border of each would hide the one before it. Drawn first, the whole edge is under the whole
 * trace.
 *
 * <p>The transparent bucket is sorted by the distance to the centre of what it holds, and keeps the
 * order of the scene between equals. On the mesh of the trace and in its place, the edge is always
 * at its distance: being attached before it is what has it drawn before it.
 */
final class TraceEdge {

  private final Geometry trace;
  private final Geometry edge;

  /**
   * Attaches the edge of a trace, which is not attached yet itself.
   *
   * @param parent the node the trace is about to be attached to
   * @param id the owning object's id, for the geometry name
   * @param trace the trace's ribbon
   */
  TraceEdge(Node parent, String id, Geometry trace) {
    this.trace = trace;
    edge = new Geometry("MissionTraceEdge-" + id, trace.getMesh());
    edge.setMaterial(AssetFactory.get().createRibbon(DarkEdge.color(1f), widthPx(), false));
    edge.setQueueBucket(Bucket.Transparent);
    parent.attachChild(edge);
  }

  /** Puts the edge where the trace is, once its mesh has been written for this frame. */
  void follow() {
    edge.setLocalTranslation(trace.getLocalTranslation());
  }

  /** Gives the edge the width and the opacity the trace now has. */
  void matchLook() {
    Material material = edge.getMaterial();
    material.setFloat("WidthPx", widthPx());
    material.setColor(
        "Color", DarkEdge.color(trace.getMaterial().<ColorRGBA>getParamValue("Color").a));
  }

  private float widthPx() {
    return trace.getMaterial().<Float>getParamValue("WidthPx") + 2f * DarkEdge.TRACE_PX;
  }

  Geometry geometry() {
    return edge;
  }

  void setVisible(boolean visible) {
    edge.setCullHint(visible ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
  }

  void cleanup() {
    edge.removeFromParent();
  }
}
