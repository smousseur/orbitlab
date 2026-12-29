package com.smousseur.orbitlab.simulation.mission.attitude;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.simulation.OrekitService;
import org.hipparchus.geometry.euclidean.threed.FieldVector3D;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.Binary64;
import org.hipparchus.util.Binary64Field;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.attitudes.Attitude;
import org.orekit.frames.Frame;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.FieldAbsoluteDate;
import org.orekit.utils.FieldPVCoordinatesProvider;
import org.orekit.utils.PVCoordinatesProvider;
import org.orekit.utils.TimeStampedFieldPVCoordinates;
import org.orekit.utils.TimeStampedPVCoordinates;

class GravityTurnAttitudeProviderTest {

  private static Frame gcrf;

  // Fixed PV: position along X (zenith=[1,0,0]), velocity along Y (horizDir=[0,1,0])
  private static final PVCoordinatesProvider PV_PROV =
      (date, frame) ->
          new TimeStampedPVCoordinates(
              date, new Vector3D(7_000_000, 0, 0), new Vector3D(0, 7500, 0), Vector3D.ZERO);

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
    gcrf = OrekitService.get().gcrf();
  }

  @Test
  void returnedAttitude_isValid_noNaN() {
    GravityTurnAttitudeProvider p =
        new GravityTurnAttitudeProvider(AbsoluteDate.J2000_EPOCH, 200.0, 1.5, 1.0);
    Attitude att = p.getAttitude(PV_PROV, AbsoluteDate.J2000_EPOCH.shiftedBy(100), gcrf);
    Rotation rot = att.getRotation();
    assertFalse(Double.isNaN(rot.getQ0()));
    assertFalse(Double.isNaN(rot.getQ1()));
    assertFalse(Double.isNaN(rot.getQ2()));
    assertFalse(Double.isNaN(rot.getQ3()));
  }

  @Test
  void alphaClamped_wayBeforeKickDate_sameAsAtKickDate() {
    AbsoluteDate kickDate = AbsoluteDate.J2000_EPOCH;
    GravityTurnAttitudeProvider p = new GravityTurnAttitudeProvider(kickDate, 200.0, 1.0, 1.0);

    Attitude atKick = p.getAttitude(PV_PROV, kickDate, gcrf);
    Attitude wayBefore = p.getAttitude(PV_PROV, kickDate.shiftedBy(-1000), gcrf);

    assertEquals(0.0, Rotation.distance(atKick.getRotation(), wayBefore.getRotation()), 1e-10);
  }

  @Test
  void theThrustTurnsFromTheVerticalToTheAngleItHolds() {
    GravityTurnAttitudeProvider p = turning(200.0, 0.5, 0.7);

    assertEquals(90.0, elevationDeg(p, 0.0), 1e-6);
    assertEquals(Math.toDegrees(Math.atan(0.3 / 0.7)), elevationDeg(p, 200.0), 1e-9);
  }

  @Test
  void onceTurned_theThrustKeepsItsAngle() {
    GravityTurnAttitudeProvider p = turning(200.0, 0.5, 0.7);

    assertEquals(elevationDeg(p, 200.0), elevationDeg(p, 200.1), 1e-12);
    assertEquals(elevationDeg(p, 200.0), elevationDeg(p, 1_200.0), 1e-12);
  }

  /** The turn slows down to nothing in no time: what must not jump is the angle, not its rate. */
  @Test
  void theThrustReachesItsAngleWithoutAJump() {
    GravityTurnAttitudeProvider p = turning(200.0, 0.5, 0.7);

    assertEquals(elevationDeg(p, 200.0), elevationDeg(p, 199.999), 1e-3);
  }

  /** The propagator reads one form or the other according to what it computes. */
  @Test
  void bothFormsOfTheAttitudePushTheSameWay() {
    GravityTurnAttitudeProvider p = turning(200.0, 0.5, 0.7);
    FieldPVCoordinatesProvider<Binary64> fieldPv =
        (date, frame) ->
            new TimeStampedFieldPVCoordinates<>(
                Binary64Field.getInstance(),
                PV_PROV.getPVCoordinates(date.toAbsoluteDate(), frame));

    for (double seconds : new double[] {0.0, 60.0, 200.0, 500.0}) {
      AbsoluteDate date = AbsoluteDate.J2000_EPOCH.shiftedBy(seconds);
      FieldVector3D<Binary64> thrust =
          p.getAttitude(fieldPv, new FieldAbsoluteDate<>(Binary64Field.getInstance(), date), gcrf)
              .getRotation()
              .applyInverseTo(Vector3D.PLUS_I);

      assertEquals(
          0.0, Vector3D.distance(thrustAt(p, seconds), thrust.toVector3D()), 1e-12, "" + seconds);
    }
  }

  @Test
  void attitudeChanges_significantly_throughTheTurn() {
    AbsoluteDate kickDate = AbsoluteDate.J2000_EPOCH;
    double turnDuration = 200.0;
    GravityTurnAttitudeProvider p =
        new GravityTurnAttitudeProvider(kickDate, turnDuration, 1.0, 1.0);

    Attitude attStart = p.getAttitude(PV_PROV, kickDate, gcrf);
    Attitude attEnd = p.getAttitude(PV_PROV, kickDate.shiftedBy(turnDuration), gcrf);

    double totalAngle = Rotation.distance(attStart.getRotation(), attEnd.getRotation());
    assertTrue(totalAngle > 0.5, "Attitude should rotate significantly (zenith → horizontal)");
  }

  @Test
  void differentExponents_giveDifferentAttitudes_atMidpoint() {
    AbsoluteDate kickDate = AbsoluteDate.J2000_EPOCH;
    double turnDuration = 200.0;
    AbsoluteDate midpoint = kickDate.shiftedBy(turnDuration / 2);

    GravityTurnAttitudeProvider linear =
        new GravityTurnAttitudeProvider(kickDate, turnDuration, 1.0, 1.0);
    GravityTurnAttitudeProvider quadratic =
        new GravityTurnAttitudeProvider(kickDate, turnDuration, 2.0, 1.0);

    Attitude attLinear = linear.getAttitude(PV_PROV, midpoint, gcrf);
    Attitude attQuadratic = quadratic.getAttitude(PV_PROV, midpoint, gcrf);

    // exponent=2 lags behind exponent=1 at midpoint (slower start)
    double angleDiff = Rotation.distance(attLinear.getRotation(), attQuadratic.getRotation());
    assertTrue(angleDiff > 0.01, "Different exponents should give different attitudes at midpoint");
  }

  @Test
  void attitudeIsMonotonicallyProgressing() {
    AbsoluteDate kickDate = AbsoluteDate.J2000_EPOCH;
    double turnDuration = 300.0;
    GravityTurnAttitudeProvider p =
        new GravityTurnAttitudeProvider(kickDate, turnDuration, 1.0, 1.0);

    Attitude att0 = p.getAttitude(PV_PROV, kickDate, gcrf);
    Attitude att1 = p.getAttitude(PV_PROV, kickDate.shiftedBy(100), gcrf);
    Attitude att2 = p.getAttitude(PV_PROV, kickDate.shiftedBy(turnDuration), gcrf);

    double d01 = Rotation.distance(att0.getRotation(), att1.getRotation());
    double d12 = Rotation.distance(att1.getRotation(), att2.getRotation());
    double d02 = Rotation.distance(att0.getRotation(), att2.getRotation());

    // Total rotation = sum of partial rotations (approximately)
    assertTrue(d01 > 0, "Should rotate in first segment");
    assertTrue(d12 > 0, "Should rotate in second segment");
    assertTrue(d02 >= d01, "Total rotation greater than first segment");
    assertTrue(d02 >= d12, "Total rotation greater than second segment");
  }

  private static GravityTurnAttitudeProvider turning(double seconds, double exponent, double hold) {
    return new GravityTurnAttitudeProvider(AbsoluteDate.J2000_EPOCH, seconds, exponent, hold);
  }

  private static double elevationDeg(GravityTurnAttitudeProvider p, double seconds) {
    return 90.0 - Math.toDegrees(Vector3D.angle(thrustAt(p, seconds), Vector3D.PLUS_I));
  }

  private static Vector3D thrustAt(GravityTurnAttitudeProvider p, double seconds) {
    return p.getAttitude(PV_PROV, AbsoluteDate.J2000_EPOCH.shiftedBy(seconds), gcrf)
        .getRotation()
        .applyInverseTo(Vector3D.PLUS_I);
  }
}
