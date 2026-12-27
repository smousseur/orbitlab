package com.smousseur.orbitlab.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.hipparchus.CalculusFieldElement;
import org.hipparchus.geometry.euclidean.threed.FieldVector3D;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.RotationConvention;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.Binary64;
import org.hipparchus.util.Binary64Field;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.frames.FieldTransform;
import org.orekit.frames.Frame;
import org.orekit.frames.FramesFactory;
import org.orekit.frames.StaticTransform;
import org.orekit.frames.Transform;
import org.orekit.frames.TransformProvider;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.FieldAbsoluteDate;
import org.orekit.utils.Constants;

/**
 * The orientation of the Earth is a function of the date, and of nothing else: a mission computed
 * after others flies on the same Earth, to the bit, as the same mission computed first.
 */
class EarthOrientationTest {

  private static final AbsoluteDate LIFT_OFF =
      AbsoluteDate.J2000_EPOCH.shiftedBy(26.0 * Constants.JULIAN_YEAR + 1_234.5);

  private static final double[] FLIGHT_SECONDS = {0.0, 137.25, 1_000.5, 40_000.75, 3.0e6};

  private static final Vector3D ON_THE_GROUND = new Vector3D(6_378_137.0, 1_000.0, 2_000.0);

  private static final double HOUR = 3_600.0;
  private static final int POINTS = 6;

  @BeforeAll
  static void initializeOrekit() {
    OrekitService.get().initialize();
  }

  @Test
  void theOrientationDoesNotDependOnTheDatesAskedBefore() {
    Frame askedFirst = OrekitService.buildItrf();
    Frame askedLater = OrekitService.buildItrf();
    for (double earlier : new double[] {-1_000.0, 5_137.3, -40_000.0, 86_400.0}) {
      toInertial(askedLater, LIFT_OFF.shiftedBy(earlier));
    }

    for (double seconds : FLIGHT_SECONDS) {
      AbsoluteDate date = LIFT_OFF.shiftedBy(seconds);
      assertSameToTheBit(toInertial(askedFirst, date), toInertial(askedLater, date));
    }
  }

  @Test
  void theServiceHandsOutThatOrientation() {
    Frame itrf = OrekitService.get().itrf();
    toInertial(itrf, LIFT_OFF.shiftedBy(-1_000.0));
    Frame fresh = OrekitService.buildItrf();

    for (double seconds : FLIGHT_SECONDS) {
      AbsoluteDate date = LIFT_OFF.shiftedBy(seconds);
      assertSameToTheBit(toInertial(fresh, date), toInertial(itrf, date));
    }
    assertSame(itrf, OrekitService.get().itrf(), "one frame for every propagator");
  }

  /** Between two hours the orientation is interpolated; it must not leave the one it stands for. */
  @Test
  void theGroundStaysWithinTwoMicrometresOfTheExactOrientation() {
    Frame itrf = OrekitService.buildItrf();
    Frame orekitItrf = OrekitService.orekitItrf();

    for (int i = 0; i < 48; i++) {
      AbsoluteDate date = LIFT_OFF.shiftedBy(i * 1_234.5);
      Vector3D exact =
          FramesFactory.getNonInterpolatingTransform(orekitItrf, FramesFactory.getGCRF(), date)
              .transformPosition(ON_THE_GROUND);
      double gap = toInertial(itrf, date).transformPosition(ON_THE_GROUND).distance(exact);
      assertTrue(gap < 2.0e-6, () -> "the ground is off by " + gap + " m at " + date);
    }
  }

  @Test
  void anHourThatWasForgottenComesBackTheSame() {
    CountingRotation raw = new CountingRotation();
    FixedGridTransformProvider provider =
        new FixedGridTransformProvider(raw, HOUR, POINTS, 4 * POINTS);
    AbsoluteDate date = LIFT_OFF.shiftedBy(77.0);
    Transform before = provider.getTransform(date);
    int asked = raw.calls.get();

    provider.getTransform(date.shiftedBy(1.0));
    assertEquals(asked, raw.calls.get(), "an hour that is held costs nothing");

    for (int hour = 1; hour <= 10 * POINTS; hour++) {
      provider.getTransform(date.shiftedBy(hour * HOUR));
    }
    asked = raw.calls.get();
    Transform after = provider.getTransform(date);

    assertTrue(raw.calls.get() > asked, "hours are forgotten, or a long session would fill memory");
    assertSameToTheBit(before, after);
  }

  @Test
  void theOtherFormsOfTheTransformAgree() {
    FixedGridTransformProvider provider =
        new FixedGridTransformProvider(new CountingRotation(), HOUR, POINTS, 1_000);
    AbsoluteDate date = LIFT_OFF.shiftedBy(777.7);
    Transform transform = provider.getTransform(date);

    StaticTransform still = provider.getStaticTransform(date);
    FieldTransform<Binary64> field =
        provider.getTransform(new FieldAbsoluteDate<>(Binary64Field.getInstance(), date));

    Vector3D expected = transform.transformPosition(ON_THE_GROUND);
    assertEquals(0.0, still.transformPosition(ON_THE_GROUND).distance(expected), 1.0e-8);
    FieldVector3D<Binary64> moved = field.transformPosition(ON_THE_GROUND);
    assertEquals(0.0, moved.toVector3D().distance(expected), 1.0e-8);
    assertEquals(0.0, still.getDate().durationFrom(date), 1.0e-12);
    assertEquals(0.0, field.getDate().durationFrom(date), 1.0e-12);
  }

  private static Transform toInertial(Frame itrf, AbsoluteDate date) {
    return itrf.getTransformTo(FramesFactory.getGCRF(), date);
  }

  private static void assertSameToTheBit(Transform expected, Transform actual) {
    Rotation wanted = expected.getRotation();
    Rotation found = actual.getRotation();
    assertEquals(wanted.getQ0(), found.getQ0(), 0.0);
    assertEquals(wanted.getQ1(), found.getQ1(), 0.0);
    assertEquals(wanted.getQ2(), found.getQ2(), 0.0);
    assertEquals(wanted.getQ3(), found.getQ3(), 0.0);
    assertEquals(expected.getRotationRate(), actual.getRotationRate());
    assertEquals(expected.getRotationAcceleration(), actual.getRotationAcceleration());
  }

  /** A slow drift of the pole, that counts how often it is asked. */
  private static final class CountingRotation implements TransformProvider {
    private final AtomicInteger calls = new AtomicInteger();

    @Override
    public Transform getTransform(AbsoluteDate date) {
      calls.incrementAndGet();
      double angle = 1.0e-9 * date.durationFrom(LIFT_OFF);
      return new Transform(
          date, new Rotation(Vector3D.PLUS_I, angle, RotationConvention.VECTOR_OPERATOR));
    }

    @Override
    public <T extends CalculusFieldElement<T>> FieldTransform<T> getTransform(
        FieldAbsoluteDate<T> date) {
      return new FieldTransform<>(date.getField(), getTransform(date.toAbsoluteDate()));
    }
  }
}
