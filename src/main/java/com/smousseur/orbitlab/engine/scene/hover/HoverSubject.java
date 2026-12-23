package com.smousseur.orbitlab.engine.scene.hover;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import java.util.Objects;

/**
 * What the hover can designate: a body of the solar system, or an object of a mission — its rocket
 * or one of the pieces it has released.
 *
 * <p>There is one hover for the two of them, so that at most one object is lit at a time whatever
 * it is. Subjects are compared by value: each side builds its own as it needs one.
 */
public sealed interface HoverSubject {

  /**
   * A body of the solar system, designated by its icon or by its orbit.
   *
   * @param body the body
   */
  record Body(SolarSystemBody body) implements HoverSubject {
    public Body {
      Objects.requireNonNull(body, "body");
    }
  }

  /**
   * An object of a mission, designated by its icon or by its trace.
   *
   * @param object the object, addressed as the camera and the telemetry address it
   */
  record Craft(FollowedObject object) implements HoverSubject {
    public Craft {
      Objects.requireNonNull(object, "object");
    }
  }
}
