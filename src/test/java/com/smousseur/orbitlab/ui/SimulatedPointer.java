package com.smousseur.orbitlab.ui;

import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.event.MouseEventControl;
import java.util.ArrayList;
import java.util.List;

/**
 * The pointer of a test without a screen: it hands an element the events Lemur would, once it has
 * found the element under the mouse.
 *
 * <p>It cannot click a Lemur {@code Button}, which asks for the keyboard focus that {@link
 * HeadlessInterface} does not have.
 */
public final class SimulatedPointer {

  private static final MouseMotionEvent MOTION = new MouseMotionEvent(0, 0, 0, 0, 0, 0);

  private SimulatedPointer() {}

  public static void enter(Spatial element) {
    element.getControl(MouseEventControl.class).mouseEntered(MOTION, element, element);
  }

  public static void leave(Spatial element) {
    element.getControl(MouseEventControl.class).mouseExited(MOTION, element, element);
  }

  /** Presses and releases the left button; returns whether the element kept the click to itself. */
  public static boolean click(Spatial element) {
    boolean consumed = false;
    for (boolean pressed : new boolean[] {true, false}) {
      MouseButtonEvent event = new MouseButtonEvent(MouseInput.BUTTON_LEFT, pressed, 0, 0);
      element.getControl(MouseEventControl.class).mouseButtonEvent(event, element, element);
      consumed |= event.isConsumed();
    }
    return consumed;
  }

  /** The elements that answer the pointer, in the order they are drawn. */
  public static List<Spatial> targets(Node root) {
    List<Spatial> found = new ArrayList<>();
    root.breadthFirstTraversal(
        spatial -> {
          if (spatial.getControl(MouseEventControl.class) != null) {
            found.add(spatial);
          }
        });
    return found;
  }
}
