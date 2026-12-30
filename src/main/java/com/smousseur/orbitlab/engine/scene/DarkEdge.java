package com.smousseur.orbitlab.engine.scene;

import com.jme3.math.ColorRGBA;

/**
 * The thin dark edge of what is drawn over the scene in light colours: the traces of the missions
 * and their markers, the names of the icons and their rings. The sky of the Earth by day is as
 * bright as they are, and nothing else tells them from it; over the black of space the edge does
 * not show.
 */
public final class DarkEdge {

  /** How far the edge of a trace or of a marker goes beyond it, in screen pixels. */
  public static final float TRACE_PX = 1.25f;

  private static final float OPACITY = 0.85f;

  private DarkEdge() {}

  /**
   * The colour of the edge, the one of the windows and of the band behind the menus.
   *
   * @param opacity the opacity of what the edge is drawn around, in {@code [0,1]}
   * @return a colour of the caller's own, a little less opaque than what it is drawn around
   */
  public static ColorRGBA color(float opacity) {
    return new ColorRGBA().setAsSrgb(0x0d / 255f, 0x1d / 255f, 0x30 / 255f, OPACITY * opacity);
  }
}
