package com.smousseur.orbitlab.ui.timeline.mission;

import com.jme3.input.MouseInput;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.event.CursorButtonEvent;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.CursorMotionEvent;
import com.simsilica.lemur.event.DefaultCursorListener;

/**
 * What the pointer does to the part of the flight shown: the wheel scales it around the pointer, a
 * drag with the right button moves it. The clock is left alone, which is what the left button is
 * for ({@link TrackPointer}).
 *
 * <p>The wheel answers over the whole window: Lemur hands a motion nobody consumed to what lies
 * behind, down to the root. The drag starts on the track, which Lemur then keeps informed wherever
 * the pointer goes, until the release.
 */
final class ViewGestures {

  /** How many times closer a notch of the wheel brings. */
  static final double NOTCH_FACTOR = 1.5;

  /** What GLFW's one notch is worth once jME has made it an integer; a trackpad sends less. */
  private static final double UNITS_PER_NOTCH = 120.0;

  /** What the gestures do. Positions are in the widget's local space, in pixels. */
  interface Target {
    /** Scales the view, keeping the date at {@code x} in its place. */
    void zoom(double factor, float x);

    /** Slides what the track shows by {@code pixels} to the right. */
    void slide(float pixels);
  }

  private final Spatial root;
  private final Target target;
  private boolean sliding;
  private float lastX;

  /**
   * @param root the widget root, which takes the wheel
   * @param track the panel that covers the track, which takes the drag
   * @param target what the gestures act on
   */
  ViewGestures(Spatial root, Spatial track, Target target) {
    this.root = root;
    this.target = target;
    CursorEventControl.addListenersToSpatial(root, new Wheel());
    CursorEventControl.addListenersToSpatial(track, new Slide());
  }

  /** Ends a drag whose release will not come, the window being taken off the screen. */
  void abandon() {
    sliding = false;
  }

  private final class Wheel extends DefaultCursorListener {

    @Override
    public void cursorMoved(CursorMotionEvent event, Spatial spatial, Spatial captured) {
      if (event.getScrollDelta() == 0) {
        return;
      }
      target.zoom(
          Math.pow(NOTCH_FACTOR, event.getScrollDelta() / UNITS_PER_NOTCH),
          event.getX() - root.getWorldTranslation().x);
      event.setConsumed();
    }

    /** Overridden to leave the buttons alone: the default would consume them. */
    @Override
    public void cursorButtonEvent(CursorButtonEvent event, Spatial spatial, Spatial captured) {
      // The window answers no button here.
    }
  }

  private final class Slide extends DefaultCursorListener {

    @Override
    public void cursorButtonEvent(CursorButtonEvent event, Spatial spatial, Spatial captured) {
      sliding = event.isPressed() && event.getButtonIndex() == MouseInput.BUTTON_RIGHT;
      lastX = event.getX();
    }

    @Override
    public void cursorMoved(CursorMotionEvent event, Spatial spatial, Spatial captured) {
      if (sliding) {
        target.slide(event.getX() - lastX);
        lastX = event.getX();
      }
    }
  }
}
