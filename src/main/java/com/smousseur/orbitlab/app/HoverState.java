package com.smousseur.orbitlab.app;

import com.smousseur.orbitlab.engine.scene.hover.HoverSubject;
import com.smousseur.orbitlab.engine.scene.hover.HoverTarget;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * What the cursor hovers, shared between the listeners that observe it and the state that resolves
 * it. Render thread only.
 *
 * <p>It holds two kinds of facts. The raw ones are written by Lemur listeners as the cursor enters
 * and leaves things: the planet or the mission object whose icon is under the cursor, and whether
 * the scene sensor is. The result is written once a frame by the hover state: what is designated
 * with its handle, and whether the hover is frozen because the camera is turning or flying. The
 * scene sensor reads both to answer a click on an orbit.
 */
public final class HoverState {

  private HoverSubject iconUnderCursor;
  private boolean sceneUnderCursor;
  private HoverTarget target;
  private boolean frozen;

  /**
   * Records that the cursor entered an icon.
   *
   * @param subject the body or the mission object the icon stands for
   */
  public void iconEntered(HoverSubject subject) {
    iconUnderCursor = subject;
  }

  /**
   * Records that the cursor left an icon. An exit from another icon than the one recorded changes
   * nothing, whichever order Lemur reports the two in.
   *
   * @param subject the body or the mission object the icon stands for
   */
  public void iconExited(HoverSubject subject) {
    if (subject.equals(iconUnderCursor)) {
      iconUnderCursor = null;
    }
  }

  /**
   * @return the subject whose icon is under the cursor, or empty
   */
  public Optional<HoverSubject> iconUnderCursor() {
    return Optional.ofNullable(iconUnderCursor);
  }

  /**
   * Records whether the scene sensor is under the cursor — that is, whether nothing in front of the
   * scene took the cursor.
   *
   * @param underCursor whether the scene is under the cursor
   */
  public void setSceneUnderCursor(boolean underCursor) {
    sceneUnderCursor = underCursor;
  }

  /**
   * @return whether the scene is under the cursor
   */
  public boolean isSceneUnderCursor() {
    return sceneUnderCursor;
  }

  /**
   * Records the result of this frame's resolution.
   *
   * @param target the designated subject and its handle, or {@code null} when none is
   * @param frozen whether the hover is frozen
   */
  public void update(HoverTarget target, boolean frozen) {
    this.target = target;
    this.frozen = frozen;
  }

  /**
   * @return the designated subject and its handle, or empty
   */
  public Optional<HoverTarget> target() {
    return Optional.ofNullable(target);
  }

  /**
   * Answers a left press on the scene: when what is lit was designated by its orbit, and the hover
   * is not frozen, flies to it. What is designated by its icon is the icon's to answer, and the
   * sensor does not even receive that press.
   *
   * @param flyTo the flight request, given the designated subject
   */
  public void routeScenePress(Consumer<HoverSubject> flyTo) {
    if (!frozen && target != null && target.handle() == HoverTarget.Handle.ORBIT) {
      flyTo.accept(target.subject());
    }
  }
}
