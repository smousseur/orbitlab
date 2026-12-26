package com.smousseur.orbitlab.simulation.mission.detector;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.OrekitService;
import org.hipparchus.CalculusFieldElement;
import org.hipparchus.geometry.euclidean.threed.FieldVector3D;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.frames.Frame;
import org.orekit.models.earth.atmosphere.Atmosphere;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.FieldAbsoluteDate;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;

class PeakDynamicPressureTrackerTest {

  /** Air at rest in the inertial frame and of one density, so the pressure is ½ρv² exactly. */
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

  private static SpacecraftState flying(double altitude, double speed) {
    double r = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + altitude;
    return new SpacecraftState(
        new CartesianOrbit(
            new PVCoordinates(new Vector3D(r, 0, 0), new Vector3D(0, speed, 0)),
            OrekitService.get().gcrf(),
            AbsoluteDate.J2000_EPOCH,
            Constants.WGS84_EARTH_MU));
  }

  private static Atmosphere uniformAir() {
    return new Atmosphere() {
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
