package com.smousseur.orbitlab.simulation.mission.planner;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizableMissionStage;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/** Whether a computation searches its stages or flies the solutions it was given. */
class MissionPlanOptimizerTest {

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  @Test
  void aMissionWithoutSolutionsIsSearched() {
    assertNull(planner(lowOrbit()).solutionsToReplay());
  }

  @Test
  void theSolutionsOfItsCompositionAreFlownInstead() {
    MissionEntry entry = lowOrbit();
    MissionSolutions solutions = solutionsOf(entry);
    entry.setPendingSolutions(solutions);

    assertSame(solutions, planner(entry).solutionsToReplay());
  }

  /** One stage solved and another not would fly a trajectory nobody computed. */
  @Test
  void solutionsOfAnotherCompositionAreDroppedWhole() {
    MissionEntry entry = lowOrbit();
    Map<String, double[]> vectors = new HashMap<>(solutionsOf(entry).vectors());
    vectors.put("a stage gone", new double[] {1.0});
    entry.setPendingSolutions(new MissionSolutions(vectors));

    assertNull(planner(entry).solutionsToReplay());
  }

  private static MissionPlanOptimizer planner(MissionEntry entry) {
    return new MissionPlanOptimizer(entry, AbsoluteDate.J2000_EPOCH);
  }

  private static MissionEntry lowOrbit() {
    return new MissionEntry(MissionFactory.specFromWizardValues(lowOrbitValues(), MissionType.LEO));
  }

  private static MissionSolutions solutionsOf(MissionEntry entry) {
    Map<String, double[]> vectors = new HashMap<>();
    for (MissionStage stage : entry.mission().getStages()) {
      if (stage instanceof OptimizableMissionStage<?> optimizable) {
        vectors.put(optimizable.optimizationKey(), new double[optimizable.variableCount()]);
      }
    }
    return new MissionSolutions(vectors);
  }

  private static Map<String, Object> lowOrbitValues() {
    Map<String, Object> values = new HashMap<>();
    values.put("MISSION_NAME", "Low orbit");
    values.put("LAUNCH_SITE_LAT", 5.23);
    values.put("LAUNCH_SITE_LONG", -52.77);
    values.put("LAUNCH_SITE_ALT", 0.0);
    values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
    values.put("PAYLOAD_TYPE", "EARTH_OBS_SAT");
    values.put("PAYLOAD_MASS", 10_000.0);
    values.put("LEO_PERIGEE_ALT", 400.0);
    values.put("LEO_APOGEE_ALT", 400.0);
    return values;
  }
}
