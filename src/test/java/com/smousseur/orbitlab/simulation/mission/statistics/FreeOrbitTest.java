package com.smousseur.orbitlab.simulation.mission.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.PVCoordinates;

/** The orbit a burn leaves the vehicle on, whatever it does next. */
class FreeOrbitTest {

  private static final double CUTOFF = 60.0;

  private static AbsoluteDate epoch;

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
    epoch = new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC());
  }

  /**
   * The page gives both figures: the orbit after the last burn, and the one the mission is judged
   * on. The field of the Earth moves the first by tens of kilometers within a revolution.
   */
  @Test
  void theOrbitAfterTheLastBurnIsTheOneTheVerdictMeasures() {
    assertSameOrbit(coastAfterABurn(GravitationalContext.earth(), 550_000.0, 1.0, 97.6));
    assertSameOrbit(coastAfterABurn(GravitationalContext.earth(), 300_000.0, 1.03, 5.3));
    assertSameOrbit(coastAfterABurn(GravitationalContext.moon(), 100_000.0, 1.0, 128.0));
  }

  /** To the bit: the page writes both, and a rounding would tell them apart. */
  @Test
  void theFinalOrbitIsGivenAsItIsJudged() {
    MissionEphemeris ephemeris =
        coastAfterABurn(GravitationalContext.earth(), 550_000.0, 1.0, 97.6);
    FlightStatistics flight = FlightStatistics.of(ephemeris, vehicle(), null);

    List<FreeOrbit> orbits = FreeOrbit.afterEachBurn(ephemeris, flight);

    FlownOrbit judged = flight.finalOrbit();
    assertEquals(
        List.of(
            new FreeOrbit(
                judged.body(),
                judged.lowestHeight(),
                judged.highestHeight(),
                judged.inclinationDeg())),
        orbits);
  }

  @Test
  void anOrbitThatIsNotFlownWholeIsStillGiven() {
    MissionEphemeris whole = coastAfterABurn(GravitationalContext.earth(), 550_000.0, 1.0, 97.6);
    MissionEphemeris cut = new MissionEphemeris(whole.allPoints().subList(0, 10));

    assertEquals(
        List.of(FreeOrbit.after(cut, CUTOFF)),
        FreeOrbit.afterEachBurn(cut, FlightStatistics.of(cut, vehicle(), null)));
  }

  @Test
  void theOrbitIsMeasuredWithoutBeingFlownWhole() {
    MissionEphemeris whole = coastAfterABurn(GravitationalContext.earth(), 550_000.0, 1.0, 97.6);
    MissionEphemeris cut = new MissionEphemeris(whole.allPoints().subList(0, 10));

    assertEquals(FreeOrbit.after(whole, CUTOFF), FreeOrbit.after(cut, CUTOFF));
  }

  @Test
  void anAscentThatFallsBackIsSuborbital() {
    FreeOrbit orbit =
        FreeOrbit.after(
            coastAfterABurn(GravitationalContext.earth(), 120_000.0, 0.95, 5.3), CUTOFF);

    assertTrue(orbit.isSuborbital());
    assertFalse(orbit.isOpen());
    assertTrue(orbit.lowestHeight() < -500_000.0, () -> "lowest " + orbit.lowestHeight());
    assertEquals(120_000.0, orbit.highestHeight(), 20_000.0);
    assertEquals(5.3, orbit.inclinationDeg(), 0.01);
  }

  @Test
  void aTrajectoryThatNeverComesBackIsOpen() {
    FreeOrbit orbit =
        FreeOrbit.after(
            coastAfterABurn(GravitationalContext.earth(), 400_000.0, 1.5, 28.5), CUTOFF);

    assertTrue(orbit.isOpen());
    assertFalse(orbit.isSuborbital());
    assertEquals(400_000.0, orbit.lowestHeight(), 1_000.0);
  }

  private static void assertSameOrbit(MissionEphemeris ephemeris) {
    FlownOrbit judged = FlightStatistics.of(ephemeris, vehicle(), null).finalOrbit();

    FreeOrbit after = FreeOrbit.after(ephemeris, CUTOFF);

    assertEquals(judged.body(), after.body());
    assertEquals(judged.lowestHeight(), after.lowestHeight(), 100.0);
    assertEquals(judged.highestHeight(), after.highestHeight(), 100.0);
    assertEquals(judged.inclinationDeg(), after.inclinationDeg(), 0.005);
  }

  /** A burn of a minute over which nothing moves, then two revolutions of the orbit it leaves. */
  private static MissionEphemeris coastAfterABurn(
      GravitationalContext context, double height, double speedRatio, double inclinationDeg) {
    double radius = context.equatorialRadius() + height;
    double inclination = FastMath.toRadians(inclinationDeg);
    double speed = speedRatio * FastMath.sqrt(context.mu() / radius);
    Vector3D position = new Vector3D(radius, 0.0, 0.0);
    Vector3D velocity =
        new Vector3D(0.0, speed * FastMath.cos(inclination), speed * FastMath.sin(inclination));
    TrajectoryArc arc = TrajectoryArc.of(context);
    List<MissionEphemerisPoint> points = new ArrayList<>();
    points.add(point(0.0, position, velocity, true, 1_010.0, arc));
    points.add(point(CUTOFF, position, velocity, true, 1_000.0, arc));

    NumericalPropagator propagator =
        OrekitService.get()
            .createOptimizationPropagator(new FlightContext(context), OrekitService.COAST_MAX_STEP);
    AbsoluteDate cutoff = epoch.shiftedBy(CUTOFF);
    propagator.setInitialState(
        new SpacecraftState(
                new CartesianOrbit(
                    new PVCoordinates(position, velocity),
                    context.inertialFrame(),
                    cutoff,
                    context.mu()))
            .withMass(1_000.0));
    propagator
        .getMultiplexer()
        .add(
            60.0,
            state ->
                points.add(
                    point(
                        CUTOFF + state.getDate().durationFrom(cutoff),
                        state.getPosition(),
                        state.getPVCoordinates().getVelocity(),
                        false,
                        1_000.0,
                        arc)));
    boolean falls = speedRatio < 1.0;
    propagator.propagate(cutoff.shiftedBy(falls ? 600.0 : 16_000.0));
    return new MissionEphemeris(points);
  }

  private static MissionEphemerisPoint point(
      double seconds,
      Vector3D position,
      Vector3D velocity,
      boolean propulsive,
      double mass,
      TrajectoryArc arc) {
    return new MissionEphemerisPoint(
        epoch.shiftedBy(seconds),
        position,
        velocity,
        propulsive ? "Burn" : "Coasting",
        propulsive,
        mass,
        position.getNorm() - 6_378_137.0,
        arc);
  }

  private static Vehicle vehicle() {
    return new LaunchVehicle(500.0, 510.0, new PropulsionSystem(300.0, 500.0));
  }
}
