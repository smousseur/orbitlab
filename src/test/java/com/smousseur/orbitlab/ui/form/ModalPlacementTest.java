package com.smousseur.orbitlab.ui.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Node;
import com.simsilica.lemur.core.GuiComponent;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.CursorButtonEvent;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.CursorMotionEvent;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.timeline.TimelineWidget;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Where a modal stands, frame after frame, and what a press on its bare surface does. Read from a
 * bare node carrying a {@link GuiControl}: no display is needed.
 */
class ModalPlacementTest {

  private static final float EPS = 1e-4f;

  /** The mission wizard's dimensions, the largest modal there is. */
  private static final float WIDTH = 880f;

  private static final float HEIGHT = 680f;
  private static final float HEADER = 36f;

  private static final int SCREEN_WIDTH = 1280;
  private static final int SCREEN_HEIGHT = 720;

  private final ViewPort viewPort = new ViewPort("gui", new Camera(SCREEN_WIDTH, SCREEN_HEIGHT));
  private final Node root = modalRoot();
  private final ModalPlacement placement = new ModalPlacement(root, HEADER);

  private static Node modalRoot() {
    Node root = new Node("modal");
    GuiControl control = new GuiControl(new GuiComponent[0]);
    root.addControl(control);
    control.setPreferredSize(new Vector3f(WIDTH, HEIGHT, 0f));
    root.setQueueBucket(RenderQueue.Bucket.Gui);
    return root;
  }

  private void frame() {
    placement.update(SCREEN_WIDTH, SCREEN_HEIGHT);
  }

  private void press(boolean pressed, float x, float y) {
    root.getControl(CursorEventControl.class)
        .cursorButtonEvent(
            new CursorButtonEvent(MouseInput.BUTTON_LEFT, pressed, viewPort, root, x, y, null),
            root,
            root);
  }

  private void move(float x, float y) {
    root.getControl(CursorEventControl.class)
        .cursorMoved(new CursorMotionEvent(viewPort, root, x, y, 0, 0, null), root, root);
  }

  private void assertAt(float x, float y) {
    assertEquals(x, root.getLocalTranslation().x, EPS, "x");
    assertEquals(y, root.getLocalTranslation().y, EPS, "y");
    assertEquals(UiLayers.MODAL, root.getLocalTranslation().z, EPS, "depth");
  }

  @Test
  void opensAtTheCentreInFrontOfItsBackdrop() {
    frame();

    assertAt(200f, 700f);
  }

  @Test
  void staysWhereItWasDraggedOnTheFollowingFrames() {
    frame();
    press(true, 640f, 690f);
    move(700f, 600f);
    press(false, 700f, 600f);

    frame();
    frame();

    assertAt(260f, 610f);
  }

  @Test
  void isCentredAgainWhenTheScreenChangesSize() {
    frame();
    press(true, 640f, 690f);
    move(700f, 600f);
    press(false, 700f, 600f);

    placement.update(1920, 1080);

    assertAt(520f, 880f);
  }

  @Test
  void keepsItsHeaderAboveTheTimeCapsule() {
    frame();

    press(true, 640f, 690f);
    move(640f, -2000f);

    assertAt(200f, TimelineWidget.CAPSULE_TOP_PX + HEADER);
  }

  /** A free window is raised and dragged with ALT by the input relay; a modal must not be. */
  @Test
  void isNotAFreeWindow() {
    assertTrue(HudWindowRoot.containing(root).isEmpty());
  }

  /** Nothing behind the modal may hear a button pressed on its surface, its backdrop included. */
  @ParameterizedTest
  @ValueSource(ints = {MouseInput.BUTTON_LEFT, MouseInput.BUTTON_RIGHT, MouseInput.BUTTON_MIDDLE})
  void swallowsEveryButtonPressedOnItsSurface(int button) {
    MouseButtonEvent event = new MouseButtonEvent(button, true, 640, 690);

    root.getControl(MouseEventControl.class).mouseButtonEvent(event, root, null);

    assertTrue(event.isConsumed());
  }
}
