package com.smousseur.orbitlab.simulation.mission.stage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.orbits.PositionAngleType;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;

/**
 * A satellite too heavy for its tank can empty it on one burn and enter the next stage with nothing
 * left. That stage plans a burn that lasts no time, hours ahead, and has to end all the same.
 */
class EmptyTankStageTest {
  private static final double DRY_MASS = 2_000.0;
  private static final double TARGET_ALTITUDE = 20_200_000.0;
  private static final double TARGET_INCLINATION = FastMath.toRadians(55.0);

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
  }

  static Stream<Named<MissionStage>> theStagesASatelliteFlies() {
    return Stream.<MissionStage>of(
            new AnalyticApogeeCircularizationStage(
                "Circularization", TARGET_ALTITUDE, TARGET_INCLINATION),
            new AnalyticTrimBurnStage("Trim", TARGET_ALTITUDE, TARGET_INCLINATION),
            new AnalyticPlaneTrimAtNodeStage("Plane trim", TARGET_INCLINATION))
        .map(stage -> Named.of(stage.getName(), stage));
  }

  @ParameterizedTest
  @MethodSource("theStagesASatelliteFlies")
  void aStageEnteredWithAnEmptyTank_endsWithoutBurning(MissionStage stage) throws Exception {
    Spacecraft satellite = Payloads.GEO_SAT.toSpacecraft(DRY_MASS, 1_241.0);
    SpacecraftState entry = orbitOffItsTarget().withMass(DRY_MASS);
    Mission mission = new SatelliteMission(entry, satellite, stage);

    // On a daemon thread, so that a stage that never ends cannot hold the test JVM.
    SpacecraftState exit =
        CompletableFuture.supplyAsync(() -> stage.propagateStandalone(entry, mission))
            .get(30, TimeUnit.SECONDS);

    assertEquals(DRY_MASS, exit.getMass(), 1e-6);
  }

  /** Low, eccentric and half a degree off its plane: every one of the stages has a burn to plan. */
  private static SpacecraftState orbitOffItsTarget() {
    return new SpacecraftState(
        new KeplerianOrbit(
            Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 19_800_000.0,
            0.02,
            TARGET_INCLINATION + FastMath.toRadians(0.5),
            0.0,
            0.0,
            1.0,
            PositionAngleType.TRUE,
            OrekitService.get().gcrf(),
            new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC()),
            Constants.WGS84_EARTH_MU));
  }

  /** A minimal mission: the stages read nothing else off it. */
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
