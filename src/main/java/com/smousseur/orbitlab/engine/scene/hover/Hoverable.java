package com.smousseur.orbitlab.engine.scene.hover;

import com.jme3.scene.Geometry;

/**
 * An object of a mission as the hover sees it: what it is, the trace the cursor may find it by, and
 * how it has to look.
 *
 * <p>The hover runs once the missions have been placed for the frame, and an icon is placed from
 * its size: the look is therefore kept by the object and shown the next time it is placed, on its
 * icon and its trace together, never at once, or the icon would jump by half its growth.
 */
public interface Hoverable {

  /**
   * @return what the hover knows this object as
   */
  HoverSubject subject();

  /**
   * @return the ribbon of its trace, in the near view, culled while it is not drawn
   */
  Geometry trace();

  /**
   * Sets how this object looks under the hover, shown from its next placement on.
   *
   * @param intensity how strongly it is hovered, 0 at rest and 1 fully lit
   * @param iconDim the opacity factor of its icon while something else is lit, 1 when not dimmed
   * @param traceDim the opacity factor of its trace, 1 when not dimmed
   */
  void setHoverLook(float intensity, float iconDim, float traceDim);
}
