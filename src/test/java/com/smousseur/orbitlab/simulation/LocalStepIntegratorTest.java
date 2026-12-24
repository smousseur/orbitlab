package com.smousseur.orbitlab.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.flight.FlightContext;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.orbits.PositionAngleType;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;

/**
 * The step of a coast: how it grows with the distance to the central body, that a flown coast obeys
 * it, and that it costs no accuracy.
 */
class LocalStepIntegratorTest {

  private static final double EARTH_RADIUS = 6_378_136.3;
  private static final double MOON_RADIUS = 1_737_400.0;
  private static final double DAY = 86_400.0;

  /** Rounding left on a step length read back as a difference of dates (s). */
  private static final double STEP_ROUNDING = 1e-6;

  /** One integrator step, as flown. */
  private record Step(double startRadius, double seconds) {}

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
  }

  @Test
  void nearItsBody_aCoastKeepsTheCalibratedStep() {
    double earthMu = FlightContext.earth().gravity().mu();
    double moonMu = FlightContext.moon().gravity().mu();

    assertEquals(300.0, OrekitService.coastMaxStep(EARTH_RADIUS + 400e3, earthMu), 0.0);
    assertEquals(300.0, OrekitService.coastMaxStep(EARTH_RADIUS + 8_000e3, earthMu), 0.0);
    assertEquals(300.0, OrekitService.coastMaxStep(MOON_RADIUS + 100e3, moonMu), 0.0);
  }

  @Test
  void onAGeostationaryOrbit_aStepIsATenthOfARadian() {
    double siderealDay = 86_164.1;

    assertEquals(
        siderealDay / (2 * FastMath.PI) / 10,
        OrekitService.coastMaxStep(42_164_170.0, FlightContext.earth().gravity().mu()),
        1.0);
  }

  @Test
  void farFromItsBody_aCoastStopsGrowingAtOneHour() {
    double earthMu = FlightContext.earth().gravity().mu();

    assertEquals(3_600.0, OrekitService.coastMaxStep(100_000e3, earthMu), 0.0);
    assertEquals(3_600.0, OrekitService.coastMaxStep(384_400e3, earthMu), 0.0);
  }

  @Test
  void aTransferEllipse_isFlownWithinTheStepOfEachDistance() {
    SpacecraftState perigee =
        ellipse(FlightContext.earth(), EARTH_RADIUS + 400e3, 42_164e3, FastMath.toRadians(28.5));

    List<Step> steps = fly(FlightContext.earth(), OrekitService.COAST_MAX_STEP, perigee, DAY);

    assertWithinTheStepOfEachDistance(steps, FlightContext.earth());
    assertTrue(longest(steps) > 1_000.0, "the coast must take long steps near its apogee");
  }

  @Test
  void aCoastFlownBackwards_obeysTheSameSteps() {
    SpacecraftState perigee =
        ellipse(FlightContext.earth(), EARTH_RADIUS + 400e3, 42_164e3, FastMath.toRadians(28.5));

    List<Step> steps = fly(FlightContext.earth(), OrekitService.COAST_MAX_STEP, perigee, -DAY);

    assertWithinTheStepOfEachDistance(steps, FlightContext.earth());
    assertTrue(longest(steps) > 1_000.0, "the coast must take long steps near its apogee");
  }

  @Test
  void aPropagationThatMayBurn_keepsItsShortStepAtAnyAltitude() {
    SpacecraftState geostationary =
        ellipse(FlightContext.earth(), 42_164e3, 42_164e3, FastMath.toRadians(0.1));

    List<Step> steps =
        fly(FlightContext.earth(), OrekitService.SAFE_MAX_STEP, geostationary, DAY / 4);

    assertTrue(longest(steps) <= OrekitService.SAFE_MAX_STEP + STEP_ROUNDING);
  }

  /**
   * The case that separates this law from a looser one: in three days on this ellipse, a coast
   * strays 10 m from a short-step reference, with a flat 300 s as with the law. With a law two and
   * a half times looser it strays 45 m.
   */
  @Test
  void anEccentricLunarOrbit_losesNoAccuracy() {
    FlightContext moon = FlightContext.moon();
    SpacecraftState periapsis =
        ellipse(moon, MOON_RADIUS + 100e3, MOON_RADIUS + 10_000e3, FastMath.toRadians(90.0));

    List<Vector3D> coast = sample(moon, OrekitService.COAST_MAX_STEP, periapsis, 3 * DAY);
    List<Vector3D> reference = sample(moon, OrekitService.SAFE_MAX_STEP, periapsis, 3 * DAY);
    assertEquals(reference.size(), coast.size());

    double worst = 0.0;
    for (int i = 0; i < coast.size(); i++) {
      worst = FastMath.max(worst, coast.get(i).distance(reference.get(i)));
    }
    assertTrue(worst < 20.0, "strayed " + worst + " m from the short-step reference");
  }

  private static void assertWithinTheStepOfEachDistance(List<Step> steps, FlightContext context) {
    for (Step step : steps) {
      double allowed = OrekitService.coastMaxStep(step.startRadius(), context.gravity().mu());
      assertTrue(
          step.seconds() <= allowed + STEP_ROUNDING,
          () -> step.seconds() + " s flown from " + step.startRadius() + " m, allowed " + allowed);
    }
  }

  private static double longest(List<Step> steps) {
    return steps.stream().mapToDouble(Step::seconds).max().orElseThrow();
  }

  private static List<Step> fly(
      FlightContext context, double maxStep, SpacecraftState start, double duration) {
    List<Step> steps = new ArrayList<>();
    NumericalPropagator propagator = propagator(context, maxStep, start);
    propagator
        .getMultiplexer()
        .add(
            interpolator -> {
              SpacecraftState from = interpolator.getPreviousState();
              double seconds =
                  FastMath.abs(interpolator.getCurrentState().getDate().durationFrom(from));
              steps.add(new Step(from.getPosition().getNorm(), seconds));
            });
    propagator.propagate(start.getDate().shiftedBy(duration));
    return steps;
  }

  private static List<Vector3D> sample(
      FlightContext context, double maxStep, SpacecraftState start, double duration) {
    List<Vector3D> positions = new ArrayList<>();
    NumericalPropagator propagator = propagator(context, maxStep, start);
    propagator.getMultiplexer().add(600.0, state -> positions.add(state.getPosition()));
    propagator.propagate(start.getDate().shiftedBy(duration));
    return positions;
  }

  private static NumericalPropagator propagator(
      FlightContext context, double maxStep, SpacecraftState start) {
    NumericalPropagator propagator =
        OrekitService.get().createOptimizationPropagator(context, maxStep);
    propagator.setInitialState(start);
    return propagator;
  }

  private static SpacecraftState ellipse(
      FlightContext context, double periapsisRadius, double apoapsisRadius, double inclination) {
    double a = (periapsisRadius + apoapsisRadius) / 2;
    double e = (apoapsisRadius - periapsisRadius) / (apoapsisRadius + periapsisRadius);
    return new SpacecraftState(
            new KeplerianOrbit(
                a,
                e,
                inclination,
                0.0,
                0.0,
                0.0,
                PositionAngleType.TRUE,
                OrekitService.get().bodyCentredIcrfFrame(context.gravity().body()),
                new AbsoluteDate(2026, 12, 24, 0, 0, 0.0, TimeScalesFactory.getUTC()),
                context.gravity().mu()))
        .withMass(2_000.0);
  }
}
