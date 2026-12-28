package com.smousseur.orbitlab.simulation.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The published values of the international standard atmosphere, at round altitudes. */
class StandardAtmosphereTest {

  @Test
  void thePressureIsTheOneOfTheTables() {
    assertEquals(101_325.0, StandardAtmosphere.pressure(0.0), 1e-9);
    assertEquals(54_020.0, StandardAtmosphere.pressure(5_000.0), 30.0);
    assertEquals(22_632.0, StandardAtmosphere.pressure(11_000.0), 5.0);
    assertEquals(5_475.0, StandardAtmosphere.pressure(20_000.0), 5.0);
  }

  @Test
  void theGroundIsTheDeepestTheTableGoes() {
    assertEquals(101_325.0, StandardAtmosphere.pressure(-400.0), 1e-9);
  }

  /** The table warms above 20 km and this does not: 80 Pa at 50 km, of the ground's 101 325. */
  @Test
  void thePressureFadesOutAboveTheStratosphere() {
    assertEquals(80.0, StandardAtmosphere.pressure(50_000.0), 40.0);
    assertEquals(0.0, StandardAtmosphere.pressure(100_000.0), 0.05);
  }

  @Test
  void theSpeedOfSoundIsTheOneOfTheTables() {
    assertEquals(340.3, StandardAtmosphere.speedOfSound(0.0), 0.1);
    assertEquals(295.1, StandardAtmosphere.speedOfSound(15_000.0), 0.1);
  }
}
