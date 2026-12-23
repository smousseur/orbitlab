package com.smousseur.orbitlab.engine.scene.hover;

import java.util.Objects;

/**
 * What the hover designates, and the handle it was designated by.
 *
 * <p>It lights up the same way whichever the handle; the handle only decides who answers a click —
 * the icon answers its own, the scene sensor answers one on an orbit.
 *
 * @param subject the designated body or mission object
 * @param handle what the cursor is on
 */
public record HoverTarget(HoverSubject subject, Handle handle) {

  public HoverTarget {
    Objects.requireNonNull(subject, "subject");
    Objects.requireNonNull(handle, "handle");
  }

  /** What the cursor designates a subject by. */
  public enum Handle {
    /** Its own icon. */
    ICON,
    /** A body's orbit ribbon, within the detection band. */
    ORBIT
  }
}
