package com.smousseur.orbitlab.engine.scene.body;

import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import java.util.Objects;

/**
 * The light of the Sun on a body, and what may hide it: what {@code MatDefs/Light/Eclipse.glsllib}
 * is told, in world space.
 *
 * @param occluderPosition the centre of the body that may hide the Sun
 * @param occluderRadius its radius, in world units
 * @param direction unit vector toward the Sun
 * @param apparentRadius the Sun's angular radius, in radians
 */
public record Sunlight(
    Vector3f occluderPosition, float occluderRadius, Vector3f direction, float apparentRadius) {

  private static final String OCCLUDER_POSITION = "OccluderPosition";

  public Sunlight {
    Objects.requireNonNull(occluderPosition, "occluderPosition");
    Objects.requireNonNull(direction, "direction");
  }

  /**
   * The light on a body that nothing comes between the Sun and.
   *
   * @param direction unit vector toward the Sun
   * @param apparentRadius the Sun's angular radius, in radians
   * @return that light
   */
  public static Sunlight unhidden(Vector3f direction, float apparentRadius) {
    return new Sunlight(new Vector3f(), 0f, direction, apparentRadius);
  }

  /**
   * Whether a material tests for eclipses. Not all that hangs on a globe does: the calibration grid
   * is laid on it with a material of its own.
   *
   * @param material the material
   * @return {@code true} when {@link #shineOn} can be called on it
   */
  public static boolean fits(Material material) {
    return material.getMaterialDef().getMaterialParam(OCCLUDER_POSITION) != null;
  }

  /**
   * Lights a material that tests for eclipses.
   *
   * @param material a material that {@link #fits}
   */
  public void shineOn(Material material) {
    material.setVector3(OCCLUDER_POSITION, occluderPosition);
    material.setFloat("OccluderRadius", occluderRadius);
    material.setVector3("SunDirection", direction);
    material.setFloat("SunApparentRadius", apparentRadius);
  }
}
