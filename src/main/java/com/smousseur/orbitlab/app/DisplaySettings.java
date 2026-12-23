package com.smousseur.orbitlab.app;

/**
 * Mutable display preferences the user toggles at runtime (from the app menu), read by the
 * renderers each frame. Held in {@link ApplicationContext}, like {@link
 * com.smousseur.orbitlab.app.view.FocusView}, so a state can push a preference and another can read
 * it without a {@code getState(...)} hop.
 *
 * <p>The values below are those of a first launch. What the user leaves is kept from one launch to
 * the next, and with each workspace, by {@link com.smousseur.orbitlab.app.settings.SavedDisplay}: a
 * setting added here has to be added there.
 */
public final class DisplaySettings {

  /**
   * Whether jettisoned debris are shown beyond their close-range 3D mesh (their far-range icon and
   * their ground track). Off by default: debris are decluttered unless the user asks for them
   */
  private boolean debrisVisible;

  /**
   * Whether mission trajectory ribbons, and their phase markers, are drawn at all. On by default:
   * the trajectory is what the planet view is for, so it is not something to look for in a menu.
   * Off, no mission draws a ribbon — the followed object included — while icons and meshes stay.
   */
  private boolean trajectoriesVisible = true;

  /**
   * Whether the orbits of the planets and of the Moon are drawn. On by default. Off, their points
   * stay drawn and clickable; mission trajectories have their own setting and are not affected.
   */
  private boolean orbitsVisible = true;

  /**
   * Whether the names of the planets, the missions and the debris are drawn beside their points. On
   * by default. Off, a point shows its name only while it is hovered, and stays in place and
   * clickable.
   */
  private boolean labelsVisible = true;

  /**
   * Whether the telemetry window is shown. On by default: it is the readout of the followed
   * mission, and the user closes it, rather than opens it, when it is in the way.
   */
  private boolean telemetryVisible = true;

  /**
   * Whether the mission timeline window is shown. On by default, like the telemetry: it opens with
   * the followed mission, since nothing else on screen would tell that it exists.
   */
  private boolean missionTimelineVisible = true;

  /**
   * Whether the time capsule is shown. On by default: it holds the clock's controls. Off, the
   * clock's keyboard shortcuts still work.
   */
  private boolean timelineVisible = true;

  /**
   * @return whether the debris' secondary display (far-range icon and ground track) is on
   */
  public boolean isDebrisVisible() {
    return debrisVisible;
  }

  /**
   * @param debrisVisible whether to show the debris' secondary display
   */
  public void setDebrisVisible(boolean debrisVisible) {
    this.debrisVisible = debrisVisible;
  }

  /**
   * @return whether mission trajectory ribbons are drawn
   */
  public boolean isTrajectoriesVisible() {
    return trajectoriesVisible;
  }

  /**
   * @param trajectoriesVisible whether to draw mission trajectory ribbons
   */
  public void setTrajectoriesVisible(boolean trajectoriesVisible) {
    this.trajectoriesVisible = trajectoriesVisible;
  }

  /**
   * @return whether the orbits of the planets and of the Moon are drawn
   */
  public boolean isOrbitsVisible() {
    return orbitsVisible;
  }

  /**
   * @param orbitsVisible whether to draw the orbits of the planets and of the Moon
   */
  public void setOrbitsVisible(boolean orbitsVisible) {
    this.orbitsVisible = orbitsVisible;
  }

  /**
   * @return whether the names of the points are drawn while they are not hovered
   */
  public boolean isLabelsVisible() {
    return labelsVisible;
  }

  /**
   * @param labelsVisible whether to draw the names of the points while they are not hovered
   */
  public void setLabelsVisible(boolean labelsVisible) {
    this.labelsVisible = labelsVisible;
  }

  /**
   * @return whether the telemetry window is shown
   */
  public boolean isTelemetryVisible() {
    return telemetryVisible;
  }

  /**
   * @param telemetryVisible whether to show the telemetry window
   */
  public void setTelemetryVisible(boolean telemetryVisible) {
    this.telemetryVisible = telemetryVisible;
  }

  /**
   * @return whether the mission timeline window is shown
   */
  public boolean isMissionTimelineVisible() {
    return missionTimelineVisible;
  }

  /**
   * @param missionTimelineVisible whether to show the mission timeline window
   */
  public void setMissionTimelineVisible(boolean missionTimelineVisible) {
    this.missionTimelineVisible = missionTimelineVisible;
  }

  /**
   * @return whether the time capsule is shown
   */
  public boolean isTimelineVisible() {
    return timelineVisible;
  }

  /**
   * @param timelineVisible whether to show the time capsule
   */
  public void setTimelineVisible(boolean timelineVisible) {
    this.timelineVisible = timelineVisible;
  }
}
