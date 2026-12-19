package com.smousseur.orbitlab.ui.component;

import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.MouseEventControl;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * What the pointer does to an element that does not paint itself: a row, an icon, a card, a tab.
 *
 * <p>It knows whether the pointer is on the element and whether the element can be used, and tells
 * the painter it was given which of the three states to draw. The painter adds what it alone knows,
 * such as the chosen row of a list, and {@link #repaint()} calls it again when that changes: the
 * look always follows from the two, never from the last event received.
 */
public final class Hover {

  /** How an element stands to the pointer. */
  public enum State {
    REST,
    HOVERED,
    DISABLED
  }

  private final Consumer<State> painter;
  private boolean hovered;
  private boolean enabled = true;

  private Hover(Consumer<State> painter) {
    this.painter = Objects.requireNonNull(painter, "painter");
  }

  /**
   * Follows the pointer over an element that does not answer a click, or answers it by a listener
   * of its own: the click is left to whoever else listens.
   *
   * @param element the element the pointer is looked for on
   * @param painter draws a state; called at once, before this method returns
   */
  public static Hover on(Spatial element, Consumer<State> painter) {
    Hover hover = new Hover(painter);
    MouseEventControl.addListenersToSpatial(element, hover.new Listener());
    hover.repaint();
    return hover;
  }

  /**
   * Follows the pointer over an element that answers a click, and keeps that click to itself.
   *
   * @param element the element the pointer is looked for on
   * @param painter draws a state; called at once, before this method returns
   * @param onClick run by a click, unless the element is disabled
   */
  public static Hover on(Spatial element, Consumer<State> painter, Runnable onClick) {
    Objects.requireNonNull(onClick, "onClick");
    Hover hover = on(element, painter);
    MouseEventControl.addListenersToSpatial(
        element,
        new DefaultMouseListener() {
          @Override
          public void click(MouseButtonEvent event, Spatial target, Spatial capture) {
            if (hover.enabled) {
              onClick.run();
            }
          }
        });
    return hover;
  }

  /**
   * Draws an element that can never be used, and leaves the pointer to what it lies on.
   *
   * <p>An element that is only disabled for now still takes the pointer, and its clicks: Lemur
   * hands them to the first listener it meets. This one listens to nothing, so that a window can be
   * dragged by it.
   *
   * @param painter draws the disabled state; called at once, before this method returns
   */
  public static Hover inert(Consumer<State> painter) {
    Hover hover = new Hover(painter);
    hover.setEnabled(false);
    return hover;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
    repaint();
  }

  /** Draws the element again in its current state. */
  public void repaint() {
    painter.accept(state());
  }

  private State state() {
    if (!enabled) {
      return State.DISABLED;
    }
    return hovered ? State.HOVERED : State.REST;
  }

  private final class Listener extends DefaultMouseListener {

    @Override
    public void mouseEntered(MouseMotionEvent event, Spatial target, Spatial capture) {
      hovered = true;
      repaint();
    }

    @Override
    public void mouseExited(MouseMotionEvent event, Spatial target, Spatial capture) {
      hovered = false;
      repaint();
    }

    /** Leaves the event alone: the default implementation consumes every button. */
    @Override
    public void mouseButtonEvent(MouseButtonEvent event, Spatial target, Spatial capture) {}
  }
}
