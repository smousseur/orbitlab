package com.smousseur.orbitlab.simulation.mission.optimizer;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.operation.EarthOrbitMission;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionComputeResult;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentSequence;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.StagePropellant;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The Ariane 64 catalog entry flies a LEO mission, and stages where the model says it does.
 *
 * <p><b>This started as a measurement probe with no accuracy assertion</b>, because whether the
 * entry could close a mission at all was genuinely unknown. The spec recorded three admissible
 * outcomes, including "it does not close", and forbade inventing a tolerance before reading the
 * numbers.
 *
 * <p><b>It closes</b>, which was measured first on 2026-08-09. The assertions below are therefore
 * the ordinary house criterion, written after the fact on observed numbers rather than guessed
 * before them. The upper stage leaves full, as every stage of a mission does, and its engine lifts
 * it at a thrust-to-weight ratio under one half at the hand-over.
 */
@EnabledIfSystemProperty(named = "orbitlab.slowTests", matches = "true")
class Ariane64MissionTest extends AbstractTrajectoryOptimizerTest {

  private static final Logger logger = LogManager.getLogger(Ariane64MissionTest.class);

  private static final double TARGET_ALTITUDE = 400_000.0;

  /** The end of the thrust curve of the boosters, in seconds from lift-off. */
  private static final double BOOSTER_SEPARATION_S = 140.0;

  /**
   * The cut-off of the core of flight VA267, in seconds from lift-off. It keeps propellant aboard:
   * burning all it holds, it would run 12 s longer.
   */
  private static final double CORE_SEPARATION_S = 457.0;

  private static final double STAGING_TOLERANCE_S = 2.0;

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
  }

  @Test
  void ariane64_leo400km_insertsAndStagesWhereTheModelSaysItDoes() {
    // 20 t, measured rather than reasoned. At 5 t this launcher is so over-powered that the
    // optimizer stops igniting the upper stage at all (cost 300x acceptable); at 40 t — the ideal-
    // ΔV capacity §2.4 computes — it cannot make orbit and hands over on the re-entry floor. The
    // ideal figure ignores every loss the flight actually pays, so the flown capacity sits well
    // below it, and 20 t is where this profile behaves.
    Spacecraft payload = Payloads.EARTH_OBSERVATION_SAT.toSpacecraft(20_000, 0.0);
    EarthOrbitMission mission =
        new EarthOrbitMission(
            "Ariane 64",
            LaunchConfiguration.fullyLoaded(Launchers.ARIANE_64, payload),
            TARGET_ALTITUDE);

    // The flown-band criterion of every other LEO mission test, applied unchanged: a second
    // launcher earns no bespoke tolerance.
    MissionComputeResult result = testMission(mission, TARGET_ALTITUDE, TARGET_ALTITUDE);

    assertStagingInstant(result.ephemeris());
    logResiduals(result);
  }

  /**
   * Each stage hands over once it has burnt what it can, and that instant is a property of the
   * catalog figures alone. The separation phase opens on flame-out, so its first sample dates it.
   */
  private static void assertStagingInstant(MissionEphemeris ephemeris) {
    double boosters = instantOf(ephemeris, AscentSequence.BOOSTER_SEPARATION_NAME);
    double core = instantOf(ephemeris, AscentSequence.SEPARATION_NAME);

    logger.info(
        "[A64] boosters dry at T+{} s, core cut off at T+{} s — flight VA267 cuts its own at 457 s",
        boosters,
        core);
    Assertions.assertEquals(
        BOOSTER_SEPARATION_S,
        boosters,
        STAGING_TOLERANCE_S,
        "the boosters no longer run dry where the catalog figures put them");
    Assertions.assertEquals(
        CORE_SEPARATION_S,
        core,
        STAGING_TOLERANCE_S,
        "the core no longer cuts off when the one of flight VA267 does");
  }

  private static double instantOf(MissionEphemeris ephemeris, String stageName) {
    MissionEphemerisPoint liftOff = ephemeris.allPoints().getFirst();
    MissionEphemerisPoint point = firstPointOfStage(ephemeris, stageName);
    Assertions.assertNotNull(point, "no '" + stageName + "' samples: the ascent never got there");
    return point.time().durationFrom(liftOff.time());
  }

  /** Per-stage propellant left aboard: what the aggregation leaves on the table, in kilograms. */
  private static void logResiduals(MissionComputeResult result) {
    for (int stage = 0; stage < 3; stage++) {
      StagePropellant residual = result.performanceReport().residualForStage(stage).orElse(null);
      if (residual == null) {
        logger.info("[A64] Stage {}: no propellant split reported", stage);
        continue;
      }
      logger.info(
          "[A64] Stage {}: {} kg left of {} kg loaded ({}%)",
          stage, residual.residual(), residual.loaded(), 100.0 * residual.residualRatio());
    }
  }

  /**
   * The first sample tagged with the given stage, or {@code null} if the mission never got there.
   */
  private static MissionEphemerisPoint firstPointOfStage(
      MissionEphemeris ephemeris, String stageName) {
    for (MissionEphemerisPoint pt : ephemeris.allPoints()) {
      if (stageName.equals(pt.stageName())) {
        return pt;
      }
    }
    return null;
  }
}
