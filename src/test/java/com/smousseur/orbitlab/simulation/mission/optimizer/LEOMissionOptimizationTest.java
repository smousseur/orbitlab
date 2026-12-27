package com.smousseur.orbitlab.simulation.mission.optimizer;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.operation.EarthOrbitMission;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@EnabledIfSystemProperty(named = "orbitlab.slowTests", matches = "true")
class LEOMissionOptimizationTest extends AbstractTrajectoryOptimizerTest {

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
  }

  @ParameterizedTest(name = "targetAltitude={0}m")
  @ValueSource(doubles = {300_000, 600_000, 800_000, 1_000_000})
  void testCircularMissions(double targetAltitude) {
    EarthOrbitMission mission = new EarthOrbitMission("LEO mission", targetAltitude);
    testMission(mission, targetAltitude, targetAltitude);
  }

  @ParameterizedTest(name = "perigee={0}m, apogee={1}m")
  @CsvSource({"300_000, 600_000", "600_000, 800_000", "200_000, 1_000_000"})
  void testEllipticMissions(double perigeeAltitude, double apogeeAltitude) {
    EarthOrbitMission mission =
        new EarthOrbitMission("LEO mission", perigeeAltitude, apogeeAltitude);
    testMission(mission, perigeeAltitude, apogeeAltitude);
  }

  @Test
  void testFalconHeavy() {
    EarthOrbitMission mission =
        new EarthOrbitMission(
            "Falcon Heavy",
            new LaunchConfiguration(
                Launchers.FALCON_HEAVY,
                new double[] {400_000, 200_000, 100_000},
                Spacecraft.LEGACY),
            400_000);
    testMission(mission, 400_000, 400_000);
  }

  /** What the wizard flies: every stage of the launcher full, under a 10 t satellite. */
  @Test
  @EnabledIfSystemProperty(named = "orbitlab.slowTests", matches = "true")
  void testFalconHeavyFullyLoaded() {
    Spacecraft payload = Payloads.EARTH_OBSERVATION_SAT.toSpacecraft(10_000, 0.0);
    EarthOrbitMission mission =
        new EarthOrbitMission(
            "Falcon Heavy (fully loaded)",
            LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, payload),
            400_000);

    testMission(mission, 400_000, 400_000);
  }
}
