package com.smousseur.orbitlab.simulation.mission.detector;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.OrekitService;
import org.hipparchus.CalculusFieldElement;
import org.hipparchus.geometry.euclidean.threed.FieldVector3D;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.attitudes.Attitude;
import org.orekit.frames.Frame;
import org.orekit.models.earth.atmosphere.Atmosphere;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.FieldAbsoluteDate;
import org.orekit.utils.AngularCoordinates;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;

class PeakDynamicPressureTrackerTest {

  /** Air of one density, at rest in the inertial frame unless said otherwise. */
  private static final double DENSITY = 0.3;

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  @Test
  void peak_isZeroBeforeAnythingIsFlown() {
    assertEquals(0.0, new PeakDynamicPressureTracker(uniformAir()).peak());
  }

  @Test
  void peak_isTheHighestPressureMetAndNotTheLast() {
    PeakDynamicPressureTracker tracker = new PeakDynamicPressureTracker(uniformAir());

    tracker.handleStep(flying(8_000, 400));
    tracker.handleStep(flying(12_000, 500));
    tracker.handleStep(flying(20_000, 300));

    assertEquals(0.5 * DENSITY * 500 * 500, tracker.peak(), 1e-6);
  }

  @Test
  void peak_leavesOutWhatIsFlownAboveTheDenseAir() {
    PeakDynamicPressureTracker tracker = new PeakDynamicPressureTracker(uniformAir());

    tracker.handleStep(flying(12_000, 500));
    tracker.handleStep(flying(200_000, 7_000));

    assertEquals(0.5 * DENSITY * 500 * 500, tracker.peak(), 1e-6);
  }

  // ── Side load ──────────────────────────────────────────────────────────────

  @Test
  void peakSideLoad_isZeroBeforeAnythingIsFlown() {
    assertEquals(0.0, new PeakDynamicPressureTracker(uniformAir()).peakSideLoad());
  }

  @Test
  void peakSideLoad_isThePressureTimesTheAngleBetweenTheThrustAndTheWind() {
    PeakDynamicPressureTracker tracker = new PeakDynamicPressureTracker(uniformAir());

    tracker.handleStep(pushing(0.04, flying(12_000, 500)));

    assertEquals(0.5 * DENSITY * 500 * 500 * 0.04, tracker.peakSideLoad(), 1e-6);
  }

  /** The two peaks are met apart: a launcher turns away from the wind once past the dense air. */
  @Test
  void peakSideLoad_isNotTheOneMetWithThePeakPressure() {
    PeakDynamicPressureTracker tracker = new PeakDynamicPressureTracker(uniformAir());

    tracker.handleStep(pushing(0.01, flying(12_000, 500)));
    tracker.handleStep(pushing(0.10, flying(20_000, 300)));
    tracker.handleStep(pushing(0.01, flying(25_000, 400)));

    assertEquals(0.5 * DENSITY * 300 * 300 * 0.10, tracker.peakSideLoad(), 1e-6);
  }

  /**
   * The ground carries the air along, some 460 m/s of it: the wind is not the inertial velocity.
   */
  @Test
  void peakSideLoad_isReadAgainstTheAirAndNotAgainstTheStars() {
    PeakDynamicPressureTracker tracker =
        new PeakDynamicPressureTracker(uniformAir(new Vector3D(0, 460, 0)));

    tracker.handleStep(pushing(0.0, flying(12_000, new Vector3D(300, 460, 0))));

    double pressure = 0.5 * DENSITY * 300 * 300;
    assertEquals(pressure * Math.atan2(460, 300), tracker.peakSideLoad(), 1e-6);
  }

  @Test
  void peakSideLoad_ofAVehicleAtRestInTheAir_isNothing() {
    PeakDynamicPressureTracker tracker =
        new PeakDynamicPressureTracker(uniformAir(new Vector3D(0, 460, 0)));

    tracker.handleStep(flying(10, 460));

    assertEquals(0.0, tracker.peakSideLoad());
  }

  private static SpacecraftState flying(double altitude, double speed) {
    return flying(altitude, new Vector3D(0, speed, 0));
  }

  private static SpacecraftState flying(double altitude, Vector3D velocity) {
    double r = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + altitude;
    return new SpacecraftState(
        new CartesianOrbit(
            new PVCoordinates(new Vector3D(r, 0, 0), velocity),
            OrekitService.get().gcrf(),
            AbsoluteDate.J2000_EPOCH,
            Constants.WGS84_EARTH_MU));
  }

  /** The state with its thrust, the +X of the vehicle, at an angle of its inertial velocity. */
  private static SpacecraftState pushing(double angle, SpacecraftState state) {
    Vector3D ahead = state.getPVCoordinates().getVelocity().normalize();
    Vector3D across = Vector3D.crossProduct(ahead, Vector3D.PLUS_K);
    Vector3D thrust = new Vector3D(Math.cos(angle), ahead, Math.sin(angle), across);
    return state.withAttitude(
        new Attitude(
            state.getDate(),
            state.getFrame(),
            new AngularCoordinates(new Rotation(thrust, Vector3D.PLUS_I))));
  }

  private static Atmosphere uniformAir() {
    return uniformAir(Vector3D.ZERO);
  }

  private static Atmosphere uniformAir(Vector3D wind) {
    return new Atmosphere() {
      @Override
      public Vector3D getVelocity(AbsoluteDate date, Vector3D position, Frame frame) {
        return wind;
      }

      @Override
      public Frame getFrame() {
        return OrekitService.get().gcrf();
      }

      @Override
      public double getDensity(AbsoluteDate date, Vector3D position, Frame frame) {
        return DENSITY;
      }

      @Override
      public <T extends CalculusFieldElement<T>> T getDensity(
          FieldAbsoluteDate<T> date, FieldVector3D<T> position, Frame frame) {
        return position.getX().getField().getOne().multiply(DENSITY);
      }
    };
  }
}
