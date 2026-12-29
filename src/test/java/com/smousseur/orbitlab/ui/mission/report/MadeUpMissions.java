package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.operation.NodeBranch;
import com.smousseur.orbitlab.simulation.mission.statistics.FlownOrbit;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import org.hipparchus.util.FastMath;

/** Computed missions made up for the tests of the mission window, one for each thing it can say. */
public final class MadeUpMissions {

  private MadeUpMissions() {}

  /** Reaches 399.7 x 400.3 km for 400 asked, on an inclination nobody asked for. */
  public static MissionEntry lowOrbit() {
    return computed(MadeUpFlight.lowOrbit(400_000.0, 400_000.0), MadeUpFlight.lowOrbitFlight());
  }

  /** Reaches 35 784.8 x 35 789.4 km for 35 786 asked, on the equator. */
  public static MissionEntry geostationary() {
    return computed(MadeUpFlight.geostationary("GEO-001"), new MadeUpFlight());
  }

  /** Passes at 100.9 km of the Moon for 100 asked. */
  public static MissionEntry flyby() {
    return computed(MadeUpFlight.flyby(), MadeUpFlight.flybyFlight());
  }

  /** Reaches 99.7 x 100.0 km around the Moon for 100 asked. */
  public static MissionEntry lunarOrbit() {
    return computed(MadeUpFlight.lunarOrbit(), MadeUpFlight.lunarOrbitFlight());
  }

  /** Reaches its orbit too late to fly it whole. */
  public static MissionEntry cutTooSoon() {
    MadeUpFlight flight = new MadeUpFlight();
    flight.orbit = null;
    flight.cut = true;
    return computed(MadeUpFlight.geostationary("GEO-001"), flight);
  }

  /** Never comes near the Moon. */
  public static MissionEntry lostFlyby() {
    MadeUpFlight flight = MadeUpFlight.flybyFlight();
    flight.approach = null;
    return computed(MadeUpFlight.flyby(), flight);
  }

  /** Everything a mission can be judged on, and misses: no other fills the window as much. */
  public static MissionEntry wrongInEveryWay() {
    MissionSpec.EarthOrbit asked = (MissionSpec.EarthOrbit) MadeUpFlight.deorbited();
    MadeUpFlight flight = MadeUpFlight.deorbitedFlight();
    flight.complete = false;
    flight.orbit =
        new FlownOrbit(
            SolarSystemBody.EARTH,
            7_000.6,
            5_550.0,
            -35_416_300.0,
            35_416_300.0,
            -35_416_300.0,
            35_416_300.0,
            128.123,
            359.99);
    flight.endAltitude = 35_416_300.0;
    return computed(
        new MissionSpec.EarthOrbit(
            asked.name(),
            new LaunchConfiguration(
                Launchers.FALCON_HEAVY,
                Launchers.FALCON_HEAVY.fullLoads(),
                Payloads.EARTH_OBSERVATION_SAT.toSpacecraft(1_000.0, 50.0, 100.0)),
            asked.perigeeAltitude(),
            asked.apogeeAltitude(),
            FastMath.toRadians(51.6),
            NodeBranch.ASCENDING,
            120.0,
            asked.siteName(),
            asked.latitude(),
            asked.longitude(),
            asked.altitude(),
            asked.horizon(),
            asked.atmosphere()),
        flight);
  }

  /** Was computed, but its flight could not be read. */
  public static MissionEntry unreadable() {
    MissionEntry entry = lowOrbit();
    entry.setFlightStatistics(null);
    return entry;
  }

  private static MissionEntry computed(MissionSpec spec, MadeUpFlight flight) {
    MissionEntry entry = new MissionEntry(spec);
    entry.setFlightStatistics(flight.statistics());
    entry.mission().setStatus(MissionStatus.READY);
    return entry;
  }
}
