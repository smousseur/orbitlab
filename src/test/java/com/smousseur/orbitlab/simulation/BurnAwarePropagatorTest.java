package com.smousseur.orbitlab.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.flight.FlightContext;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.hipparchus.CalculusFieldElement;
import org.hipparchus.geometry.euclidean.threed.FieldVector3D;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.attitudes.FrameAlignedProvider;
import org.orekit.forces.ForceModel;
import org.orekit.forces.maneuvers.ConstantThrustManeuver;
import org.orekit.forces.maneuvers.Maneuver;
import org.orekit.forces.maneuvers.propulsion.BasicConstantThrustPropulsionModel;
import org.orekit.forces.maneuvers.trigger.DateBasedManeuverTriggers;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.orbits.PositionAngleType;
import org.orekit.propagation.FieldSpacecraftState;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;
import org.orekit.utils.ParameterDriver;

/**
 * The step of a propagation that both coasts and burns: long while it coasts, short from an
 * ignition to its cutoff, and never long enough at an ignition to empty the stage in one try.
 */
class BurnAwarePropagatorTest {

  private static final double EARTH_RADIUS = 6_378_136.3;

  /** From the perigee of {@link #transferOrbit} to its apogee, a little over five hours (s). */
  private static final double HALF_PERIOD = 18_925.0;

  /** Shorter than {@link OrekitService#SAFE_MAX_STEP}, as a light stage asks for (s). */
  private static final double BURN_STEP = 12.0;

  private static final double MASS = 16_000.0;

  /** Rounding left on a step length read back as a difference of dates (s). */
  private static final double STEP_ROUNDING = 1e-6;

  /** One integrator step, as flown, in seconds from the start of the flight. */
  private record Step(double start, double end, double startRadius) {
    double seconds() {
      return end - start;
    }
  }

  private record Burn(double start, double duration, double thrust, double isp) {
    double end() {
      return start + duration;
    }

    /** Whether any part of the step is flown with the engine on. */
    boolean covers(Step step) {
      return step.end() > start + STEP_ROUNDING && step.start() < end() - STEP_ROUNDING;
    }
  }

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
  }

  @Test
  void aCoastTowardsABurn_takesTheStepsOfACoast() {
    Burn atApogee = new Burn(HALF_PERIOD, 600.0, 30_000.0, 320.0);

    List<Step> steps = fly(atApogee.end(), atApogee);

    List<Step> coast = only(steps, step -> step.end() <= HALF_PERIOD + STEP_ROUNDING);
    assertTrue(longest(coast) > 1_000.0, "longest coasting step " + longest(coast) + " s");
    assertWithinTheStepOfACoast(coast);
    assertTrue(longest(only(steps, atApogee::covers)) <= BURN_STEP + STEP_ROUNDING);
  }

  /**
   * Read on the dates the forces are evaluated at, not on the steps flown: an ignition always cuts
   * the step it falls in, so the flown steps look right even when the integrator tried one that
   * reached a quarter of an hour past it.
   */
  @Test
  void beforeAnIgnition_noStepIsTriedPastTheFirstStepOfTheBurn() {
    Burn atApogee = new Burn(HALF_PERIOD, 600.0, 30_000.0, 320.0);
    SpacecraftState perigee = transferOrbit();
    NumericalPropagator propagator = burnAware(BURN_STEP, perigee, atApogee);
    EvaluationDates coasting = new EvaluationDates(perigee.getDate());
    propagator.addForceModel(coasting);

    propagator.propagate(perigee.getDate().shiftedBy(atApogee.end()));

    double furthest = coasting.dates.stream().mapToDouble(Double::doubleValue).max().orElseThrow();
    assertTrue(furthest >= HALF_PERIOD, "the coast must be evaluated up to the ignition");
    assertTrue(
        furthest <= HALF_PERIOD + BURN_STEP + STEP_ROUNDING,
        "evaluated " + (furthest - HALF_PERIOD) + " s past the ignition before it was seen");
  }

  /**
   * The failure the short step exists for. This stage would empty in 56 s: a step of the coast
   * before it, a quarter of an hour, asks for a negative mass as soon as the engine fires.
   *
   * <p>The flight goes on past the cutoff: one that ended there would have its last steps cut to
   * the length of the burn, and would pass whatever the step allowed.
   */
  @Test
  void anAlmostEmptyStage_ignitesAfterALongCoast() {
    double thrust = 981_000.0;
    double isp = 348.0;
    double floor = 1_600.0;
    Burn atApogee = new Burn(HALF_PERIOD, 50.0, thrust, isp);
    double burnStep =
        OrekitService.burnLimitedMaxStep(new OrekitService.BurnSpec(thrust, isp, floor));
    SpacecraftState perigee = transferOrbit();

    SpacecraftState emptied =
        burnAware(burnStep, perigee, atApogee)
            .propagate(perigee.getDate().shiftedBy(atApogee.end() + 3_600.0));

    double burned = 50.0 * thrust / (isp * Constants.G0_STANDARD_GRAVITY);
    assertEquals(MASS - burned, emptied.getMass(), 0.1);
  }

  /**
   * A millisecond is the smallest step the integrator accepts, and what a rounded date leaves of it
   * is often shorter. Ten cutoffs, since only some of them round that way.
   */
  @Test
  void aBurnAMillisecondBehindAnother_isFlown() {
    double flow = 30_000.0 / (320.0 * Constants.G0_STANDARD_GRAVITY);
    SpacecraftState perigee = transferOrbit();

    for (int i = 0; i < 10; i++) {
      Burn first = new Burn(500.0, 60.0 + 0.1 * i, 30_000.0, 320.0);
      Burn second = new Burn(first.end() + 1.0e-3, 60.0, 30_000.0, 320.0);

      SpacecraftState end =
          burnAware(BURN_STEP, perigee, first, second)
              .propagate(perigee.getDate().shiftedBy(second.end() + 600.0));

      assertEquals(MASS - (first.duration() + 60.0) * flow, end.getMass(), 0.1);
    }
  }

  @Test
  void betweenTwoBurns_theStepGrowsAgain() {
    Burn atPerigee = new Burn(0.001, 120.0, 30_000.0, 320.0);
    Burn atApogee = new Burn(HALF_PERIOD, 600.0, 30_000.0, 320.0);

    List<Step> steps = fly(atApogee.end(), atPerigee, atApogee);

    List<Step> between =
        only(
            steps,
            step ->
                step.start() >= atPerigee.end() - STEP_ROUNDING
                    && step.end() <= atApogee.start() + STEP_ROUNDING);
    assertTrue(longest(between) > 1_000.0, "longest coasting step " + longest(between) + " s");
    assertTrue(longest(only(steps, atPerigee::covers)) <= BURN_STEP + STEP_ROUNDING);
    assertTrue(longest(only(steps, atApogee::covers)) <= BURN_STEP + STEP_ROUNDING);
  }

  /** The integrator counts its time from the start of each leg, a burn is dated in the absolute. */
  @Test
  void aSecondLeg_keepsTheDatesOfTheBurns() {
    Burn atApogee = new Burn(HALF_PERIOD, 600.0, 30_000.0, 320.0);
    SpacecraftState perigee = transferOrbit();
    NumericalPropagator propagator = burnAware(BURN_STEP, perigee, atApogee);
    propagator.propagate(perigee.getDate().shiftedBy(7_200.0));

    List<Step> steps = record(propagator, perigee.getDate(), atApogee.end());

    List<Step> coast = only(steps, step -> step.end() <= HALF_PERIOD + STEP_ROUNDING);
    assertTrue(longest(coast) > 1_000.0, "longest coasting step " + longest(coast) + " s");
    assertTrue(longest(only(steps, atApogee::covers)) <= BURN_STEP + STEP_ROUNDING);
  }

  /** Nothing tells when such a maneuver ignites, so no step may be a long one. */
  @Test
  void aManeuverOfAnotherKind_keepsTheShortStepAllAlong() {
    SpacecraftState perigee = transferOrbit();
    NumericalPropagator propagator = burnAware(BURN_STEP, perigee);
    propagator.addForceModel(
        new Maneuver(
            null,
            new DateBasedManeuverTriggers(perigee.getDate().shiftedBy(HALF_PERIOD), 600.0),
            new BasicConstantThrustPropulsionModel(30_000.0, 320.0, Vector3D.PLUS_I, "other")));

    List<Step> steps = record(propagator, perigee.getDate(), HALF_PERIOD + 600.0);

    assertTrue(longest(steps) <= BURN_STEP + STEP_ROUNDING);
  }

  @Test
  void aTransferBetweenTwoBurns_losesNoAccuracy() {
    Burn atPerigee = new Burn(0.001, 120.0, 30_000.0, 320.0);
    Burn atApogee = new Burn(HALF_PERIOD, 600.0, 30_000.0, 320.0);
    SpacecraftState perigee = transferOrbit();
    AbsoluteDate end = perigee.getDate().shiftedBy(atApogee.end());

    SpacecraftState flown = burnAware(BURN_STEP, perigee, atPerigee, atApogee).propagate(end);
    SpacecraftState reference =
        with(
                OrekitService.get().createOptimizationPropagator(FlightContext.earth(), BURN_STEP),
                perigee,
                atPerigee,
                atApogee)
            .propagate(end);

    double strayed = flown.getPosition().distance(reference.getPosition());
    assertTrue(strayed < 5.0, "strayed " + strayed + " m from the short-step reference");
  }

  /** Three hours of a 400 N engine around the apogee, the kind of burn that stands for a coast. */
  @Test
  void aSlowBurnAtTheStepOfACoast_losesNoAccuracy() {
    Burn aroundApogee = new Burn(HALF_PERIOD - 5_400.0, 10_800.0, 400.0, 320.0);
    double slowStep =
        OrekitService.burnAwareMaxStep(new OrekitService.BurnSpec(400.0, 320.0, 2_000.0));
    SpacecraftState perigee = transferOrbit().withMass(4_000.0);
    AbsoluteDate end = perigee.getDate().shiftedBy(aroundApogee.end());

    List<Step> steps =
        record(burnAware(slowStep, perigee, aroundApogee), perigee.getDate(), aroundApogee.end());
    SpacecraftState flown = burnAware(slowStep, perigee, aroundApogee).propagate(end);
    SpacecraftState reference =
        with(
                OrekitService.get().createOptimizationPropagator(FlightContext.earth(), BURN_STEP),
                perigee,
                aroundApogee)
            .propagate(end);

    double longestBurning = longest(only(steps, aroundApogee::covers));
    assertEquals(OrekitService.COAST_MAX_STEP, longestBurning, STEP_ROUNDING);
    double strayed = flown.getPosition().distance(reference.getPosition());
    assertTrue(strayed < 5.0, "strayed " + strayed + " m from the short-step reference");
  }

  private static void assertWithinTheStepOfACoast(List<Step> steps) {
    double mu = FlightContext.earth().gravity().mu();
    for (Step step : steps) {
      double allowed = OrekitService.coastMaxStep(step.startRadius(), mu);
      assertTrue(
          step.seconds() <= allowed + STEP_ROUNDING,
          () -> step.seconds() + " s flown from " + step.startRadius() + " m, allowed " + allowed);
    }
  }

  private static List<Step> only(List<Step> steps, Predicate<Step> kept) {
    List<Step> selection = steps.stream().filter(kept).toList();
    assertFalse(selection.isEmpty(), "no step flown in that part of the flight");
    return selection;
  }

  private static double longest(List<Step> steps) {
    return steps.stream().mapToDouble(Step::seconds).max().orElseThrow();
  }

  private static List<Step> fly(double duration, Burn... burns) {
    SpacecraftState perigee = transferOrbit();
    return record(burnAware(BURN_STEP, perigee, burns), perigee.getDate(), duration);
  }

  private static List<Step> record(
      NumericalPropagator propagator, AbsoluteDate origin, double until) {
    List<Step> steps = new ArrayList<>();
    propagator
        .getMultiplexer()
        .add(
            interpolator -> {
              SpacecraftState from = interpolator.getPreviousState();
              steps.add(
                  new Step(
                      from.getDate().durationFrom(origin),
                      interpolator.getCurrentState().getDate().durationFrom(origin),
                      from.getPosition().getNorm()));
            });
    propagator.propagate(origin.shiftedBy(until));
    return steps;
  }

  private static NumericalPropagator burnAware(
      double burnStep, SpacecraftState start, Burn... burns) {
    return with(
        OrekitService.get().createBurnAwarePropagator(FlightContext.earth(), burnStep),
        start,
        burns);
  }

  private static NumericalPropagator with(
      NumericalPropagator propagator, SpacecraftState start, Burn... burns) {
    propagator.setInitialState(start);
    Vector3D alongPerigeeVelocity = start.getPVCoordinates().getVelocity().normalize();
    FrameAlignedProvider attitude =
        new FrameAlignedProvider(
            new Rotation(alongPerigeeVelocity, Vector3D.PLUS_I), start.getFrame());
    for (Burn burn : burns) {
      propagator.addForceModel(
          new ConstantThrustManeuver(
              start.getDate().shiftedBy(burn.start()),
              burn.duration(),
              burn.thrust(),
              burn.isp(),
              attitude,
              Vector3D.PLUS_I));
    }
    return propagator;
  }

  /** A geostationary transfer orbit, taken at its perigee. */
  private static SpacecraftState transferOrbit() {
    double perigee = EARTH_RADIUS + 400e3;
    double apogee = 42_164e3;
    return new SpacecraftState(
            new KeplerianOrbit(
                (perigee + apogee) / 2,
                (apogee - perigee) / (apogee + perigee),
                FastMath.toRadians(28.5),
                0.0,
                0.0,
                0.0,
                PositionAngleType.TRUE,
                OrekitService.get().gcrf(),
                new AbsoluteDate(2026, 12, 24, 0, 0, 0.0, TimeScalesFactory.getUTC()),
                FlightContext.earth().gravity().mu()))
        .withMass(MASS);
  }

  /** A force that pushes nothing and notes when it was asked, as long as no propellant is gone. */
  private static final class EvaluationDates implements ForceModel {
    private final AbsoluteDate origin;
    private final List<Double> dates = new ArrayList<>();

    private EvaluationDates(AbsoluteDate origin) {
      this.origin = origin;
    }

    @Override
    public boolean dependsOnPositionOnly() {
      return false;
    }

    @Override
    public Vector3D acceleration(SpacecraftState state, double[] parameters) {
      if (state.getMass() == MASS) {
        dates.add(state.getDate().durationFrom(origin));
      }
      return Vector3D.ZERO;
    }

    @Override
    public <T extends CalculusFieldElement<T>> FieldVector3D<T> acceleration(
        FieldSpacecraftState<T> state, T[] parameters) {
      throw new UnsupportedOperationException("not flown with derivatives");
    }

    @Override
    public List<ParameterDriver> getParametersDrivers() {
      return List.of();
    }
  }
}
