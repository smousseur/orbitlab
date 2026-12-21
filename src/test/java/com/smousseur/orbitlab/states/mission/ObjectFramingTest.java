package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.ephemeris.DebrisTrack;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/** How far an object is looked at from, and whether anything can be drawn around it. */
class ObjectFramingTest {

  private static final double METERS_PER_SOLAR_UNIT = 1e9;

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
  }

  private static ObjectFraming drawn(
      boolean bareSatellite, SolarSystemBody body, double altitudeMeters) {
    return drawn(bareSatellite, false, body, altitudeMeters);
  }

  private static ObjectFraming drawn(
      boolean bareSatellite, boolean besideAPiece, SolarSystemBody body, double altitudeMeters) {
    MissionEphemerisPoint point =
        new MissionEphemerisPoint(
            AbsoluteDate.J2000_EPOCH,
            new Vector3D(7e6, 0, 0),
            new Vector3D(0, 7_600, 0),
            "Coasting",
            false,
            2_000.0,
            altitudeMeters,
            TrajectoryArc.forBody(body));
    return new ObjectFraming(
        point,
        new Vector3f(),
        new Vector3f(),
        new ObjectFraming.Shape(null, true, false),
        bareSatellite,
        besideAPiece);
  }

  @Test
  void aSatelliteAloneIsLookedAtFromFortyMetresAndALauncherFromFarther() {
    assertEquals(
        40.0,
        drawn(true, SolarSystemBody.EARTH, 4e5).arrivalDistance() * METERS_PER_SOLAR_UNIT,
        0.01);
    assertEquals(
        350.0,
        drawn(false, SolarSystemBody.EARTH, 4e5).arrivalDistance() * METERS_PER_SOLAR_UNIT,
        0.1);
  }

  /** Half a metre a second apart, as a separation spring leaves them. */
  @Test
  void aStageIsBesideTheSatelliteUntilItHasDriftedAway() {
    AbsoluteDate release = AbsoluteDate.J2000_EPOCH;
    List<MissionEphemerisPoint> satellite = new ArrayList<>();
    List<MissionEphemerisPoint> stage = new ArrayList<>();
    for (int t = 0; t <= 600; t += 10) {
      Vector3D flown = new Vector3D(7e6, 7_600.0 * t, 0);
      satellite.add(sample(release.shiftedBy(t), flown));
      stage.add(sample(release.shiftedBy(t), flown.add(new Vector3D(0, -0.5 * t, 0))));
    }
    List<DebrisTrack> pieces =
        List.of(new DebrisTrack(new MissionEphemeris(stage), StageRole.UPPER, 1));

    assertTrue(MissionRenderer.isBesideAPiece(satellite.get(0), pieces, release));
    assertTrue(MissionRenderer.isBesideAPiece(satellite.get(6), pieces, release.shiftedBy(60)));
    assertFalse(MissionRenderer.isBesideAPiece(satellite.get(30), pieces, release.shiftedBy(300)));
    assertFalse(
        MissionRenderer.isBesideAPiece(satellite.get(0), pieces, release.shiftedBy(-1)),
        "not released yet");
  }

  private static MissionEphemerisPoint sample(AbsoluteDate date, Vector3D position) {
    return new MissionEphemerisPoint(
        date,
        position,
        new Vector3D(0, 7_600, 0),
        "Coasting",
        false,
        2_000.0,
        4e5,
        TrajectoryArc.earth());
  }

  @Test
  void nothingIsDrawnAroundASatelliteAloneOverTheAir() {
    assertTrue(drawn(true, SolarSystemBody.EARTH, 4e5).inEmptySpace());
    assertTrue(drawn(true, SolarSystemBody.MOON, 1e4).inEmptySpace());
    assertFalse(drawn(false, SolarSystemBody.EARTH, 4e5).inEmptySpace(), "a stage is there");
    assertFalse(drawn(true, true, SolarSystemBody.EARTH, 4e5).inEmptySpace(), "just released");
    assertFalse(drawn(true, SolarSystemBody.EARTH, 9e4).inEmptySpace(), "its plasma may be");
  }
}
