package com.smousseur.orbitlab.simulation.mission.stage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.operation.MissionComposer;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;
import org.orekit.utils.TimeStampedPVCoordinates;

/**
 * What the transfer to a low orbit does with a hand-over that is <b>still climbing</b>, which is
 * how every ascent of the catalogue hands over. The zero-tolerance gates never see one: their
 * frozen ascent reaches this stage on the way down.
 *
 * <p>Unless a test says otherwise, the hand-over is a flown one, its altitude and its two velocity
 * components taken in its own plane and laid on the equator, so that the transfer has no plane to
 * change.
 */
class AnalyticHohmannTransferStageTest {

  private static final PropulsionSystem FALCON_UPPER = new PropulsionSystem(348, 981_000);
  private static final PropulsionSystem ARIANE_UPPER = new PropulsionSystem(457, 180_000);
  private static final double UPPER_DRY_MASS = 4_000;

  /**
   * How far (km) the transfer may leave each apsis from its target: the final trim that follows it
   * takes the rest.
   */
  private static final double APSIS_BAR_KM = 2.0;

  /**
   * The same (km) for the perigee of a vehicle that was inserted first, then lowered: it arrives
   * about 16 km under, half a revolution or more after the insertion set it.
   */
  private static final double INSERTED_PERIGEE_BAR_KM = 20.0;

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  /** An upper stage and what it carries, weighing {@code mass} with {@code fuel} aboard. */
  private static VehicleStack stack(PropulsionSystem upper, double mass, double fuel) {
    double payloadMass = mass - fuel - UPPER_DRY_MASS;
    return new VehicleStack(
        List.of(
            new LaunchVehicle(UPPER_DRY_MASS, 107_500, fuel, upper),
            new Spacecraft(payloadMass, payloadMass, 0, new PropulsionSystem(320, 400))));
  }

  /** Position on +X, velocity in the XY plane: {@code vRad} points up, {@code vTan} eastwards. */
  private static SpacecraftState handOver(
      double altitude, double vRad, double vTan, VehicleStack stack) {
    double r = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + altitude;
    return new SpacecraftState(
            new CartesianOrbit(
                new PVCoordinates(new Vector3D(r, 0, 0), new Vector3D(vRad, vTan, 0)),
                OrekitService.get().gcrf(),
                AbsoluteDate.J2000_EPOCH,
                Constants.WGS84_EARTH_MU))
        .withMass(stack.getMass());
  }

  private static SpacecraftState transfer(
      double perigeeKm, double apogeeKm, SpacecraftState handOver, VehicleStack stack) {
    Mission mission =
        new Mission("transfer test", stack, List.of(), null) {
          @Override
          public SpacecraftState getInitialState(AbsoluteDate initialDate) {
            return null;
          }
        };
    return new AnalyticHohmannTransferStage("Transfer", perigeeKm * 1000.0, apogeeKm * 1000.0, 0.0)
        .propagateStandalone(handOver, mission);
  }

  private static double perigeeKm(SpacecraftState state) {
    KeplerianOrbit orbit = new KeplerianOrbit(state.getOrbit());
    return (orbit.getA() * (1 - orbit.getE()) - Constants.WGS84_EARTH_EQUATORIAL_RADIUS) / 1000.0;
  }

  private static double apogeeKm(SpacecraftState state) {
    KeplerianOrbit orbit = new KeplerianOrbit(state.getOrbit());
    return (orbit.getA() * (1 + orbit.getE()) - Constants.WGS84_EARTH_EQUATORIAL_RADIUS) / 1000.0;
  }

  private static void assertBurntBelow(double limit, SpacecraftState from, SpacecraftState to) {
    double burnt = from.getMass() - to.getMass();
    assertTrue(burnt < limit, () -> "burnt " + Math.round(burnt) + " kg, over " + limit + " kg");
  }

  /**
   * <b>The climb is kept, not cancelled.</b> A first burn that leaves the velocity level throws
   * away the 886 m/s this Falcon Heavy still climbs at: 5 822 kg burnt for 550 km, against 3 483
   * when the burn leaves it climbing.
   */
  @ParameterizedTest(name = "{0} x {1} km")
  @CsvSource({"550, 550", "300, 1000"})
  void aClimbingHandOverKeepsItsClimb(double perigee, double apogee) {
    VehicleStack stack = stack(FALCON_UPPER, 20_276, 6_199);
    SpacecraftState handOver = handOver(116_418, 886.1, 7_413.8, stack);

    SpacecraftState arrived = transfer(perigee, apogee, handOver, stack);

    assertEquals(perigee, perigeeKm(arrived), APSIS_BAR_KM, "perigee on the target");
    assertEquals(apogee, apogeeKm(arrived), APSIS_BAR_KM, "apogee on the target");
    assertBurntBelow(4_000, handOver, arrived);
  }

  /**
   * <b>The heading that costs least is neither of the two obvious ones.</b> This Ariane 64 hands
   * over 60 km under its target, on an orbit whose perigee is still far underground. Burning level
   * takes 2 052 kg; burning along the velocity takes 3 011, because the apogee comes too soon and
   * leaves the whole insertion to the second burn. In between, it takes 1 609.
   */
  @Test
  void theFirstBurnTakesTheHeadingThatCostsLeast() {
    VehicleStack stack = stack(ARIANE_UPPER, 22_766, 6_690);
    SpacecraftState handOver = handOver(489_218, 341.9, 7_399.6, stack);

    SpacecraftState arrived = transfer(550, 550, handOver, stack);

    assertEquals(550, perigeeKm(arrived), APSIS_BAR_KM, "perigee on the target");
    assertEquals(550, apogeeKm(arrived), APSIS_BAR_KM, "apogee on the target");
    assertBurntBelow(1_800, handOver, arrived);
  }

  /**
   * <b>Too close under the target to finish the first burn, the insertion waits for the
   * apoapsis.</b> This Ariane 64 is 3.5 km under a 400 km orbit and climbs at 224 m/s. Inserting at
   * once, over four minutes of that climb, threw the apogee to 4 594 km and burnt 14 298 kg;
   * centred on the apoapsis, the same insertion takes 5 749.
   */
  @Test
  void anInsertionStillClimbingWaitsForTheApoapsis() {
    VehicleStack stack = stack(ARIANE_UPPER, 32_587, 16_510);
    SpacecraftState handOver = handOver(396_545, 224.2, 6_813.3, stack);

    SpacecraftState arrived = transfer(400, 400, handOver, stack);

    assertEquals(400, apogeeKm(arrived), APSIS_BAR_KM, "apogee on the target");
    assertEquals(400, perigeeKm(arrived), INSERTED_PERIGEE_BAR_KM, "perigee near the target");
    assertBurntBelow(7_000, handOver, arrived);
  }

  /**
   * <b>A climb that overshoots the target whatever the first burn does is inserted too.</b> Twenty
   * kilometres under a 550 km orbit and rising at 900 m/s, the vehicle peaks far above it: aiming
   * the apogee ever lower ended under the vehicle itself, and left 588 x 664 km.
   */
  @Test
  void aClimbNoFirstBurnCanHoldUnderTheTargetIsInserted() {
    VehicleStack stack = stack(ARIANE_UPPER, 24_000, 10_000);
    SpacecraftState handOver = handOver(530_000, 900, 7_580, stack);

    SpacecraftState arrived = transfer(550, 550, handOver, stack);

    assertEquals(550, perigeeKm(arrived), INSERTED_PERIGEE_BAR_KM, "perigee near the target");
    assertEquals(550, apogeeKm(arrived), APSIS_BAR_KM, "apogee on the target");
  }

  /**
   * <b>An insertion that empties the stage is flown, not thrown.</b> The propellant sizing reads a
   * dry stage as a load to raise; an exception ends the whole computation instead, which is how
   * every Ariane 64 mission to 200 km failed.
   */
  @Test
  void anInsertionThatEmptiesTheStageHandsOverADryStage() {
    VehicleStack stack = stack(ARIANE_UPPER, 21_000, 4_923);
    SpacecraftState handOver = handOver(345_996, 276.5, 6_073.8, stack);

    SpacecraftState arrived = transfer(200, 200, handOver, stack);

    assertEquals(stack.dryMass(), arrived.getMass(), 1.0, "every kilogram aboard was burnt");
  }

  /**
   * <b>An insertion that reaches the target is the whole plan.</b> Handed over level with its
   * target, the vehicle leaves its insertion on 551 x 553 km for 550: there is no apogee left to
   * raise, and none ahead to find. That is the final trim's work, not a failure.
   */
  @Test
  void anInsertionThatReachesTheTargetNeedsNoTransfer() {
    VehicleStack stack = stack(ARIANE_UPPER, 24_000, 10_000);
    SpacecraftState handOver = handOver(550_200, 20, 7_560, stack);

    SpacecraftState arrived = transfer(550, 550, handOver, stack);

    assertEquals(550, perigeeKm(arrived), 5, "perigee within the trim's reach");
    assertEquals(550, apogeeKm(arrived), 5, "apogee within the trim's reach");
  }

  /**
   * <b>An inserted orbit so close to circular that it shows no apogee ahead is still finished.</b>
   * Both hand over a few kilometres under 550 km, already on the way down. The first, an Ariane 64
   * carrying 15 t, leaves its insertion on 543 x 585 km, whose apogee is lowered; the second on 540
   * x 550 km, which the final trim takes as it is.
   */
  @ParameterizedTest(name = "{0} m, {1} m/s down")
  @CsvSource({"545277, 97.7, 7418.9, 30577, 9477", "542000, 60, 7560, 24000, 10000"})
  void anInsertedOrbitWithNoClearApogeeIsStillFinished(
      double altitude, double descent, double vTan, double mass, double fuel) {
    VehicleStack stack = stack(ARIANE_UPPER, mass, fuel);
    SpacecraftState handOver = handOver(altitude, -descent, vTan, stack);

    SpacecraftState arrived = transfer(550, 550, handOver, stack);

    assertEquals(550, perigeeKm(arrived), INSERTED_PERIGEE_BAR_KM, "perigee near the target");
    assertEquals(550, apogeeKm(arrived), 5, "apogee on the target");
  }

  /**
   * <b>The search for the apogee stops at it.</b> The hand-over of the Falcon Heavy polar mission
   * from Tanegashima, at full precision and through the atmosphere. Kept climbing, the vehicle
   * coasts to its apogee on an orbit whose perigee is underground; a search that flies on past that
   * apogee flies the re-entry too, and the density model throws on the way down.
   */
  @Test
  void theApogeeSearchDoesNotFlyTheReEntryThatFollows() {
    Mission mission =
        MissionComposer.compose(
            MissionFactory.specFromWizardValues(tanegashimaPolar(), MissionType.LEO),
            OptimizationType.FAST);
    MissionStage transfer =
        mission.getStages().stream()
            .filter(AnalyticHohmannTransferStage.class::isInstance)
            .findFirst()
            .orElseThrow();
    SpacecraftState handOver =
        new SpacecraftState(
                new CartesianOrbit(
                    new TimeStampedPVCoordinates(
                        new AbsoluteDate(
                            "2026-01-01T12:03:48.872735361237715776", TimeScalesFactory.getUTC()),
                        new Vector3D(3224195.3458351716, 4234922.938898129, 3719177.49223952),
                        new Vector3D(-2509.120727081161, -2534.5063212239147, 6582.279261321599)),
                    OrekitService.get().gcrf(),
                    Constants.WGS84_EARTH_MU))
            .withMass(26221.745196557433);

    SpacecraftState arrived = transfer.propagateStandalone(handOver, mission);

    assertEquals(550, perigeeKm(arrived), 15, "perigee on the target, the plane trim aside");
    assertEquals(550, apogeeKm(arrived), 15, "apogee on the target, the plane trim aside");
    assertBurntBelow(6_000, handOver, arrived);
  }

  private static Map<String, Object> tanegashimaPolar() {
    Map<String, Object> values = new HashMap<>();
    values.put("MISSION_NAME", "hand-over");
    values.put("LAUNCH_SITE_LAT", 30.4);
    values.put("LAUNCH_SITE_LONG", 130.97);
    values.put("LAUNCH_SITE_ALT", 16.0);
    values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
    values.put("PAYLOAD_TYPE", Payloads.EARTH_OBSERVATION_SAT.id());
    values.put("PAYLOAD_MASS", 10_000.0);
    values.put("LEO_PERIGEE_ALT", 550.0);
    values.put("LEO_APOGEE_ALT", 550.0);
    values.put("DEORBIT", false);
    values.put("TARGET_INCLINATION", 90.0);
    return values;
  }
}
