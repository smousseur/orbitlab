package com.smousseur.orbitlab.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.flight.FlightContext;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.attitudes.Attitude;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.orbits.PositionAngleType;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;

/**
 * Where a vehicle points while nothing commands it. No force depends on it, but it is computed at
 * every state of every coast: aligned with any other frame than the one the flight is computed in,
 * it costs a transform each time.
 */
class CoastAttitudeTest {

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
  }

  @Test
  void aCoastingVehicleIsAlignedWithTheFrameItIsFlownIn() {
    OrekitService service = OrekitService.get();
    AbsoluteDate date = AbsoluteDate.J2000_EPOCH;
    KeplerianOrbit orbit =
        new KeplerianOrbit(
            6_778_000.0,
            0.001,
            0.5,
            0.0,
            0.0,
            0.0,
            PositionAngleType.TRUE,
            service.gcrf(),
            date,
            Constants.WGS84_EARTH_MU);

    for (NumericalPropagator propagator :
        List.of(
            service.createOptimizationPropagator(
                FlightContext.earth(), OrekitService.COAST_MAX_STEP),
            service.createBurnAwarePropagator(
                FlightContext.earth(), OrekitService.SAFE_MAX_STEP))) {
      Attitude attitude =
          propagator.getAttitudeProvider().getAttitude(orbit, date, orbit.getFrame());

      assertEquals(0.0, attitude.getRotation().getAngle(), 0.0);
      assertEquals(0.0, attitude.getSpin().getNorm(), 0.0);
    }
  }
}
