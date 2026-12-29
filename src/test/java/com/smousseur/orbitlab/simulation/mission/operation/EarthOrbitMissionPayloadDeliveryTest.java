package com.smousseur.orbitlab.simulation.mission.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import java.util.List;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.orbits.PositionAngleType;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;

/**
 * How a low orbit hands its payload over: one that carries usable propellant is dropped by the
 * upper stage once on its final orbit, with its own propellant untouched; an inert one keeps the
 * upper stage to the end.
 */
class EarthOrbitMissionPayloadDeliveryTest {

  private static final double TARGET_ALT = 400_000.0;
  private static final double CANAVERAL_LAT = 28.5;
  private static final double CANAVERAL_LON = -80.6;
  private static final double HEAVY_TARGET = 200_000.0;

  /** How far (m) the altitude flown may be from the target, as the mission grid judges it. */
  private static final double ALTITUDE_BAR = 7_500.0;

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
  }

  private static LaunchConfiguration with(Spacecraft payload) {
    return LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, payload);
  }

  private static Spacecraft propelledPayload() {
    return Payloads.EARTH_OBSERVATION_SAT.toSpacecraft(10_000, 50);
  }

  private static List<String> stageNames(EarthOrbitMission mission) {
    return mission.getStages().stream().map(MissionStage::getName).toList();
  }

  @Test
  void propelledPayloadIsReleasedOnceTheUpperStageHasTrimmedTheOrbit() {
    List<String> names =
        stageNames(new EarthOrbitMission("propelled", with(propelledPayload()), TARGET_ALT));

    assertTrue(
        names.contains(StageNames.UPPER_SEPARATION), () -> "expected an S2 separation: " + names);
    assertTrue(
        names.indexOf("Transfert") < names.indexOf("Trim")
            && names.indexOf("Trim") < names.indexOf(StageNames.UPPER_SEPARATION),
        () -> "Trim must sit between Transfert and the S2 separation: " + names);
  }

  @Test
  void inertPayloadKeepsTodaysChain() {
    List<String> names =
        stageNames(new EarthOrbitMission("inert", with(Spacecraft.LEGACY), TARGET_ALT));

    assertFalse(
        names.contains(StageNames.UPPER_SEPARATION),
        () -> "an inert LEO must not drop its upper stage: " + names);
    assertTrue(names.indexOf("Transfert") < names.indexOf("Trim"));
  }

  @Test
  void commandedPlaneTrimStaysOnTheUpperStageBeforeSeparation() {
    List<String> names =
        stageNames(
            new EarthOrbitMission(
                "polar",
                with(propelledPayload()),
                TARGET_ALT,
                TARGET_ALT,
                LaunchPlane.ofDegrees(90.0),
                CANAVERAL_LAT,
                CANAVERAL_LON,
                0.0));

    assertTrue(names.contains("Plane trim"), () -> "polar ascent should clean its plane: " + names);
    assertTrue(
        names.indexOf("Transfert") < names.indexOf("Plane trim")
            && names.indexOf("Plane trim") < names.indexOf("Trim")
            && names.indexOf("Trim") < names.indexOf(StageNames.UPPER_SEPARATION),
        () -> "order must be Transfert, Plane trim, Trim, S2 separation: " + names);
  }

  @Test
  void inertCommandedPlaneKeepsTodaysOrder() {
    List<String> names =
        stageNames(
            new EarthOrbitMission(
                "polar-inert",
                with(Spacecraft.LEGACY),
                TARGET_ALT,
                TARGET_ALT,
                LaunchPlane.ofDegrees(90.0),
                CANAVERAL_LAT,
                CANAVERAL_LON,
                0.0));

    assertFalse(names.contains(StageNames.UPPER_SEPARATION));
    assertEquals(
        List.of("Transfert", "Trim", "Plane trim"),
        names.stream().filter(n -> List.of("Transfert", "Trim", "Plane trim").contains(n)).toList(),
        () -> "inert order stays Transfert, Trim, Plane trim: " + names);
  }

  /**
   * A 50 t payload has 4 m/s aboard for a trim that takes 12. The transfer leaves it 20 km low, on
   * the orbit a Falcon Heavy flown from Canaveral reaches, with 15 t still in the upper stage.
   */
  @Test
  void aHeavyPayloadIsReleasedAtTheAltitudeItWasLaunchedFor() {
    Spacecraft payload = Payloads.EARTH_OBSERVATION_SAT.toSpacecraft(50_000, 100);
    EarthOrbitMission mission = new EarthOrbitMission("heavy", with(payload), HEAVY_TARGET);

    SpacecraftState state = leftLowByTheTransfer(payload.getMass() + 4_000 + 15_400);
    for (MissionStage stage : afterTheTransfer(mission)) {
      mission.setCurrentState(state);
      state = stage.propagateStandalone(state, mission);
    }

    double[] band = altitudeBandOfOneRevolution(state);
    assertEquals(HEAVY_TARGET, band[0], ALTITUDE_BAR, "lowest altitude");
    assertEquals(HEAVY_TARGET, band[1], ALTITUDE_BAR, "highest altitude");
    assertEquals(payload.getMass(), state.getMass(), 1e-6, "the payload keeps its propellant");
  }

  private static List<MissionStage> afterTheTransfer(EarthOrbitMission mission) {
    List<MissionStage> stages = mission.getStages();
    int transfer = stages.stream().map(MissionStage::getName).toList().indexOf("Transfert");
    return stages.subList(transfer + 1, stages.size() - 1);
  }

  private static SpacecraftState leftLowByTheTransfer(double mass) {
    double perigee = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 175_400.0;
    double apogee = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 194_900.0;
    return new SpacecraftState(
            new KeplerianOrbit(
                (perigee + apogee) / 2.0,
                (apogee - perigee) / (apogee + perigee),
                FastMath.toRadians(CANAVERAL_LAT),
                FastMath.toRadians(90.0),
                0.0,
                FastMath.toRadians(150.0),
                PositionAngleType.TRUE,
                OrekitService.get().gcrf(),
                new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC()),
                Constants.WGS84_EARTH_MU))
        .withMass(mass);
  }

  private static double[] altitudeBandOfOneRevolution(SpacecraftState start) {
    NumericalPropagator propagator =
        OrekitService.get()
            .createOptimizationPropagator(FlightContext.earth(), OrekitService.COAST_MAX_STEP);
    propagator.setInitialState(start);
    double[] band = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
    propagator.setStepHandler(
        30.0,
        state -> {
          double altitude = state.getPosition().getNorm() - Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
          band[0] = Math.min(band[0], altitude);
          band[1] = Math.max(band[1], altitude);
        });
    propagator.propagate(start.getDate().shiftedBy(start.getOrbit().getKeplerianPeriod()));
    return band;
  }
}
