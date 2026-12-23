package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.jme3.input.MouseInput;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Quad;
import com.simsilica.lemur.core.GuiComponent;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.CursorButtonEvent;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.CursorMotionEvent;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.WindowPlaces;
import com.smousseur.orbitlab.app.WindowPlaces.Place;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The area a window draws on, and the drag its mark gives it, read from bare nodes and quads: the
 * world bound is kept up to date by {@code updateGeometricState}, which needs no display.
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

  private static final float HEADER = 36f;

  private final ViewPort viewPort = new ViewPort("gui", new Camera(1280, 720));
  private final WindowPlaces places = new WindowPlaces();

  /** A marked 300x200 root, the way a widget leaves it. */
  private Node marked(float left, float top) {
    Node root = window(left, top);
    GuiControl control = new GuiControl(new GuiComponent[0]);
    control.setPreferredSize(new Vector3f(300f, 200f, 0f));
    root.addControl(control);
    root.setQueueBucket(RenderQueue.Bucket.Gui);
    HudWindowRoot.mark(root, "window", HEADER, places);
    return root;
  }

  private void press(Node root, boolean pressed, float x, float y) {
    root.getControl(CursorEventControl.class)
        .cursorButtonEvent(
            new CursorButtonEvent(MouseInput.BUTTON_LEFT, pressed, viewPort, root, x, y, null),
            root,
            root);
  }

  private void move(Node root, float x, float y) {
    root.getControl(CursorEventControl.class)
        .cursorMoved(new CursorMotionEvent(viewPort, root, x, y, 0, 0, null), root, root);
  }

  @Test
  void aMarkedRootIsDraggedByAPressOnItself() {
    Node root = marked(50f, 600f);

    press(root, true, 200f, 450f);
    move(root, 260f, 420f);
    press(root, false, 260f, 420f);
    move(root, 400f, 300f);

    assertEquals(110f, root.getLocalTranslation().x, EPS);
    assertEquals(570f, root.getLocalTranslation().y, EPS);
  }

  @Test
  void theDragStopsWithItsHeaderOnScreen() {
    Node root = marked(50f, 600f);

    press(root, true, 200f, 450f);
    move(root, 200f, -400f);

    assertEquals(HEADER, root.getLocalTranslation().y, EPS);
  }

  @Test
  void aDragIsKeptWithinTheBounds() {
    Node root = marked(50f, 600f);

    press(root, true, 200f, 450f);
    move(root, 260f, -400f);

    assertEquals(Map.of("window", new Place(110f, HEADER)), places.all());
  }

  /** Lemur can tell again where the pointer is while it does not move. */
  @Test
  void aPressThatDoesNotMoveTheWindowKeepsNothing() {
    Node root = marked(50f, 600f);

    press(root, true, 200f, 450f);
    move(root, 200f, 450f);
    press(root, false, 200f, 450f);

    assertEquals(Map.of(), places.all());
  }

  @Test
  void aWindowIsPutWhereTheUserLeftItAtTheDepthItHas() {
    Node root = marked(0f, 0f);
    HudWindowRoot.setDepth(root, 60f);
    places.keep("window", 700f, 500f);

    HudWindowRoot.place(root, places, new Vector2f(50f, 600f), 1280, 720);

    assertEquals(new Vector3f(700f, 500f, 60f), root.getLocalTranslation());
  }

  @Test
  void aWindowNeverMovedIsPutWhereItFirstOpens() {
    Node root = marked(0f, 0f);
    HudWindowRoot.setDepth(root, 60f);

    HudWindowRoot.place(root, places, new Vector2f(50f, 600f), 1280, 720);

    assertEquals(new Vector3f(50f, 600f, 60f), root.getLocalTranslation());
    assertEquals(Map.of(), places.all());
  }

  /** On a screen too small for it, the first drag would otherwise make it jump from the cursor. */
  @Test
  void aWindowThatFirstOpensOutOfBoundsIsBroughtBackToo() {
    Node root = marked(0f, 0f);

    HudWindowRoot.place(root, places, new Vector2f(50f, 900f), 1280, 720);

    assertEquals(684f, root.getLocalTranslation().y, EPS);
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
