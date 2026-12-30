package com.smousseur.orbitlab.engine.scene.body.lod;

import com.jme3.collision.Collidable;
import com.jme3.collision.CollisionResults;
import com.jme3.font.BitmapText;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.control.AbstractControl;
import com.jme3.scene.mesh.IndexBuffer;
import com.simsilica.lemur.Container;
import com.smousseur.orbitlab.engine.scene.DarkEdge;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * The dark edge of an icon, a pixel around its name and its ring.
 *
 * <p>Each of the two is drawn again behind itself, dark, a pixel aside in the eight directions. The
 * eight copies are one mesh, so the edge of an icon is two objects to draw, whatever the length of
 * its name.
 *
 * <p>The copies are taken from what Lemur has laid out, hence a control: added to the icon after
 * Lemur's own, it runs once the layout of the frame is known. They are only taken again when told
 * that what they were taken from has changed, see {@link #redraw}.
 */
final class IconEdge extends AbstractControl {

  /** The name of the edge and what those of its two parts start with. */
  static final String NAME = "icon-edge";

  /** Behind the names and the rings of all the icons, which share one depth. */
  private static final float BEHIND = -1f;

  /** The corners are further than a pixel away: as dark as the sides, they would look thicker. */
  private static final float CORNER_OPACITY = 0.65f;

  private final Container icon;
  private final Node edge =
      new Node(NAME) {
        /** Never hit, so the icon answers the pointer where it is drawn and no further. */
        @Override
        public int collideWith(Collidable other, CollisionResults results) {
          return 0;
        }
      };
  private float opacity = 1f;
  private boolean stale = true;

  private IconEdge(Container icon) {
    this.icon = icon;
  }

  /**
   * Draws the edge of an icon.
   *
   * @param icon the icon, which holds nothing but its name and its ring
   * @return the edge, which goes wherever the icon goes
   */
  static IconEdge around(Container icon) {
    IconEdge around = new IconEdge(icon);
    around.edge.setLocalTranslation(0f, 0f, BEHIND);
    icon.attachChild(around.edge);
    icon.addControl(around);
    return around;
  }

  /** The name or the ring has changed: the edge is drawn anew with the next layout. */
  void redraw() {
    stale = true;
  }

  /**
   * @param opacity the opacity of the name and the ring, in {@code [0,1]}
   */
  void setOpacity(float opacity) {
    this.opacity = opacity;
    edge.getChildren()
        .forEach(
            part -> ((Geometry) part).getMaterial().setColor("Color", DarkEdge.color(opacity)));
  }

  @Override
  protected void controlUpdate(float tpf) {
    if (stale) {
      stale = false;
      draw();
    }
  }

  private void draw() {
    edge.detachAllChildren();
    // A text only builds its letters in its own update, which comes after this one.
    icon.descendantMatches(BitmapText.class).forEach(text -> text.updateLogicalState(0f));
    List<Geometry> parts = new ArrayList<>();
    icon.depthFirstTraversal(
        spatial -> {
          if (spatial instanceof Geometry part && part.getTriangleCount() > 0) {
            parts.add(part);
          }
        });
    parts.forEach(part -> edge.attachChild(edgeOf(part)));
  }

  private Geometry edgeOf(Geometry part) {
    Material material = part.getMaterial().clone();
    material.setBoolean("VertexColor", true);
    material.setColor("Color", DarkEdge.color(opacity));
    Geometry around = new Geometry(NAME + "-" + part.getName(), copiesAround(part.getMesh()));
    around.setMaterial(material);
    around.setLocalTranslation(icon.worldToLocal(part.getWorldTranslation(), new Vector3f()));
    return around;
  }

  private static Mesh copiesAround(Mesh drawn) {
    FloatBuffer places = drawn.getFloatBuffer(Type.Position);
    FloatBuffer texels = drawn.getFloatBuffer(Type.TexCoord);
    IndexBuffer corners = drawn.getIndexBuffer();
    int vertices = drawn.getVertexCount();
    float[] positions = new float[8 * vertices * 3];
    float[] texCoords = new float[8 * vertices * 2];
    float[] colors = new float[8 * vertices * 4];
    int[] indices = new int[8 * corners.size()];

    int copy = 0;
    for (int right = -1; right <= 1; right++) {
      for (int up = -1; up <= 1; up++) {
        if (right == 0 && up == 0) {
          continue;
        }
        float dark = right != 0 && up != 0 ? CORNER_OPACITY : 1f;
        for (int i = 0; i < vertices; i++) {
          int to = copy * vertices + i;
          positions[to * 3] = places.get(i * 3) + right;
          positions[to * 3 + 1] = places.get(i * 3 + 1) + up;
          positions[to * 3 + 2] = places.get(i * 3 + 2);
          texCoords[to * 2] = texels.get(i * 2);
          texCoords[to * 2 + 1] = texels.get(i * 2 + 1);
          colors[to * 4] = 1f;
          colors[to * 4 + 1] = 1f;
          colors[to * 4 + 2] = 1f;
          colors[to * 4 + 3] = dark;
        }
        for (int i = 0; i < corners.size(); i++) {
          indices[copy * corners.size() + i] = copy * vertices + corners.get(i);
        }
        copy++;
      }
    }

    Mesh copies = new Mesh();
    copies.setBuffer(Type.Position, 3, positions);
    copies.setBuffer(Type.TexCoord, 2, texCoords);
    copies.setBuffer(Type.Color, 4, colors);
    copies.setBuffer(Type.Index, 3, indices);
    copies.updateBound();
    return copies;
  }

  @Override
  protected void controlRender(RenderManager renderManager, ViewPort viewPort) {
    // Nothing: the edge is drawn as part of the scene.
  }
}
