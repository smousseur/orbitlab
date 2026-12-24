package com.smousseur.orbitlab.simulation.mission.stage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropellantBudget;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import java.util.List;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.orekit.forces.maneuvers.ConstantThrustManeuver;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.orbits.PositionAngleType;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;

/**
 * A satellite of a few tonnes circularizes on 400 N, which takes hours. Flown in one burn over a
 * long arc of the orbit, that wastes more propellant than the budget holds in reserve and misses
 * the orbit; the stage therefore splits it over several apogees.
 */
class AnalyticApogeeCircularizationStageTest {
  private static final double EARTH_RADIUS = Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
  private static final double PARKING_ALTITUDE = 400_000.0;
  private static final double KOUROU_LATITUDE_DEG = 5.236;

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
  }

  /** The propellant is the one the wizard loads: the satellite must not live off a fuller tank. */
  @ParameterizedTest(name = "{0} km, {1} kg, {2}° to {3}°")
  @CsvSource({
    "20200, 2000, 55, 55",
    "20200, 3000, 55, 55",
    "8063, 2000, 55, 55",
    "35786, 1500, 45.9, 0",
    "35786, 2000, 28.5, 0",
    "35786, 2000, 5.236, 0"
  })
  void theBudgetedPropellant_reachesTheOrbitAndLeavesSome(
      double altitudeKm, double dryMass, double launchInclinationDeg, double targetInclinationDeg) {
    double altitude = altitudeKm * 1_000.0;
    Spacecraft satellite =
        budgetedSatellite(dryMass, altitude, launchInclinationDeg - targetInclinationDeg);
    SpacecraftState entry = transferOrbit(altitude, launchInclinationDeg, satellite.getMass());

    SpacecraftState arrival =
        circularizeAndTrim(entry, satellite, altitude, FastMath.toRadians(targetInclinationDeg));

    assertOnOrbit(altitude, arrival);
    assertTrue(arrival.getMass() > dryMass + 0.02 * satellite.propellantLoad(), "propellant left");
  }

  /**
   * Transfer orbits as the injection leaves them, their osculating apogee above the target at
   * perigee. On these the search for the last burn never converges, and its last try is hundreds of
   * kilometers off.
   */
  @ParameterizedTest(name = "{0} km, {1} kg, apogee {2} km above")
  @CsvSource({"10000, 3000, 35", "14000, 2750, 45", "17000, 3200, 50"})
  void aSearchThatNeverConverges_fliesItsClosestTry(
      double altitudeKm, double dryMass, double apogeeExcessKm) {
    double altitude = altitudeKm * 1_000.0;
    Spacecraft satellite = budgetedSatellite(dryMass, altitude, 0.0);
    SpacecraftState entry =
        transferOrbit(altitude + apogeeExcessKm * 1_000.0, 55.0, satellite.getMass());

    SpacecraftState arrival =
        circularizeAndTrim(entry, satellite, altitude, FastMath.toRadians(55.0));

    assertOnOrbit(altitude, arrival);
  }

  @ParameterizedTest(name = "{0} km, {1} kg")
  @CsvSource({"20200, 1000, 1", "20200, 2000, 2", "20200, 3000, 3", "8063, 2000, 3"})
  void theLongerTheArc_theMoreApogeesItTakes(double altitudeKm, double dryMass, int burnCount) {
    double altitude = altitudeKm * 1_000.0;
    Spacecraft satellite = budgetedSatellite(dryMass, altitude, 0.0);

    List<ConstantThrustManeuver> burns = plannedBurns(altitude, 55.0, 55.0, satellite);

    assertEquals(burnCount, burns.size());
  }

  /** Each more apogee delays the arrival by half a day or so: a burn that closes stays single. */
  @Test
  void aGeostationarySatelliteFromKourou_burnsOnce() {
    double altitude = 35_786_000.0;
    Spacecraft fullTank = Payloads.GEO_SAT.toSpacecraft(2_000.0, 2_000.0);

    assertEquals(1, plannedBurns(altitude, KOUROU_LATITUDE_DEG, 0.0, fullTank).size());
  }

  @Test
  void theBurnsOfASplit_areAnOrbitApart() {
    double altitude = 20_200_000.0;
    Spacecraft satellite = budgetedSatellite(3_000.0, altitude, 0.0);

    List<ConstantThrustManeuver> burns = plannedBurns(altitude, 55.0, 55.0, satellite);

    assertEquals(3, burns.size());
    double transferPeriod =
        transferOrbit(altitude, 55.0, satellite.getMass()).getOrbit().getKeplerianPeriod();
    for (int i = 1; i < burns.size(); i++) {
      double apart = middleOf(burns.get(i)).durationFrom(middleOf(burns.get(i - 1)));
      assertTrue(apart > transferPeriod, () -> "burns " + apart + " s apart");
    }
  }

  private static SpacecraftState circularizeAndTrim(
      SpacecraftState entry, Spacecraft satellite, double altitude, double targetInclination) {
    SpacecraftState state = entry;
    for (MissionStage stage :
        List.of(
            new AnalyticApogeeCircularizationStage("Circularization", altitude, targetInclination),
            new AnalyticTrimBurnStage("Trim", altitude, targetInclination))) {
      state = stage.propagateStandalone(state, new SatelliteMission(state, satellite, stage));
    }
    return state;
  }

  private static void assertOnOrbit(double altitude, SpacecraftState state) {
    KeplerianOrbit orbit = new KeplerianOrbit(state.getOrbit());
    double perigee = orbit.getA() * (1.0 - orbit.getE()) - EARTH_RADIUS;
    double apogee = orbit.getA() * (1.0 + orbit.getE()) - EARTH_RADIUS;
    assertEquals(altitude, perigee, 30_000.0, "perigee");
    assertEquals(altitude, apogee, 30_000.0, "apogee");
  }

  private static AbsoluteDate middleOf(ConstantThrustManeuver burn) {
    return burn.getStartDate().shiftedBy(burn.getDuration() / 2.0);
  }

  private static List<ConstantThrustManeuver> plannedBurns(
      double altitude,
      double launchInclinationDeg,
      double targetInclinationDeg,
      Spacecraft satellite) {
    SpacecraftState entry = transferOrbit(altitude, launchInclinationDeg, satellite.getMass());
    MissionStage stage =
        new AnalyticApogeeCircularizationStage(
            "Circularization", altitude, FastMath.toRadians(targetInclinationDeg));
    Mission mission = new SatelliteMission(entry, satellite, stage);
    mission.setCurrentState(entry);
    NumericalPropagator propagator =
        OrekitService.get()
            .createOptimizationPropagator(FlightContext.earth(), OrekitService.COAST_MAX_STEP);
    stage.configure(propagator, mission);
    return propagator.getAllForceModels().stream()
        .filter(ConstantThrustManeuver.class::isInstance)
        .map(ConstantThrustManeuver.class::cast)
        .toList();
  }

  private static Spacecraft budgetedSatellite(
      double dryMass, double altitude, double planeChangeDeg) {
    PropellantBudget.SizedLoads loads =
        PropellantBudget.loadsForHighOrbit(
            Launchers.ARIANE_64,
            Payloads.GEO_SAT,
            dryMass,
            PARKING_ALTITUDE,
            altitude,
            KOUROU_LATITUDE_DEG,
            planeChangeDeg,
            FastMath.PI / 2.0);
    return Payloads.GEO_SAT.toSpacecraft(dryMass, loads.payloadLoad());
  }

  /** The orbit the upper stage leaves the satellite on: its apogee is at the ascending node. */
  private static SpacecraftState transferOrbit(
      double apogeeAltitude, double inclinationDeg, double mass) {
    double perigee = EARTH_RADIUS + PARKING_ALTITUDE;
    double apogee = EARTH_RADIUS + apogeeAltitude;
    return new SpacecraftState(
            new KeplerianOrbit(
                (perigee + apogee) / 2.0,
                (apogee - perigee) / (apogee + perigee),
                FastMath.toRadians(inclinationDeg),
                FastMath.PI,
                0.0,
                0.0,
                PositionAngleType.TRUE,
                OrekitService.get().gcrf(),
                new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC()),
                Constants.WGS84_EARTH_MU))
        .withMass(mass);
  }

  /** A minimal mission: the stage reads nothing else off it. */
  private static final class SatelliteMission extends Mission {
    private final SpacecraftState initial;

    private SatelliteMission(SpacecraftState initial, Spacecraft satellite, MissionStage stage) {
      super("satellite", new VehicleStack(List.of(satellite)), List.of(stage), null);
      this.initial = initial;
    }

    @Override
    public SpacecraftState getInitialState(AbsoluteDate initialDate) {
      return initial;
    }
  }
}
