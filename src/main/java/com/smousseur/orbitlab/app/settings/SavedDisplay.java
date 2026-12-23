package com.smousseur.orbitlab.app.settings;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.smousseur.orbitlab.app.DisplaySettings;
import java.util.function.Consumer;

/**
 * What the user chose to show, as the files keep it: the same block in the settings of the
 * application and in a workspace.
 *
 * <p>A value the file does not carry is {@code null}, and applying the block leaves that setting as
 * it is. A setting added to {@link DisplaySettings} therefore needs no new version of either file,
 * but it has to be added here, or it is lost at each closing.
 *
 * @param orbits whether the orbits of the planets and of the Moon are drawn
 * @param trajectories whether the mission trajectories are drawn
 * @param debris whether the debris are shown from afar
 * @param labels whether the names are drawn beside the points
 * @param telemetry whether the telemetry window is open
 * @param timeline whether the time capsule is open
 * @param missionTimeline whether the mission timeline window is open
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SavedDisplay(
    Boolean orbits,
    Boolean trajectories,
    Boolean debris,
    Boolean labels,
    Boolean telemetry,
    Boolean timeline,
    Boolean missionTimeline) {

  /** The block of a file that says nothing of what is shown: applying it changes nothing. */
  public static final SavedDisplay NONE =
      new SavedDisplay(null, null, null, null, null, null, null);

  /**
   * Takes the settings as they are now.
   *
   * @param settings the settings in use
   * @return the block to write
   */
  public static SavedDisplay of(DisplaySettings settings) {
    return new SavedDisplay(
        settings.isOrbitsVisible(),
        settings.isTrajectoriesVisible(),
        settings.isDebrisVisible(),
        settings.isLabelsVisible(),
        settings.isTelemetryVisible(),
        settings.isTimelineVisible(),
        settings.isMissionTimelineVisible());
  }

  /**
   * Puts back the settings this block carries, and leaves the others alone.
   *
   * @param settings the settings in use
   */
  public void applyTo(DisplaySettings settings) {
    apply(orbits, settings::setOrbitsVisible);
    apply(trajectories, settings::setTrajectoriesVisible);
    apply(debris, settings::setDebrisVisible);
    apply(labels, settings::setLabelsVisible);
    apply(telemetry, settings::setTelemetryVisible);
    apply(timeline, settings::setTimelineVisible);
    apply(missionTimeline, settings::setMissionTimelineVisible);
  }

  private static void apply(Boolean saved, Consumer<Boolean> setting) {
    if (saved != null) {
      setting.accept(saved);
    }
  }
}
