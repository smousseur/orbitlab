package com.smousseur.orbitlab.simulation.mission.ephemeris;

import java.util.stream.DoubleStream;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.orekit.time.AbsoluteDate;

/** A made-up trajectory, for the tests that only need a mission to have one. */
public final class SyntheticFlight {

  private SyntheticFlight() {}

  public static MissionEphemeris overOneMinute() {
    return new MissionEphemeris(DoubleStream.of(0, 60).mapToObj(SyntheticFlight::point).toList());
  }

  private static MissionEphemerisPoint point(double seconds) {
    return new MissionEphemerisPoint(
        AbsoluteDate.J2000_EPOCH.shiftedBy(seconds),
        new Vector3D(6_778_137.0, 7_600.0 * seconds, 0.0),
        new Vector3D(0.0, 7_600.0, 0.0),
        "Coasting",
        false,
        10_000.0,
        400_000.0,
        TrajectoryArc.earth());
  }
}
