package com.smousseur.orbitlab.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.gravity.ArcTransition;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.frames.Frame;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.utils.PVCoordinates;

/**
 * Flies Orion along three arcs of Artemis II it coasted on, with the forces and the steps of a
 * lunar mission, and compares where it ends with JPL Horizons.
 *
 * <p>The arc around the Moon ends further away than the two others because the Moon is a point
 * here: with the first terms of its shape, its gap falls to 27 m.
 */
class HorizonsFlightTest {

  /** Close to the mass of Orion; no force of these arcs depends on it. */
  private static final double ORION_MASS_KG = 26_000.0;

  @BeforeAll
  static void initializeOrekit() {
    OrekitService.get().initialize();
  }

  @Test
  void theDepartureEndsWhereHorizonsSays() {
    assertArc(aroundEarth(), "2026-04-03T00:30:00.000", "2026-04-03T15:00:00.000", 50.0);
  }

  @Test
  void theLunarFlybyEndsWhereHorizonsSays() {
    assertArc(aroundMoon(), "2026-04-06T18:00:00.000", "2026-04-07T09:30:00.000", 500.0);
  }

  @Test
  void theReturnEndsWhereHorizonsSays() {
    assertArc(aroundEarth(), "2026-04-08T15:00:00.000", "2026-04-09T09:00:00.000", 100.0);
  }

  private static void assertArc(
      GravitationalContext context, String start, String end, double toleranceMeters) {
    Frame gcrf = OrekitService.get().gcrf();
    SpacecraftState entry =
        new SpacecraftState(
                new CartesianOrbit(
                    orion(start), gcrf, HorizonsReference.date(start), aroundEarth().mu()))
            .withMass(ORION_MASS_KG);
    NumericalPropagator propagator =
        OrekitService.get()
            .createOptimizationPropagator(new FlightContext(context), OrekitService.COAST_MAX_STEP);
    propagator.setInitialState(ArcTransition.convert(entry, context));

    SpacecraftState flown = propagator.propagate(HorizonsReference.date(end));

    assertEquals(0.0, flown.getPosition(gcrf).distance(orion(end).getPosition()), toleranceMeters);
  }

  private static GravitationalContext aroundEarth() {
    return GravitationalContext.earth().withPerturbers(SolarSystemBody.MOON, SolarSystemBody.SUN);
  }

  private static GravitationalContext aroundMoon() {
    return ArcTransition.across(aroundEarth(), SolarSystemBody.MOON);
  }

  private static PVCoordinates orion(String date) {
    List<String[]> lines =
        HorizonsReference.read("artemis2.csv").stream()
            .filter(line -> line[0].equals(date))
            .toList();
    assertEquals(1, lines.size(), date);
    return new PVCoordinates(
        HorizonsReference.vector(lines.get(0), 1), HorizonsReference.vector(lines.get(0), 4));
  }
}
