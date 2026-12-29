package com.smousseur.orbitlab.simulation.mission.optimizer.problems;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.maneuver.GravityTurnManeuver;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentJettison;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentPropagation;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.ToDoubleFunction;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;

/** The grade of an ascent, on flights that are given instead of flown, and the box it searches. */
class GravityTurnProblemTest {

  private static final double EARTH_RADIUS = Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
  private static final double PRESSURE_LIMIT = 55_000.0;
  private static final double SIDE_LOAD_LIMIT = 2_000.0;
  private static final double DROPPED_STAGE_FLOOR = -50_000.0;

  /** Propellant every insertion leaves here, unless the test says otherwise (kg). */
  private static final double LEFT = 12_000.0;

  private static final double COST_OF_LEFT = -12.0;

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  @Test
  void anAscentIsWorthThePropellantItLeaves() {
    assertEquals(-12.0, costLeaving(12_000.0), 1e-12);
    assertEquals(-14.5, costLeaving(14_500.0), 1e-12);
    assertEquals(3.0, costLeaving(-3_000.0), 1e-12, "short of its orbit by 3 t");
  }

  // ── Dynamic pressure ───────────────────────────────────────────────────────

  @Test
  void pressureOverTheLimit_isChargedOnItsRelativeExcess() {
    assertEquals(2.0, costPeakingAt(1.01 * PRESSURE_LIMIT, PRESSURE_LIMIT) - COST_OF_LEFT, 1e-9);
    assertEquals(20.0, costPeakingAt(1.1 * PRESSURE_LIMIT, PRESSURE_LIMIT) - COST_OF_LEFT, 1e-9);
  }

  @Test
  void pressureUpToTheLimit_isChargedNothingAtAll() {
    assertEquals(COST_OF_LEFT, costPeakingAt(0.5 * PRESSURE_LIMIT, PRESSURE_LIMIT), 0.0);
    assertEquals(COST_OF_LEFT, costPeakingAt(PRESSURE_LIMIT, PRESSURE_LIMIT), 0.0);
  }

  @Test
  void aLauncherWithoutALimit_isNeverChargedForPressure() {
    assertEquals(COST_OF_LEFT, costPeakingAt(320_000.0, AscentProfile.NO_PRESSURE_LIMIT), 0.0);
  }

  // ── Side load ──────────────────────────────────────────────────────────────

  @Test
  void sideLoadOverTheLimit_isChargedOnItsRelativeExcess() {
    assertEquals(0.5, costOfSideLoad(1.01 * SIDE_LOAD_LIMIT, SIDE_LOAD_LIMIT) - COST_OF_LEFT, 1e-9);
    assertEquals(5.0, costOfSideLoad(1.1 * SIDE_LOAD_LIMIT, SIDE_LOAD_LIMIT) - COST_OF_LEFT, 1e-9);
  }

  @Test
  void sideLoadUpToTheLimit_isChargedNothingAtAll() {
    assertEquals(COST_OF_LEFT, costOfSideLoad(0.5 * SIDE_LOAD_LIMIT, SIDE_LOAD_LIMIT), 0.0);
    assertEquals(COST_OF_LEFT, costOfSideLoad(SIDE_LOAD_LIMIT, SIDE_LOAD_LIMIT), 0.0);
  }

  @Test
  void aLauncherWithoutASideLoadLimit_isNeverChargedForIt() {
    assertEquals(COST_OF_LEFT, costOfSideLoad(20_000.0, AscentProfile.NO_SIDE_LOAD_LIMIT), 0.0);
  }

  // ── Where the ascent ends ──────────────────────────────────────────────────

  @Test
  void anAscentEndingUnderTheFloor_isChargedForWhatItLacks() {
    assertEquals(COST_OF_LEFT, costEndingAt(110_000.0), 1e-6);
    assertEquals(COST_OF_LEFT + 5.0, costEndingAt(100_000.0), 1e-6);
  }

  @Test
  void anAscentEndingInTheAir_isAFailureFromWhichNothingIsFlown() {
    double cost = problem(flying(), NEVER_FLOWN).computeCost(after(94_000));

    assertTrue(cost > costOfAFailedInsertion(), "" + cost);
  }

  /** A propagation that fails hands back the state it was given. */
  @Test
  void anAscentThatWentNowhere_isAFailureFromWhichNothingIsFlown() {
    double cost = problem(flying(), NEVER_FLOWN).computeCost(state(300_000.0, 0.0));

    assertTrue(cost > costOfAFailedInsertion(), "" + cost);
  }

  @Test
  void anAscentNoInsertionIsPossibleFrom_costsMoreThanAnyOther() {
    double worstFlown = costLeaving(-100_000.0);

    assertTrue(costOfAFailedInsertion() > worstFlown, "" + worstFlown);
  }

  @Test
  void aStopIsNotAFailedInsertion() {
    GravityTurnProblem stopped =
        problem(
            flying(),
            handOff -> {
              throw new CancellationException();
            });

    assertThrows(CancellationException.class, () -> stopped.computeCost(after(200_000)));
  }

  // ── Dropped stages that are not meant to orbit ─────────────────────────────

  /** Perigees as deep as an Ariane 64 bound for 400 km drops its boosters and its core on. */
  @Test
  void stagesDroppedOnGroundIntersectingOrbits_areChargedNothingAtAll() {
    assertEquals(
        COST_OF_LEFT,
        costDropping(
            dropped(StageRole.BOOSTER, -5_760_000.0), dropped(StageRole.CORE, -1_905_000.0)),
        0.0);
  }

  @Test
  void aCoreDroppedInOrbit_isChargedOnItsPerigeeAboveTheFloor() {
    assertEquals(
        chargeFor(202_000.0),
        costDropping(dropped(StageRole.CORE, 202_000.0)) - COST_OF_LEFT,
        1e-6);
  }

  @Test
  void everyBoosterAndCoreLeftAboveTheFloor_isCharged() {
    assertEquals(
        chargeFor(-20_000.0) + chargeFor(202_000.0),
        costDropping(dropped(StageRole.BOOSTER, -20_000.0), dropped(StageRole.CORE, 202_000.0))
            - COST_OF_LEFT,
        1e-6);
  }

  @Test
  void aStageMeantToOrbit_isNeverCharged() {
    assertEquals(
        COST_OF_LEFT,
        costDropping(dropped(StageRole.UPPER, 202_000.0), dropped(StageRole.KICK, 202_000.0)),
        0.0);
  }

  // ── The search ─────────────────────────────────────────────────────────────

  /** What the early pitch is for: it fixes the turn made in the dense air, whatever is held. */
  @Test
  void theSameEarlyPitch_makesTheSameTurnInTheDenseAir() {
    double turnDuration = 134.0;
    for (double hold : new double[] {0.66, 0.8, 0.95}) {
      double[] variables =
          GravityTurnProblem.variables(new double[] {900.0, 1.17, hold}, turnDuration);

      assertEquals(900.0, variables[0], 0.0);
      assertEquals(hold, variables[2], 0.0);
      assertEquals(
          Math.exp(-1.17), hold * Math.pow(30.0 / turnDuration, variables[1]), 1e-12, "" + hold);
    }
  }

  @Test
  void anAscentTakesThreeVariables() {
    GravityTurnProblem problem = problem(flying(), handOff -> LEFT);

    assertEquals(GravityTurnProblem.VARIABLE_COUNT, problem.getLowerBounds().length);
    assertEquals(GravityTurnProblem.VARIABLE_COUNT, problem.getUpperBounds().length);
    assertEquals(
        GravityTurnProblem.VARIABLE_COUNT,
        GravityTurnProblem.variables(new double[] {900.0, 1.17, 0.8}, 134.0).length);
  }

  @Test
  void theMecoStaysBetweenTheFirstCoreCutoffAndAnEmptyUpperStage() {
    for (LauncherModel launcher : Launchers.all()) {
      GravityTurnManeuver maneuver = maneuverOf(launcher);
      GravityTurnProblem problem = problem(maneuver, flying(), handOff -> LEFT);

      assertEquals(maneuver.getStagingFloor(), problem.getLowerBounds()[0], 0.0);
      assertEquals(
          maneuver.getStagingCompleteTime() + maneuver.getUpperStageBurnCapacity(),
          problem.getUpperBounds()[0],
          0.0);
    }
  }

  /**
   * One rule dates the starts of every launcher: the best ascent is found wherever the ones
   * measured lie, from 3 to 80 percent of the burn of the upper stage and from 2 to 25° above the
   * horizon, without a flight out of the box.
   */
  @Test
  void theSearchFindsTheBestAscentOfEveryLauncher() {
    for (LauncherModel launcher : Launchers.all()) {
      GravityTurnManeuver maneuver = maneuverOf(launcher);
      for (double fraction : new double[] {0.03, 0.3, 0.8}) {
        for (double hold : new double[] {0.68, 0.96}) {
          double best =
              maneuver.getStagingCompleteTime() + fraction * maneuver.getUpperStageBurnCapacity();
          SyntheticAscent ascent = new SyntheticAscent(maneuver, best, 1.12, hold);
          GravityTurnProblem problem = problem(maneuver, ascent, ascent::left);

          double[] found = problem.optimizer(null).optimize().bestVariables();

          String label = launcher.id() + " at " + fraction + ", held at " + hold;
          assertEquals(best, found[0], 25.0, label);
          assertEquals(hold, found[2], 0.02, label);
          assertTrue(ascent.flown.size() <= 78, label + ", flights: " + ascent.flown.size());
          for (double[] variables : ascent.flown) {
            for (int i = 0; i < variables.length; i++) {
              assertTrue(variables[i] >= problem.getLowerBounds()[i], label + ", before the box");
              assertTrue(variables[i] <= problem.getUpperBounds()[i], label + ", after the box");
            }
          }
        }
      }
    }
  }

  /** A descent stays in the valley it starts in, so the starts have to tell which is the deeper. */
  @Test
  void ofTwoValleys_theDeeperIsFoundWhicheverItIs() {
    GravityTurnManeuver maneuver = maneuverOf(Launchers.FALCON_HEAVY);
    double burn = maneuver.getUpperStageBurnCapacity();
    double early = maneuver.getStagingCompleteTime() + 0.05 * burn;
    double late = maneuver.getStagingCompleteTime() + 0.5 * burn;

    for (double[] valleys : new double[][] {{early, late}, {late, early}}) {
      SyntheticAscent ascent = new SyntheticAscent(maneuver, valleys[0], 1.12, 0.9);
      SyntheticAscent shallower = new SyntheticAscent(maneuver, valleys[1], 1.12, 0.9);
      GravityTurnProblem problem =
          problem(
              maneuver,
              ascent,
              handOff ->
                  Math.max(ascent.left(handOff), shallower.leftBy(ascent.last.get()) - 1_000.0));

      double[] found = problem.optimizer(null).optimize().bestVariables();

      assertEquals(valleys[0], found[0], 25.0);
    }
  }

  /**
   * An ascent that loses 1 t for 100 s of MECO, 1 t for 0.05 of early pitch and 1 t for 0.05 of
   * hold, off its best.
   */
  private static final class SyntheticAscent implements AscentPropagation {
    final Queue<double[]> flown = new ConcurrentLinkedQueue<>();
    private final double turnDuration;
    private final double bestMeco;
    private final double bestEarlyPitch;
    private final double bestHold;
    private final ThreadLocal<double[]> last = new ThreadLocal<>();

    SyntheticAscent(
        GravityTurnManeuver maneuver, double bestMeco, double bestEarlyPitch, double bestHold) {
      this.turnDuration = maneuver.getBurn1Duration();
      this.bestMeco = bestMeco;
      this.bestEarlyPitch = bestEarlyPitch;
      this.bestHold = bestHold;
    }

    @Override
    public SpacecraftState propagate(SpacecraftState entryState, double[] variables) {
      flown.add(variables);
      last.set(variables);
      return after(200_000);
    }

    double left(SpacecraftState handOff) {
      return leftBy(last.get());
    }

    double leftBy(double[] variables) {
      double earlyPitch = -Math.log(variables[2] * Math.pow(30.0 / turnDuration, variables[1]));
      return LEFT
          - 1_000.0 * Math.pow((variables[0] - bestMeco) / 100.0, 2)
          - 1_000.0 * Math.pow((earlyPitch - bestEarlyPitch) / 0.05, 2)
          - 1_000.0 * Math.pow((variables[2] - bestHold) / 0.05, 2);
    }

    @Override
    public List<AscentJettison> lastJettisons() {
      return List.of();
    }

    @Override
    public double lastPeakDynamicPressure() {
      return 0.0;
    }

    @Override
    public double lastPeakSideLoad() {
      return 0.0;
    }
  }

  // ── Fixtures ───────────────────────────────────────────────────────────────

  /** A propagation that flies nothing and reports what it was given. */
  private record Recorded(List<AscentJettison> jettisons, double peak, double sideLoad)
      implements AscentPropagation {
    @Override
    public SpacecraftState propagate(SpacecraftState entryState, double[] variables) {
      return entryState;
    }

    @Override
    public List<AscentJettison> lastJettisons() {
      return jettisons;
    }

    @Override
    public double lastPeakDynamicPressure() {
      return peak;
    }

    @Override
    public double lastPeakSideLoad() {
      return sideLoad;
    }
  }

  private static AscentPropagation flying() {
    return new Recorded(List.of(), 0.0, 0.0);
  }

  private static GravityTurnProblem problem(
      AscentPropagation propagation, ToDoubleFunction<SpacecraftState> propellantLeft) {
    return problem(maneuverOf(Launchers.ARIANE_64), propagation, propellantLeft);
  }

  private static GravityTurnProblem problem(
      GravityTurnManeuver maneuver,
      AscentPropagation propagation,
      ToDoubleFunction<SpacecraftState> propellantLeft) {
    return new GravityTurnProblem(
        maneuver, entry(), propagation, propellantLeft, PRESSURE_LIMIT, SIDE_LOAD_LIMIT);
  }

  private static double costOf(
      AscentPropagation flown, double pressureLimit, double sideLoadLimit) {
    return new GravityTurnProblem(
            maneuverOf(Launchers.ARIANE_64),
            entry(),
            flown,
            handOff -> LEFT,
            pressureLimit,
            sideLoadLimit)
        .computeCost(after(200_000));
  }

  private static final ToDoubleFunction<SpacecraftState> NEVER_FLOWN =
      handOff -> {
        throw new AssertionError("an insertion was flown from a failed ascent");
      };

  private static double costLeaving(double kilograms) {
    return problem(flying(), handOff -> kilograms).computeCost(after(200_000));
  }

  private static double costPeakingAt(double peak, double limit) {
    return costOf(new Recorded(List.of(), peak, 0.0), limit, SIDE_LOAD_LIMIT);
  }

  private static double costOfSideLoad(double peak, double limit) {
    return costOf(new Recorded(List.of(), 0.0, peak), PRESSURE_LIMIT, limit);
  }

  private static double costEndingAt(double altitude) {
    return problem(flying(), handOff -> LEFT).computeCost(after(altitude));
  }

  private static double costDropping(AscentJettison... jettisons) {
    return problem(new Recorded(List.of(jettisons), 0.0, 0.0), handOff -> LEFT)
        .computeCost(after(200_000));
  }

  private static double costOfAFailedInsertion() {
    return problem(
            flying(),
            handOff -> {
              throw new IllegalStateException("no insertion");
            })
        .computeCost(after(200_000));
  }

  private static double chargeFor(double perigeeAltitude) {
    return 100.0 * Math.pow((perigeeAltitude - DROPPED_STAGE_FLOOR) / 200_000.0, 2);
  }

  /** A stage dropped at the apogee of a {@code perigeeAltitude} x 386 km orbit. */
  private static AscentJettison dropped(StageRole role, double perigeeAltitude) {
    double apogee = EARTH_RADIUS + 386_000.0;
    double semiMajorAxis = 0.5 * (EARTH_RADIUS + perigeeAltitude + apogee);
    double speed = Math.sqrt(Constants.WGS84_EARTH_MU * (2.0 / apogee - 1.0 / semiMajorAxis));
    return new AscentJettison(role, state(apogee, speed, 150.0));
  }

  private static SpacecraftState entry() {
    return state(1_000.0, 0.0);
  }

  /** The end of an ascent at the given altitude, 400 s after its entry. */
  private static SpacecraftState after(double altitude) {
    return state(altitude, 400.0);
  }

  private static SpacecraftState state(double altitude, double seconds) {
    double radius = EARTH_RADIUS + altitude;
    return state(radius, Math.sqrt(Constants.WGS84_EARTH_MU / radius), seconds);
  }

  private static SpacecraftState state(double radius, double speed, double seconds) {
    return new SpacecraftState(
            new CartesianOrbit(
                new PVCoordinates(new Vector3D(radius, 0, 0), new Vector3D(0, speed, 0)),
                OrekitService.get().gcrf(),
                AbsoluteDate.J2000_EPOCH.shiftedBy(seconds),
                Constants.WGS84_EARTH_MU))
        .withMass(20_000);
  }

  private static GravityTurnManeuver maneuverOf(LauncherModel launcher) {
    Vehicle vehicle = LaunchConfiguration.fullyLoaded(launcher, Spacecraft.LEGACY).toVehicleStack();
    return new GravityTurnManeuver(
        vehicle, vehicle.getMass(), 0.05, Math.PI / 2, 5.0, FlightContext.earth());
  }
}
