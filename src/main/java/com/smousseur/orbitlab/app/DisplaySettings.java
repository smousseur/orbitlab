package com.smousseur.orbitlab.app;

/**
 * Mutable display preferences the user toggles at runtime (from the app menu), read by the
 * renderers each frame. Held in {@link ApplicationContext}, like {@link
 * com.smousseur.orbitlab.app.view.FocusView}, so a state can push a preference and another can read
 * it without a {@code getState(...)} hop.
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
}
