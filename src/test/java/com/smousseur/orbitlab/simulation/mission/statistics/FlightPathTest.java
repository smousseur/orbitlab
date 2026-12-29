package com.smousseur.orbitlab.simulation.mission.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.orbits.PositionAngleType;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.PVCoordinates;

/** The flight as it is seen from above, on orbits worked out by hand. */
class FlightPathTest {

  private static final double MU = 3.986004418e14;
  private static final double PERIGEE = 6_778_000.0;
  private static final double APOGEE = 42_164_000.0;

  private static AbsoluteDate epoch;

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
    epoch = new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC());
  }

  @Test
  void anOrbitIsSeenFromAboveWithItsApogeeOnTheRight() {
    FlightPath path = pathOf(oval(0.0, 60_000.0));
    double halfPeriod = FastMath.PI * FastMath.sqrt(FastMath.pow(24_471_000.0, 3) / MU);

    assertEquals(-PERIGEE, path.at(0.0).x(), 1e5);
    assertEquals(0.0, path.at(0.0).y(), 1e5);
    assertEquals(APOGEE, path.at(halfPeriod).x(), 1e5);
    assertEquals(0.0, path.at(halfPeriod).y(), 1e5);
    assertTrue(
        path.at(1_000.0).y() < 0.0, "it turns counterclockwise, from the left by the bottom");
    assertFalse(path.hasMoon());
  }

  @Test
  void theThinnedPathStaysWithinAThousandthOfItsRadius() {
    KeplerianOrbit orbit = ovalOrbit();
    FlightPath path = pathOf(oval(0.0, 60_000.0));

    assertTrue(path.points().size() < 200, () -> path.points().size() + " points of 1001");
    for (double seconds = 0.0; seconds <= 60_000.0; seconds += 60.0) {
      FlightPath.Point drawn = path.at(seconds);
      double flown = orbit.shiftedBy(seconds).getPosition().getNorm();
      assertEquals(flown, FastMath.hypot(drawn.x(), drawn.y()), 1.5e-3 * APOGEE);
    }
  }

  @Test
  void aPartOfThePathStartsAndEndsWhereItIsAsked() {
    FlightPath path = pathOf(oval(0.0, 60_000.0));

    List<FlightPath.Point> part = path.between(1_234.0, 5_678.0);

    assertEquals(path.at(1_234.0), part.getFirst());
    assertEquals(path.at(5_678.0), part.getLast());
    assertTrue(part.size() > 5);
    assertEquals(path.points().getLast(), path.between(50_000.0, 1e9).getLast());
  }

  @Test
  void theMoonIsWhereItIsPassedTheClosest() {
    TrajectoryArc moon = TrajectoryArc.forBody(SolarSystemBody.MOON);
    List<MissionEphemerisPoint> points = new ArrayList<>(oval(0.0, 17_000.0).allPoints());
    points.add(nearTheMoon(300_000.0, 30_000_000.0, -1_000.0, moon));
    points.add(nearTheMoon(320_000.0, 2_000_000.0, -10.0, moon));
    points.add(nearTheMoon(340_000.0, 30_000_000.0, 1_000.0, moon));

    FlightPath path = pathOf(new MissionEphemeris(points));

    assertTrue(path.hasMoon());
    assertEquals(0.0, path.moon().y(), 1.0);
    assertEquals(384_000_000.0, path.moon().x(), 30_000_000.0);
    assertEquals(66_000_000.0, path.moon().sphereRadius(), 5_000_000.0);
    FlightPath.Point closest = path.at(320_000.0);
    assertEquals(
        0.0,
        FastMath.hypot(closest.x() - path.moon().x(), closest.y() - path.moon().y()),
        3_000_000.0);
  }

  private static FlightPath pathOf(MissionEphemeris ephemeris) {
    LaunchVehicle vehicle = new LaunchVehicle(500.0, 510.0, new PropulsionSystem(300.0, 500.0));
    return FlightPath.of(ephemeris, FlightStatistics.of(ephemeris, vehicle, null));
  }

  private static KeplerianOrbit ovalOrbit() {
    double axis = 0.5 * (PERIGEE + APOGEE);
    return new KeplerianOrbit(
        axis,
        (APOGEE - PERIGEE) / (APOGEE + PERIGEE),
        FastMath.toRadians(28.5),
        1.0,
        2.0,
        0.0,
        PositionAngleType.TRUE,
        TrajectoryArc.earth().frame(),
        epoch,
        MU);
  }

  private static MissionEphemeris oval(double from, double to) {
    List<MissionEphemerisPoint> points = new ArrayList<>();
    for (double seconds = from; seconds <= to; seconds += 60.0) {
      PVCoordinates flown = ovalOrbit().shiftedBy(seconds).getPVCoordinates();
      points.add(point(seconds, flown.getPosition(), flown.getVelocity(), TrajectoryArc.earth()));
    }
    return new MissionEphemeris(points);
  }

  private static MissionEphemerisPoint nearTheMoon(
      double seconds, double radius, double climb, TrajectoryArc moon) {
    return point(seconds, new Vector3D(radius, 0.0, 0.0), new Vector3D(climb, 1_000.0, 0.0), moon);
  }

  private static MissionEphemerisPoint point(
      double seconds, Vector3D position, Vector3D velocity, TrajectoryArc arc) {
    return new MissionEphemerisPoint(
        epoch.shiftedBy(seconds),
        position,
        velocity,
        "Coasting",
        false,
        1_000.0,
        position.getNorm() - 1_737_400.0,
        arc);
  }
}
