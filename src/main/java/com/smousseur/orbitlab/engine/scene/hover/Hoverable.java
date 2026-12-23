package com.smousseur.orbitlab.engine.scene.hover;

/**
 * An object of a mission as the hover sees it: what it is, and how lit it has to look.
 *
 * <p>The hover runs once the missions have been placed for the frame, and an icon is placed from
 * its size: the intensity is therefore kept by the object and shown the next time it is placed,
 * never at once, or the icon would jump by half its growth.
 */
public interface Hoverable {

  /**
   * @return what the hover knows this object as
   */
  HoverSubject subject();

  /**
   * Sets how strongly this object is hovered, shown from its next placement on.
   *
   * @param intensity the hover intensity, 0 at rest and 1 fully lit
   */
  void setHoverIntensity(float intensity);
}
