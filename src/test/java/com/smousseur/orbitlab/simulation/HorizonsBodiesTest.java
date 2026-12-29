package com.smousseur.orbitlab.simulation;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.core.SolarSystemBody;
import java.util.List;
import java.util.function.ToDoubleFunction;
import java.util.stream.Stream;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.orekit.frames.Frame;
import org.orekit.time.AbsoluteDate;

/**
 * Compares where the bodies are, and how they are turned, with JPL Horizons, at four dates between
 * 1990 and 2099.
 *
 * <p>Each tolerance is the worst gap measured, rounded up. Three of them hold a known gap rather
 * than a precision: the frame the Earth is drawn in ignores its precession, and the constants
 * Orekit has for the rotation of Mercury and Neptune are older than those of Horizons. The meridian
 * of Neptune, up to 160 degrees away for that reason, is not compared.
 */
class HorizonsBodiesTest {

  private static final int DATES = 4;

  @BeforeAll
  static void loadEveryBodyAtEveryDate() {
    OrekitService orekit = OrekitService.get();
    orekit.initialize();
    // Orekit reads its whole ephemeris file again for each body and each date: one body after the
    // other, that is over 30 s.
    Stream.of(SolarSystemBody.values())
        .parallel()
        .forEach(
            body ->
                reference(body, "POSITION")
                    .forEach(line -> orekit.body(body).getPosition(dateOf(line), orekit.icrf())));
  }

  @ParameterizedTest
  @EnumSource(SolarSystemBody.class)
  void positionsMatchHorizons(SolarSystemBody body) {
    OrekitService orekit = OrekitService.get();
    assertWithin(
        positionToleranceMeters(body),
        reference(body, "POSITION"),
        line ->
            orekit
                .body(body)
                .getPosition(dateOf(line), orekit.icrf())
                .distance(HorizonsReference.vector(line, 3)));
  }

  @ParameterizedTest
  @EnumSource(SolarSystemBody.class)
  void polesMatchHorizons(SolarSystemBody body) {
    assertPole(body, orientedFrame(body), rotationToleranceDegrees(body));
  }

  @ParameterizedTest
  @EnumSource(value = SolarSystemBody.class, mode = EnumSource.Mode.EXCLUDE, names = "NEPTUNE")
  void primeMeridiansMatchHorizons(SolarSystemBody body) {
    assertMeridian(body, orientedFrame(body), rotationToleranceDegrees(body));
  }

  @Test
  void theEarthMissionsLeaveFromTurnsAsHorizonsSays() {
    Frame itrf = OrekitService.get().itrf();
    assertAll(
        () -> assertPole(SolarSystemBody.EARTH, itrf, 0.002),
        () -> assertMeridian(SolarSystemBody.EARTH, itrf, 0.002));
  }

  private static double positionToleranceMeters(SolarSystemBody body) {
    return switch (body) {
      case SUN, MERCURY, VENUS, EARTH, MOON, MARS -> 50.0;
      case JUPITER, SATURN, URANUS, NEPTUNE, PLUTO -> 5.0;
    };
  }

  private static double rotationToleranceDegrees(SolarSystemBody body) {
    return switch (body) {
      case SUN, VENUS, JUPITER, SATURN, URANUS, NEPTUNE, PLUTO -> 0.001;
      case MARS, MOON -> 0.01;
      case EARTH -> 0.3;
      case MERCURY -> 0.4;
    };
  }

  private static void assertPole(SolarSystemBody body, Frame frame, double toleranceDegrees) {
    assertWithin(
        toleranceDegrees,
        reference(body, "POLE"),
        line ->
            Math.toDegrees(
                Vector3D.angle(
                    directionOf(line), rotationTo(frame, line).applyInverseTo(Vector3D.PLUS_K))));
  }

  private static void assertMeridian(SolarSystemBody body, Frame frame, double toleranceDegrees) {
    assertWithin(
        toleranceDegrees,
        reference(body, "MERIDIAN"),
        line ->
            Math.abs(
                Math.toDegrees(rotationTo(frame, line).applyTo(directionOf(line)).getAlpha())));
  }

  private static void assertWithin(
      double tolerance, List<String[]> lines, ToDoubleFunction<String[]> gap) {
    assertEquals(DATES, lines.size());
    assertAll(
        lines.stream()
            .map(line -> () -> assertEquals(0.0, gap.applyAsDouble(line), tolerance, line[2])));
  }

  private static List<String[]> reference(SolarSystemBody body, String kind) {
    return HorizonsReference.read("bodies.csv").stream()
        .filter(line -> line[0].equals(body.name()) && line[1].equals(kind))
        .toList();
  }

  private static Frame orientedFrame(SolarSystemBody body) {
    return OrekitService.get().body(body).getBodyOrientedFrame();
  }

  private static Rotation rotationTo(Frame bodyFrame, String[] line) {
    return OrekitService.get().icrf().getTransformTo(bodyFrame, dateOf(line)).getRotation();
  }

  /** Horizons gives the center seen from the site: the site is the other way. */
  private static Vector3D directionOf(String[] line) {
    return HorizonsReference.vector(line, 3).negate().normalize();
  }

  private static AbsoluteDate dateOf(String[] line) {
    return HorizonsReference.date(line[2]);
  }
}
