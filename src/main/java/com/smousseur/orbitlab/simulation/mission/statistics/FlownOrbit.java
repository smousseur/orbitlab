package com.smousseur.orbitlab.simulation.mission.statistics;

import com.smousseur.orbitlab.core.SolarSystemBody;
import java.util.Objects;

/**
 * The orbit a flight was left on, as it was flown: the altitudes met over the first full revolution
 * after its last burn, those of a disposal aside.
 *
 * <p>The first one and not the last, because what the orbit becomes is no longer the work of the
 * launcher: the air takes one at 200 km down by 8 km over the three days a mission is displayed
 * for.
 *
 * <p>Read off the samples and not off orbital elements, because the elements of a low orbit do not
 * describe where the vehicle flies: on a circular orbit at 550 km, the flattening of the Earth
 * makes them read 550 by 568 km while the altitude stays within a kilometre.
 *
 * <p>Two altitudes are given, and they answer two questions. The <b>height</b> is counted from the
 * equatorial radius: it is the one a target altitude is stated in, and it stays flat on a circular
 * orbit. The <b>altitude</b> is counted from the ground below, which on an inclined orbit moves by
 * up to 21 km, since the poles lie that much closer to the centre than the equator does.
 *
 * @param body the body it is flown around
 * @param startSeconds when the revolution starts, counted from lift-off (s)
 * @param seconds how long it lasts (s)
 * @param lowestHeight the lowest height above the equatorial radius (m)
 * @param highestHeight the highest one (m)
 * @param lowestAltitude the lowest altitude above the ground (m)
 * @param highestAltitude the highest one (m)
 */
public record FlownOrbit(
    SolarSystemBody body,
    double startSeconds,
    double seconds,
    double lowestHeight,
    double highestHeight,
    double lowestAltitude,
    double highestAltitude) {

  public FlownOrbit {
    Objects.requireNonNull(body, "body");
  }
}
