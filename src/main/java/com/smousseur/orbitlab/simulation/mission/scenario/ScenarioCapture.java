package com.smousseur.orbitlab.simulation.mission.scenario;

import com.smousseur.orbitlab.simulation.mission.scenario.model.ScenarioFile;
import java.util.List;
import java.util.Objects;

/**
 * What capturing a session produced: the scenario to write, and the missions it had to leave out,
 * each with its reason.
 *
 * <p>Leaving a mission out does not fail the save, so the file alone cannot say it happened: only
 * the capture knows which missions are missing from it, and why.
 *
 * @param file the scenario to write
 * @param leftOut the missions of the session the file does not hold, in roster order
 */
public record ScenarioCapture(ScenarioFile file, List<LeftOut> leftOut) {

  public ScenarioCapture {
    Objects.requireNonNull(file, "file");
    Objects.requireNonNull(leftOut, "leftOut");
    leftOut = List.copyOf(leftOut);
  }

  /**
   * One mission of the session that could not be written.
   *
   * @param missionName the name the mission carries
   * @param reason the failure, formatted by {@code MissionEntry.describeFailure}
   */
  public record LeftOut(String missionName, String reason) {}
}
