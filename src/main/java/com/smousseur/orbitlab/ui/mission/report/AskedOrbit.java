package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.operation.MissionComposer;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;

/** The orbits a mission was asked for, as the tiles recall them under the ones that were flown. */
final class AskedOrbit {

  private AskedOrbit() {}

  /**
   * The orbit the flight is judged on.
   *
   * @param spec the mission
   * @return its altitude, or both when they differ
   */
  static String finalOrbitOf(MissionSpec spec) {
    return switch (spec) {
      case MissionSpec.EarthOrbit orbit -> inWords(orbit.perigeeAltitude(), orbit.apogeeAltitude());
      case MissionSpec.Geo geo -> inWords(geo.targetAltitude(), geo.targetAltitude());
      case MissionSpec.Lunar flyby -> inWords(flyby.periluneAltitude(), flyby.periluneAltitude());
      case MissionSpec.LunarOrbit orbit -> inWords(orbit.orbitAltitude(), orbit.orbitAltitude());
    };
  }

  /** The orbit it waits on before its injection. */
  static String parkingOrbitOf(MissionSpec spec) {
    double altitude =
        switch (spec) {
          case MissionSpec.EarthOrbit orbit ->
              MissionComposer.parkingAltitudeFor(orbit.perigeeAltitude());
          case MissionSpec.Geo geo -> geo.parkingAltitude();
          case MissionSpec.Lunar flyby -> flyby.parkingAltitude();
          case MissionSpec.LunarOrbit orbit -> orbit.parkingAltitude();
        };
    return inWords(altitude, altitude);
  }

  private static String inWords(double lowest, double highest) {
    String perigee = ReportText.number(lowest / 1_000.0, 0);
    String apogee = ReportText.number(highest / 1_000.0, 0);
    return (perigee.equals(apogee) ? perigee : perigee + " \u00d7 " + apogee) + " km asked";
  }
}
