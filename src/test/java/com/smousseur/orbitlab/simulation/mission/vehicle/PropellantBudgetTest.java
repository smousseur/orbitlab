package com.smousseur.orbitlab.simulation.mission.vehicle;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.*;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.Test;

class PropellantBudgetTest {

  /** Kourou's launch inclination, which a geostationary satellite cancels at apogee (degrees). */
  private static final double KOUROU_LATITUDE_DEG = 5.23;

  private static final double DUE_EAST = FastMath.PI / 2;

  private static final double PARKING_ALTITUDE = 400_000;
  private static final double GEO_ALTITUDE = 35_786_000;

  // --- Analytic ΔV formulas ---

  @Test
  void apogeeCircularization_equatorial_isPureCircularization() {
    double dv = PropellantBudget.apogeeCircularizationDeltaV(PARKING_ALTITUDE, GEO_ALTITUDE, 0.0);
    assertTrue(dv > 1_400 && dv < 1_500, () -> "Expected ~1 456 m/s, got " + dv);
  }

  @Test
  void apogeeCircularization_growsWithLatitude() {
    double equatorial =
        PropellantBudget.apogeeCircularizationDeltaV(PARKING_ALTITUDE, GEO_ALTITUDE, 0.0);
    double kourou =
        PropellantBudget.apogeeCircularizationDeltaV(
            PARKING_ALTITUDE, GEO_ALTITUDE, KOUROU_LATITUDE_DEG);
    assertTrue(kourou > equatorial);
  }

  @Test
  void ascentDeltaV_knownValue_andLatitudePenalty() {
    // √(μ/r) at 400 km (7 668.6) + calibrated losses (1 260) − equatorial rotation (465).
    double equatorial = PropellantBudget.ascentDeltaV(400_000, 0.0, DUE_EAST);
    assertTrue(
        equatorial > 8_440 && equatorial < 8_490, () -> "Expected ~8 464 m/s, got " + equatorial);
    assertTrue(PropellantBudget.ascentDeltaV(400_000, 45.96, DUE_EAST) > equatorial);
  }

  // --- What a payload carries ---

  /** The observation satellite's 15 m/s of station keeping, at 10 t dry. */
  @Test
  void theDeclaredLoad_deliversTheModelsOwnDeltaV() {
    // 10 000 x (exp(15 / (220 x 9.80665)) - 1) x 1.10
    assertEquals(
        76.745, PropellantBudget.declaredLoad(Payloads.EARTH_OBSERVATION_SAT, 10_000), 1e-3);
  }

  @Test
  void theDeclaredLoad_ofAnInertPayload_isNothing() {
    assertEquals(0.0, PropellantBudget.declaredLoad(Payloads.CARGO_MODULE, 15_000));
  }

  @Test
  void theApogeeBurnLoad_ofAGeostationarySatellite_isMostOfItsTank() {
    double load =
        PropellantBudget.apogeeBurnLoad(
            Payloads.GEO_SAT, 2_000, PARKING_ALTITUDE, GEO_ALTITUDE, KOUROU_LATITUDE_DEG);

    assertTrue(
        load > 1_000 && load <= 2_000,
        () -> "expected in (1000, 2000] for ~1 500 m/s, got " + load);
  }

  @Test
  void theApogeeBurnLoad_ofAnInertPayload_isNothing() {
    assertEquals(
        0.0,
        PropellantBudget.apogeeBurnLoad(
            Payloads.CARGO_MODULE, 15_000, PARKING_ALTITUDE, GEO_ALTITUDE, KOUROU_LATITUDE_DEG));
  }

  /** Too heavy a satellite leaves with a full tank, and the composition refuses it on that. */
  @Test
  void theApogeeBurnLoad_isCappedByTheTank() {
    assertEquals(
        Payloads.GEO_SAT.propellantCapacity(),
        PropellantBudget.apogeeBurnLoad(
            Payloads.GEO_SAT, 20_000, PARKING_ALTITUDE, GEO_ALTITUDE, KOUROU_LATITUDE_DEG));
  }

  // --- Lunar orbit insertion (MIS-5 / L3) ---

  /**
   * MIS-5 / L3 §6.2 — the closed form against the four arrivals L0 flew: 819.6 to 835.9 m/s at a
   * 100 km perilune.
   *
   * <p><b>The assertion is a bound and not an equality</b>, deliberately. The closed form is a 180°
   * Hohmann where the chain flies a 170° transfer with an aim offset, so it is a simpler model than
   * the flight and claiming agreement to the metre would misstate what is being checked. What
   * matters is that it stays under the worst measured case by less than the 10 % margin absorbs.
   */
  @Test
  void lunarInsertionDeltaV_matchesTheMeasuredArrival() {
    double dv = PropellantBudget.lunarInsertionDeltaV(400_000.0, 100_000.0);

    assertTrue(dv > 780.0 && dv < 840.0, () -> "expected ~821 m/s, got " + dv);
    double worstMeasured = 835.9;
    assertTrue(
        (worstMeasured - dv) / worstMeasured < 0.02,
        () -> "the closed form must stay within 2 % under L0's worst case, got " + dv);

    double excess = PropellantBudget.lunarArrivalExcessVelocity(400_000.0);
    assertTrue(excess > 800.0 && excess < 890.0, () -> "expected ~829 m/s, got " + excess);
  }

  /**
   * The non-obvious half: the insertion gets <b>cheaper</b> as the target orbit rises, because the
   * hyperbolic excess matters less where the Moon pulls less. The worst case of a wizard band is
   * therefore its floor, not its ceiling — which is what the orbiter's tank and engine are sized
   * against.
   */
  @Test
  void lunarInsertionDeltaV_fallsWithAltitude() {
    double low = PropellantBudget.lunarInsertionDeltaV(400_000.0, 50_000.0);
    double mid = PropellantBudget.lunarInsertionDeltaV(400_000.0, 100_000.0);
    double high = PropellantBudget.lunarInsertionDeltaV(400_000.0, 500_000.0);

    assertTrue(low > mid && mid > high, () -> low + " / " + mid + " / " + high);
    assertTrue(
        (low - high) / low > 0.05,
        () -> "the band must be worth more than 5 % end to end, got " + (low - high) / low);
  }

  @Test
  void theLunarInsertionLoad_fitsTheOrbitersTank() {
    double load =
        PropellantBudget.lunarInsertionLoad(
            Payloads.LUNAR_ORBITER, 2_000.0, PARKING_ALTITUDE, 100_000.0);

    assertTrue(
        load > 600.0 && load <= Payloads.LUNAR_ORBITER.propellantCapacity(),
        () -> "expected ~658 kg inside the 800 kg tank, got " + load);
  }

  /**
   * This load is refused where its siblings are clamped, because a clamped lunar insertion does not
   * capture at all: the spacecraft sails past the Moon, and there is no degraded mission to hand
   * back. The message names both figures, since it is what the wizard shows.
   */
  @Test
  void theLunarInsertionLoad_isRefusedWhenTheTankIsTooSmall() {
    IllegalArgumentException refused =
        assertThrows(
            IllegalArgumentException.class,
            () ->
                PropellantBudget.lunarInsertionLoad(
                    Payloads.LUNAR_ORBITER, 5_000.0, PARKING_ALTITUDE, 100_000.0));
    assertTrue(refused.getMessage().contains("800"), refused.getMessage());
    assertTrue(refused.getMessage().contains("LUNAR_ORBITER"), refused.getMessage());
  }

  @Test
  void theLunarInsertionLoad_isRefusedToAnInertPayload() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            PropellantBudget.lunarInsertionLoad(
                Payloads.LUNAR_PROBE, 2_000.0, PARKING_ALTITUDE, 100_000.0));
  }
}
