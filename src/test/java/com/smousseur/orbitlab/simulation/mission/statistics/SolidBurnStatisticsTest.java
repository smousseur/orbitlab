package com.smousseur.orbitlab.simulation.mission.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.StagingPlan;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrustCurve;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.models.earth.atmosphere.Atmosphere;
import org.orekit.models.earth.atmosphere.SimpleExponentialAtmosphere;
import org.orekit.time.AbsoluteDate;

/**
 * What the statistics read off engines that do not hold their thrust: solids burning 3 000 kg in
 * 100 s, from 60 kg/s down to nothing, beside a core burning a steady 10 kg/s at a better specific
 * impulse.
 */
class SolidBurnStatisticsTest {

  private static final double G0 = 9.80665;
  private static final double SOLID_ISP = 250.0;
  private static final double CORE_ISP = 400.0;
  private static final double EXIT_AREA = 0.2;

  private static final Vehicle STACK =
      new VehicleStack(
          List.of(
              new LaunchVehicle(
                  500.0,
                  3_000.0,
                  PropulsionSystem.solid(
                      SOLID_ISP,
                      3_000.0,
                      EXIT_AREA,
                      new ThrustCurve(new double[][] {{0, 2}, {100, 0}}))),
              new LaunchVehicle(
                  500.0, 4_000.0, new PropulsionSystem(CORE_ISP, 10.0 * CORE_ISP * G0)),
              new LaunchVehicle(200.0, 800.0, new PropulsionSystem(400.0, 8_000.0))),
          new StagingPlan(
              List.of(StageRole.BOOSTER, StageRole.CORE, StageRole.UPPER),
              new StagingPlan.ParallelBlock(0, false, ThrottleProgram.FULL_THRUST, 3_000.0, 2)));

  private static AbsoluteDate epoch;

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
    epoch = AbsoluteDate.J2000_EPOCH;
  }

  /** Each step delivers its velocity at the mix of the two exhausts it was flown at. */
  @Test
  void theVelocityDeliveredFollowsTheSpecificImpulseOfTheMoment() {
    double expected = 0.0;
    for (int t = 0; t < 100; t++) {
      double solid = 60.0 - 0.6 * (t + 0.5);
      double exhaust = G0 * (solid * SOLID_ISP + 10.0 * CORE_ISP) / (solid + 10.0);
      expected += exhaust * Math.log(mass(t) / mass(t + 1));
    }

    FlightStatistics flight = FlightStatistics.of(burn(0.0), STACK, null);

    assertEquals(expected, flight.deltaV(), 1e-6);
    assertEquals(1, flight.burns().size());
    assertEquals(100.0, flight.burns().get(0).seconds(), 1e-2);
  }

  /** The solids give twice their mean at ignition: 59.7 kg/s over the first second. */
  @Test
  void theThrustPeaksWhereTheCurveDoes() {
    FlightBurn burn = FlightStatistics.of(burn(0.0), STACK, null).burns().get(0);

    assertEquals(G0 * (59.7 * SOLID_ISP + 10.0 * CORE_ISP), burn.thrust(), 1e-6);
  }

  @Test
  void theAirTakesItsPressureOverTheNozzles() {
    Atmosphere air =
        new SimpleExponentialAtmosphere(GravitationalContext.earth().shape(), 1.225, 0.0, 8_000.0);

    double inVacuum = FlightStatistics.of(burn(0.0), STACK, null).burns().get(0).thrust();
    double inAir = FlightStatistics.of(burn(0.0), STACK, air).burns().get(0).thrust();

    assertEquals(101_325.0 * EXIT_AREA, inVacuum - inAir, 1e-6);
  }

  @Test
  void theTanksAreChargedAlongTheCurve() {
    FlightStatistics flight = FlightStatistics.of(burn(0.0), STACK, null);

    assertEquals(3_000.0, flight.tank(StageRole.BOOSTER).orElseThrow().burnt(), 1e-3);
    assertEquals(1_000.0, flight.tank(StageRole.CORE).orElseThrow().burnt(), 1e-3);
  }

  private static double mass(double t) {
    return 9_000.0 - (60.0 * t - 0.3 * t * t) - 10.0 * t;
  }

  private static MissionEphemeris burn(double altitude) {
    List<MissionEphemerisPoint> points = new ArrayList<>();
    for (int t = 0; t <= 100; t++) {
      points.add(at(t, true, altitude));
    }
    points.add(at(100, false, altitude));
    return new MissionEphemeris(points);
  }

  private static MissionEphemerisPoint at(double t, boolean propulsive, double altitude) {
    return new MissionEphemerisPoint(
        epoch.shiftedBy(t),
        new Vector3D(6_378_137.0 + altitude, 0.0, 0.0),
        new Vector3D(0.0, 500.0, 0.0),
        propulsive ? "Block" : "Coasting",
        propulsive,
        mass(t),
        altitude,
        TrajectoryArc.earth());
  }
}
