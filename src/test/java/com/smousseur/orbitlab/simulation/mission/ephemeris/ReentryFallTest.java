package com.smousseur.orbitlab.simulation.mission.ephemeris;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.disposal.DeorbitSequence;
import com.smousseur.orbitlab.simulation.mission.disposal.DeorbitTail;
import com.smousseur.orbitlab.simulation.mission.disposal.DisposalFixtures;
import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropellantBudget;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AerodynamicProperties;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.PayloadModel;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.PVCoordinates;

/**
 * The re-entry recipe on its own: from where a disposal tail ends, the payload falls to the
 * geodetic ground; from an orbit that cannot decay in time, the fall stops on its bound. The step
 * it is flown with depends on which of the two it is.
 */
class ReentryFallTest {

  /** The altitude below which the renderer reads a last sample as landed. */
  private static final double LANDED_ALTITUDE_METERS = 1000.0;

  /** The integrator max step of an object about to come down (s). */
  private static final double FALL_STEP_SECONDS = 15.0;

  private static final PayloadModel MODEL = Payloads.EARTH_OBSERVATION_SAT;

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  @Test
  void theFallFromATailEndReachesTheGround() {
    double dry = MODEL.defaultDryMass();
    double reserve =
        PropellantBudget.disposalReserveFor(
            MODEL, dry, 400_000.0, DeorbitTail.REENTRY_PERIGEE_ALTITUDE_M);
    Mission mission = DisposalFixtures.payloadMission(MODEL.toSpacecraft(dry, 0, reserve));
    SpacecraftState horizon = DisposalFixtures.orbitState(400_000.0, 400_000.0, 0.0, dry + reserve);
    DeorbitSequence sequence = new DeorbitTail().plan(horizon, mission);
    SpacecraftState start = sequence.finalState();
    double bound = start.getOrbit().getKeplerianPeriod();

    MissionEphemeris fall =
        ReentryFall.fly(
            start, MODEL.aerodynamics(), AtmosphereModel.NRLMSISE, bound, StageNames.REENTRY);

    assertTrue(fall.isComplete());
    assertTrue(
        fall.lastPoint().altitudeMeters() < LANDED_ALTITUDE_METERS,
        "last sample at " + fall.lastPoint().altitudeMeters() + " m");
    assertTrue(fall.endDate().durationFrom(start.getDate()) < bound, "landed within the bound");
    for (MissionEphemerisPoint point : fall.allPoints()) {
      assertEquals(StageNames.REENTRY, point.stageName());
      assertFalse(point.propulsive());
      assertEquals(start.getMass(), point.mass(), 0.0);
    }
  }

  @Test
  void aFallThatCannotLandStopsOnItsBound() {
    double mass = MODEL.defaultDryMass();
    SpacecraftState start = DisposalFixtures.orbitState(400_000.0, 400_000.0, 0.0, mass);
    double bound = start.getOrbit().getKeplerianPeriod();

    MissionEphemeris fall =
        ReentryFall.fly(
            start, MODEL.aerodynamics(), AtmosphereModel.NRLMSISE, bound, StageNames.REENTRY);

    assertTrue(fall.isComplete(), "reaching the bound is not a truncation");
    assertEquals(0.0, fall.endDate().durationFrom(start.getDate().shiftedBy(bound)), 1.0e-6);
    assertTrue(
        fall.lastPoint().altitudeMeters() > LANDED_ALTITUDE_METERS,
        "still in orbit at " + fall.lastPoint().altitudeMeters() + " m");
  }

  @Test
  void onlyAnObjectLeftInOrbitIsFlownAtTheStepOfACoast() {
    double mass = MODEL.defaultDryMass();

    assertEquals(
        OrekitService.COAST_MAX_STEP,
        ReentryFall.maxStepFor(DisposalFixtures.orbitState(400_000.0, 400_000.0, 0.0, mass)));
    assertEquals(
        OrekitService.COAST_MAX_STEP,
        ReentryFall.maxStepFor(DisposalFixtures.orbitState(201_000.0, 550_000.0, 0.0, mass)));
    assertEquals(
        FALL_STEP_SECONDS,
        ReentryFall.maxStepFor(DisposalFixtures.orbitState(199_000.0, 550_000.0, 0.0, mass)));
    assertEquals(FALL_STEP_SECONDS, ReentryFall.maxStepFor(climbingBooster()));
  }

  /**
   * Flown at the step of a coast, this booster still reaches the ground and nothing is thrown, but
   * it lands at 2 311 s instead of 2 403 s: only the landing date gives the error away.
   */
  @Test
  void aFastClimbingBoosterLandsWhenItShould() {
    SpacecraftState start = climbingBooster();

    MissionEphemeris fall =
        ReentryFall.fly(
            start,
            new AerodynamicProperties(10.5, 2.2),
            AtmosphereModel.NRLMSISE,
            20_000.0,
            StageNames.REENTRY);

    assertTrue(fall.isComplete());
    assertTrue(
        fall.lastPoint().altitudeMeters() < LANDED_ALTITUDE_METERS,
        "last sample at " + fall.lastPoint().altitudeMeters() + " m");
    assertEquals(2_403.0, fall.endDate().durationFrom(start.getDate()), 10.0);
  }

  /** A booster dropped at 63 km while climbing at 7 km/s, 40° above the horizontal. */
  private static SpacecraftState climbingBooster() {
    double speed = 7_000.0;
    double climb = FastMath.toRadians(40.0);
    return new SpacecraftState(
        new CartesianOrbit(
            new PVCoordinates(
                new Vector3D(6_441_136.3, 0.0, 0.0),
                new Vector3D(speed * FastMath.sin(climb), speed * FastMath.cos(climb), 0.0)),
            OrekitService.get().gcrf(),
            new AbsoluteDate(2026, 12, 24, 1, 14, 58.0, TimeScalesFactory.getUTC()),
            GravitationalContext.earth().mu()),
        13_000.0);
  }
}
