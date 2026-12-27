package com.smousseur.orbitlab.simulation.mission.planner;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.orekit.time.AbsoluteDate;

/** Which planner a computation picks. The flights those planners pay for are the slow part. */
class MissionPlanOptimizerTest {

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  /**
   * <b>An Earth orbit is flown once.</b> Its launcher leaves full, so there is no load to look for:
   * each flight spent looking for one cost the mission another search of its ascent.
   */
  @ParameterizedTest
  @EnumSource(
      value = OptimizationType.class,
      names = {"FAST", "BALANCED"})
  void anEarthOrbitIsFlownOnce(OptimizationType mode) {
    MissionEntry entry =
        new MissionEntry(MissionFactory.specFromWizardValues(lowOrbitValues(), MissionType.LEO));
    entry.setOptimizationType(mode);

    MissionPlanner planner = new MissionPlanOptimizer(entry, AbsoluteDate.J2000_EPOCH).planner();

    assertInstanceOf(FixedLoadPlanner.class, planner);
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
