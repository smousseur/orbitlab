package com.smousseur.orbitlab.measure;

import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.simulation.OrbitElements;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgress;
import com.smousseur.orbitlab.simulation.mission.runtime.AchievedOrbit;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionPerformanceReport;
import com.smousseur.orbitlab.simulation.mission.runtime.StagePerformance;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.orekit.time.AbsoluteDate;

/** The missions the interface probes are mounted on: one per status, and enough to fill a page. */
final class SyntheticMissions {

  private SyntheticMissions() {}

  /**
   * Nine missions: the first page of the management window then shows the six statuses over its
   * seven rows, with a second page behind, and the display panel has more ready missions than it
   * has rows. The first one is followed and selected; it is a geostationary one, the longest stage
   * chain there is to list.
   */
  static MissionEntry register(ApplicationContext context) {
    AbsoluteDate launch = context.clock().now();
    MissionEntry followed = ready("Geostationary relay", MissionType.GEO, launch);
    context.missionContext().addMission(followed);

    MissionEntry computing = mission("Polar survey", MissionType.LEO, launch);
    computing.mission().setStatus(MissionStatus.COMPUTING);
    MissionProgress progress = new MissionProgress();
    progress.start();
    computing.setProgress(progress);
    context.missionContext().addMission(computing);

    addWithStatus(context, "Coastal imager", MissionStatus.DRAFT, launch);

    MissionEntry failed = mission("Heavy demonstrator", MissionType.LEO, launch);
    failed.mission().setStatus(MissionStatus.FAILED);
    failed.setLastError("The upper stage runs dry before the target orbit");
    context.missionContext().addMission(failed);

    addWithStatus(context, "Night imager", MissionStatus.CREATING, launch);
    addWithStatus(context, "Radar mapper", MissionStatus.UPDATING, launch);
    for (String name : List.of("Ocean altimeter", "Cloud profiler", "Ice monitor")) {
      context.missionContext().addMission(ready(name, MissionType.LEO, launch));
    }
    context.missionContext().setSelectedMissionId(followed.id());
    context.clock().seek(launch.shiftedBy(600.0));
    return followed;
  }

  private static void addWithStatus(
      ApplicationContext context, String name, MissionStatus status, AbsoluteDate launch) {
    MissionEntry entry = mission(name, MissionType.LEO, launch);
    entry.mission().setStatus(status);
    context.missionContext().addMission(entry);
  }

  /** A mission just created, with nothing computed yet. */
  static MissionEntry mission(String name, MissionType type, AbsoluteDate launch) {
    Map<String, Object> values = new HashMap<>();
    values.put("MISSION_NAME", name);
    values.put("LAUNCH_SITE_NAME", "Kourou - French Guiana");
    values.put("LAUNCH_SITE_LAT", 5.23);
    values.put("LAUNCH_SITE_LONG", -52.77);
    values.put("LAUNCH_SITE_ALT", 0.0);
    values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
    values.put("PAYLOAD_TYPE", type == MissionType.GEO ? "GEO_SAT" : "EARTH_OBS_SAT");
    values.put("PAYLOAD_MASS", type == MissionType.GEO ? 2_000.0 : 10_000.0);
    values.put("LEO_PERIGEE_ALT", 400.0);
    values.put("LEO_APOGEE_ALT", 400.0);
    values.put("GTO_PARKING_ALT", 400.0);
    MissionEntry entry = new MissionEntry(MissionFactory.specFromWizardValues(values, type));
    entry.mission().setInitialDate(launch);
    entry.setScheduledDate(launch);
    return entry;
  }

  /** A mission that has been computed, with a trajectory to lose. */
  static MissionEntry ready(String name, MissionType type, AbsoluteDate launch) {
    MissionEntry entry = mission(name, type, launch);
    compute(entry, launch);
    return entry;
  }

  /**
   * Gives a mission what a computation that succeeded gives it, in the order the optimizer does:
   * READY first, the trajectory last.
   */
  static void compute(MissionEntry entry, AbsoluteDate launch) {
    Mission mission = entry.mission();
    OrbitElements orbit = new OrbitElements(6_778_137.0, 0.001, 0.0913, 393_000.0, 407_000.0);
    entry.setAchievedOrbit(new AchievedOrbit(orbit, orbit));
    List<StagePerformance> stages =
        mission.getStages().stream()
            .map(s -> new StagePerformance(s.getName(), 90_000, 80_000, 10_000, 850, 420))
            .toList();
    entry.setPerformanceReport(new MissionPerformanceReport(stages, 9_400, 900_000, 12_000));
    mission.setStatus(MissionStatus.READY);
    entry.setEphemeris(ephemeris(mission, launch));
  }

  /**
   * A circular flight through the mission's own stages. The first ones are short, as an ascent's
   * are, so their markers fall close enough to be grouped on the track.
   */
  private static MissionEphemeris ephemeris(Mission mission, AbsoluteDate launch) {
    double radius = 6_778_137.0;
    double rate = Math.sqrt(3.986004418e14 / (radius * radius * radius));
    int samples = 12;
    List<MissionEphemerisPoint> points = new ArrayList<>();
    double start = 0.0;
    int index = 0;
    for (MissionStage stage : mission.getStages()) {
      double duration = index < 4 ? 40.0 : 1_500.0;
      for (int k = 0; k < samples; k++) {
        double t = start + k * duration / samples;
        double angle = rate * t;
        points.add(
            new MissionEphemerisPoint(
                launch.shiftedBy(t),
                new Vector3D(radius * Math.cos(angle), radius * Math.sin(angle), 0.0),
                new Vector3D(
                    -radius * rate * Math.sin(angle), radius * rate * Math.cos(angle), 0.0),
                stage.getName(),
                index % 2 == 0,
                20_000.0,
                400_000.0,
                TrajectoryArc.earth()));
      }
      start += duration;
      index++;
    }
    return new MissionEphemeris(points);
  }
}
