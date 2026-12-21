package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Quaternion;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.scene.planet.GroundCorrection;
import com.smousseur.orbitlab.engine.scene.planet.PlanetDrawnRotation;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.ephemeris.BodySample;
import com.smousseur.orbitlab.simulation.ephemeris.service.EphemerisService;
import com.smousseur.orbitlab.simulation.ephemeris.service.EphemerisServiceRegistry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.orekit.bodies.GeodeticPoint;
import org.orekit.bodies.OneAxisEllipsoid;
import org.orekit.frames.Frame;
import org.orekit.frames.Transform;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.PVCoordinates;

/**
 * A rocket before its launch: it stands upright on its pad, which turns with the drawn globe, and
 * leaves it without a jump.
 */
class MissionRendererPadTest {

  private static final double DAY = 86_400.0;

  /** Kourou, and the altitude the wizard gives it. */
  private static final GeodeticPoint SITE =
      new GeodeticPoint(Math.toRadians(5.236), Math.toRadians(-52.769), 14.0);

  /** How high the rocket has climbed at each second of its flight, in metres. */
  private static final double[] CLIMB = {0, 1, 5, 15, 30, 50, 75, 100, 130, 170, 215};

  private static AbsoluteDate launch;

  private final EphemerisService service =
      (body, date) -> Optional.of(new BodySample(date, PVCoordinates.ZERO, earthAt(date)));

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
    launch = new AbsoluteDate(2026, 12, 21, 14, 0, 0.0, TimeScalesFactory.getUTC());
  }

  @BeforeEach
  void publish() {
    EphemerisServiceRegistry.publish(service);
  }

  @AfterEach
  void clear() {
    EphemerisServiceRegistry.clear(service);
  }

  /** The rotation from the inertial frame to the Earth's, as the ephemeris gives it. */
  private static Rotation earthAt(AbsoluteDate date) {
    return toInertial(date).getInverse().getRotation();
  }

  private static Transform toInertial(AbsoluteDate date) {
    Frame inertial = TrajectoryArc.forBody(SolarSystemBody.EARTH).frame();
    return OrekitService.get().itrf().getTransformTo(inertial, date);
  }

  /** A vertical climb from the site, at rest with the Earth when it starts. */
  private static MissionEphemeris launching() {
    return new MissionEphemeris(flight(CLIMB));
  }

  private static List<MissionEphemerisPoint> flight(double... climb) {
    List<MissionEphemerisPoint> points = new ArrayList<>();
    for (int i = 0; i < climb.length; i++) {
      double before = climb[Math.max(0, i - 1)];
      double after = climb[Math.min(climb.length - 1, i + 1)];
      double speed = i == 0 ? 0.0 : (after - before) / 2.0;
      points.add(above(launch.shiftedBy(i), climb[i], speed));
    }
    return points;
  }

  private static MissionEphemerisPoint above(AbsoluteDate date, double climb, double speed) {
    OneAxisEllipsoid earth = OrekitService.get().getEarthEllipsoid();
    GeodeticPoint place =
        new GeodeticPoint(SITE.getLatitude(), SITE.getLongitude(), SITE.getAltitude() + climb);
    PVCoordinates onEarth =
        new PVCoordinates(earth.transform(place), SITE.getZenith().scalarMultiply(speed));
    PVCoordinates flown = toInertial(date).transformPVCoordinates(onEarth);
    return new MissionEphemerisPoint(
        date,
        flown.getPosition(),
        flown.getVelocity(),
        "Vertical ascent",
        true,
        1_420_000.0,
        place.getAltitude(),
        TrajectoryArc.forBody(SolarSystemBody.EARTH));
  }

  private static Quaternion globeAt(AbsoluteDate date) {
    return PlanetDrawnRotation.at(SolarSystemBody.EARTH, date).orElseThrow();
  }

  /** A vector of a date, as the drawn globe carries it: the same for what stands still on it. */
  private static Vector3D onTheGlobe(Vector3D vector, AbsoluteDate date) {
    return MissionRenderer.rotateWithGlobe(vector, globeAt(date), globeAt(launch));
  }

  private static double heightOverTheDrawnGround(MissionEphemerisPoint point, AbsoluteDate date) {
    return GroundCorrection.withDrawnRotation(globeAt(date)).heightAbove(point.position());
  }

  @Test
  void aRocketStandsOnItsPadUntilItsLaunch() {
    MissionEphemeris flight = launching();

    assertTrue(MissionRenderer.standsOnItsPad(flight, launch.shiftedBy(-1)));
    assertTrue(MissionRenderer.standsOnItsPad(flight, launch.shiftedBy(-30 * DAY)));
    assertFalse(MissionRenderer.standsOnItsPad(flight, launch));
    assertFalse(MissionRenderer.standsOnItsPad(flight, launch.shiftedBy(1)));
  }

  @Test
  void aPieceReleasedInFlightStandsOnNoPad() {
    MissionEphemeris released = new MissionEphemeris(flight(CLIMB).subList(5, CLIMB.length));

    assertFalse(MissionRenderer.standsOnItsPad(released, released.startDate().shiftedBy(-1)));
  }

  @Test
  void itsPlaceOnTheGlobeIsTheSameOneSecondAndOneDayBefore() {
    MissionEphemeris flight = launching();
    AbsoluteDate second = launch.shiftedBy(-1);
    AbsoluteDate day = launch.shiftedBy(-DAY);

    Vector3D oneSecondBefore =
        onTheGlobe(MissionRenderer.renderedPointOf(flight, second).position(), second);
    Vector3D oneDayBefore =
        onTheGlobe(MissionRenderer.renderedPointOf(flight, day).position(), day);

    assertEquals(0.0, oneSecondBefore.distance(oneDayBefore), 2.0);
  }

  @Test
  void itStandsAlongTheVerticalWhateverTheDate() {
    MissionEphemeris flight = launching();

    for (double before : new double[] {0.01, 1, 3_600, DAY, 30 * DAY}) {
      AbsoluteDate now = launch.shiftedBy(-before);
      Vector3D vertical = MissionRenderer.renderedPointOf(flight, now).position();
      double lean =
          Math.toDegrees(Vector3D.angle(MissionRenderer.axisBeforeLanding(flight, now), vertical));
      assertEquals(0.0, lean, 0.01, () -> before + " s before the launch");
    }
  }

  @Test
  void itsDateIsTheOneOfTheClock() {
    AbsoluteDate now = launch.shiftedBy(-DAY);

    assertEquals(now, MissionRenderer.renderedPointOf(launching(), now).time());
  }

  @Test
  void itStandsThreeMetresHigherThanItsPad() {
    MissionEphemeris flight = launching();
    AbsoluteDate now = launch.shiftedBy(-60);
    GroundCorrection atLaunch = GroundCorrection.withDrawnRotation(globeAt(launch));
    double pad = atLaunch.heightAbove(atLaunch.correct(flight.firstPoint().position()));

    double height = heightOverTheDrawnGround(MissionRenderer.renderedPointOf(flight, now), now);

    assertEquals(pad + 3.0, height, 1.5);
  }

  @Test
  void theMarginFadesOverTheFirstHundredMetresOfTheClimb() {
    MissionEphemeris flight = launching();

    assertEquals(3.0, MissionRenderer.padMarginMeters(flight, flight.displayPointAt(launch)), 1e-9);
    assertEquals(1.5, marginAfter(flight, 5), 1e-9);
    assertEquals(0.0, marginAfter(flight, 7), 1e-9);
    assertEquals(0.0, marginAfter(flight, 10), 1e-9);
  }

  private static double marginAfter(MissionEphemeris flight, double seconds) {
    return MissionRenderer.padMarginMeters(
        flight, flight.displayPointAt(launch.shiftedBy(seconds)));
  }

  @Test
  void aPayloadComingBackDownGetsNoMargin() {
    List<MissionEphemerisPoint> points = flight(CLIMB);
    points.add(above(launch.shiftedBy(3_600), 60.0, -50.0));
    MissionEphemeris roundTrip = new MissionEphemeris(points);

    assertEquals(0.0, MissionRenderer.padMarginMeters(roundTrip, roundTrip.lastPoint()), 1e-9);
  }

  @Test
  void itLeavesWithoutAJump() {
    MissionEphemeris flight = launching();
    AbsoluteDate before = launch.shiftedBy(-0.001);
    AbsoluteDate after = launch.shiftedBy(0.001);

    MissionEphemerisPoint standing = MissionRenderer.renderedPointOf(flight, before);
    MissionEphemerisPoint leaving = MissionRenderer.renderedPointOf(flight, after);

    Vector3D standingOnGlobe = onTheGlobe(standing.position(), before);
    Vector3D leavingOnGlobe = onTheGlobe(leaving.position(), after);
    assertEquals(0.0, standingOnGlobe.distance(leavingOnGlobe), 2.0);
  }

  @Test
  void theLaunchDoesNotTurnIt() {
    MissionEphemeris flight = launching();
    Vector3D standing = MissionRenderer.axisBeforeLanding(flight, launch.shiftedBy(-0.001));

    for (double after : new double[] {0.0, 0.001, 0.02, 0.1, 0.5, 2.0}) {
      Vector3D leaving = MissionRenderer.axisBeforeLanding(flight, launch.shiftedBy(after));
      double turn = Math.toDegrees(Vector3D.angle(standing, leaving));
      assertEquals(0.0, turn, 0.25, () -> after + " s after the launch");
    }
  }

  @Test
  void nothingIsDrawnBehindItBeforeItsLaunch() {
    MissionEphemeris flight = launching();
    AbsoluteDate before = launch.shiftedBy(-DAY);

    assertFalse(MissionRenderer.primaryTrailShown(flight, true, before));
    assertTrue(MissionRenderer.primaryTrailShown(flight, true, launch.shiftedBy(1)));
    assertFalse(MissionRenderer.primaryTrailShown(flight, false, launch.shiftedBy(1)));
  }
}
