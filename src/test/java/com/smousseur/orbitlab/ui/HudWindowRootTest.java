package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Quad;
import com.smousseur.orbitlab.app.ScreenRect;
import org.junit.jupiter.api.Test;

/**
 * The area a window draws on, read from bare nodes and quads: the world bound is kept up to date by
 * {@code updateGeometricState}, which needs no display.
 */
class HudWindowRootTest {

  private static final float EPS = 1e-4f;

  /** A root with two quads under it: 300x200 hanging from the root, and 100x50 to its right. */
  private static Node window(float left, float top) {
    Node root = new Node("window");
    Geometry body = new Geometry("body", new Quad(300f, 200f));
    body.setLocalTranslation(0f, -200f, 0f);
    root.attachChild(body);
    Geometry tab = new Geometry("tab", new Quad(100f, 50f));
    tab.setLocalTranslation(300f, -50f, 0f);
    root.attachChild(tab);
    root.setLocalTranslation(left, top, 0f);
    root.updateGeometricState();
    return root;
  }

  private static void assertRect(
      float left, float bottom, float right, float top, ScreenRect actual) {
    assertEquals(left, actual.left(), EPS, "left");
    assertEquals(bottom, actual.bottom(), EPS, "bottom");
    assertEquals(right, actual.right(), EPS, "right");
    assertEquals(top, actual.top(), EPS, "top");
  }

  @Test
  void coversWhatTheChildrenDrawAtTheRootsPosition() {
    Node root = window(50f, 600f);

    assertRect(50f, 400f, 450f, 600f, HudWindowRoot.drawnArea(root));
  }

  @Test
  void followsTheRootWhenItMoves() {
    Node root = window(50f, 600f);

    root.setLocalTranslation(120f, 340f, 20f);
    root.updateGeometricState();

    assertRect(120f, 140f, 520f, 340f, HudWindowRoot.drawnArea(root));
  }

  @Test
  void hasNoAreaWhenTheRootDrawsNothing() {
    Node root = new Node("window");
    root.setLocalTranslation(50f, 600f, 0f);
    root.updateGeometricState();

    ScreenRect area = HudWindowRoot.drawnArea(root);

    assertEquals(area.left(), area.right(), EPS, "width");
    assertEquals(area.bottom(), area.top(), EPS, "height");
    assertFalse(area.intersects(new ScreenRect(0f, 0f, 1280f, 720f)));
  }
}
