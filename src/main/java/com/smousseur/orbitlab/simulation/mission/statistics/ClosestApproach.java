package com.smousseur.orbitlab.simulation.mission.statistics;

import com.smousseur.orbitlab.core.SolarSystemBody;
import java.util.Objects;

/**
 * The lowest point a flight reached above a body other than the one it left.
 *
 * @param body that body
 * @param seconds when it is reached, counted from lift-off (s)
 * @param altitude how high above its surface (m)
 */
public record ClosestApproach(SolarSystemBody body, double seconds, double altitude) {

  public ClosestApproach {
    Objects.requireNonNull(body, "body");
  }
}
