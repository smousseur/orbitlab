package com.smousseur.orbitlab.simulation.mission.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Where the optimization mode changes the stages of a mission, and where it does not. */
class MissionComposerModeTest {

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
  }

  @ParameterizedTest
  @CsvSource({"400, 400, true", "400, 2000, true", "2000, 2000, true", "400, 2001, false"})
  void anEarthOrbitHasAnOptimizedTransferUpTo2000Kilometres(
      double perigeeKm, double apogeeKm, boolean expected) {
    assertOptimizedTransfer(
        expected, spec(MissionType.LEO, "ARIANE_64", "EARTH_OBS_SAT", perigeeKm, apogeeKm));
  }

  @Test
  void aGeostationaryOrLunarMissionHasNone() {
    for (MissionType type :
        List.of(MissionType.GEO, MissionType.LUNAR_FLYBY, MissionType.LUNAR_ORBIT)) {
      assertOptimizedTransfer(false, spec(type, "FALCON_HEAVY", "GEO_SAT", 400, 400));
    }
  }

  /** Asks the question, and compares the stages it is about. */
  private static void assertOptimizedTransfer(boolean expected, MissionSpec spec) {
    assertEquals(expected, MissionComposer.hasOptimizedTransfer(spec));
    assertEquals(
        expected,
        !chain(spec, OptimizationType.FAST).equals(chain(spec, OptimizationType.BALANCED)));
  }

  private static List<String> chain(MissionSpec spec, OptimizationType mode) {
    return MissionComposer.compose(spec, mode).getStages().stream()
        .map(stage -> stage.getClass().getSimpleName() + " " + stage.getName())
        .toList();
  }

  private static MissionSpec spec(
      MissionType type, String launcher, String payload, double perigeeKm, double apogeeKm) {
    Map<String, Object> values = new HashMap<>();
    values.put("MISSION_NAME", "Composed mission");
    values.put("LAUNCH_SITE_LAT", 5.236);
    values.put("LAUNCH_SITE_LONG", -52.769);
    values.put("LAUNCH_SITE_ALT", 14.0);
    values.put("LAUNCHER_TYPE", launcher);
    values.put("PAYLOAD_TYPE", payload);
    values.put("PAYLOAD_MASS", 2_000.0);
    values.put("LEO_PERIGEE_ALT", perigeeKm);
    values.put("LEO_APOGEE_ALT", apogeeKm);
    values.put("GTO_PARKING_ALT", 300.0);
    values.put("LUNAR_PERILUNE_ALT", 200.0);
    values.put("LUNAR_ORBIT_ALT", 200.0);
    return MissionFactory.specFromWizardValues(values, type);
  }
}
