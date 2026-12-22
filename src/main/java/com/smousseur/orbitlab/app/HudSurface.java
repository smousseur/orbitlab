package com.smousseur.orbitlab.app;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

/**
 * One surface that {@code ESC} can send away: an open dropdown, a window, a modal, a dialog.
 *
 * <p>The record holds no state of its own. Whether the surface is on screen is asked of the
 * component that owns it, so the registry can never disagree with what the user sees.
 *
 * @param name identifier used in logs and tests
 * @param layerSource depth of the surface — it is also its dismissal priority, so the surface sent
 *     away is the one drawn in front. Read at each call, because a free window's depth changes as
 *     the user brings it to the front
 * @param openCheck tells whether the surface is currently on screen
 * @param dismissAction sends the surface away; run only when {@code openCheck} holds
 */
public record HudSurface(
    String name, DoubleSupplier layerSource, BooleanSupplier openCheck, Runnable dismissAction) {

  /**
   * Creates a surface at a fixed depth, one of the constants of {@code UiLayers}.
   *
   * @param name identifier used in logs and tests
   * @param layer the fixed depth of the surface
   * @param openCheck tells whether the surface is currently on screen
   * @param dismissAction sends the surface away; run only when {@code openCheck} holds
   */
  public HudSurface(String name, float layer, BooleanSupplier openCheck, Runnable dismissAction) {
    this(name, () -> layer, openCheck, dismissAction);
  }

  /** Name of the application menu's dropdown. Registered and read by its own app state only. */
  public static final String APP_MENU = "appMenu";

  /** Name of the quit confirmation. Registered and read by its own app state only. */
  public static final String QUIT_DIALOG = "quitDialog";

  /**
   * Name of the management window's confirmation — deleting a mission, or discarding its
   * trajectory. Registered and read by the window itself.
   */
  public static final String MISSION_DIALOG = "missionDialog";

  /**
   * Name of the mission creation wizard. Registered by its own app state, and read by it and by the
   * notice cards, which are put away while it is open; being a modal, it stands between the
   * management window and any dialog opened on top of it.
   */
  public static final String MISSION_WIZARD = "missionWizard";

  /**
   * Name of the wizard's discard confirmation, opened when the wizard is dismissed. Registered and
   * read by the wizard's own app state only.
   */
  public static final String DISCARD_DIALOG = "discardDialog";

  /**
   * Name of the workspace browser. A modal, so it stands where the wizard does: above the
   * management window, below any dialog opened on top of it. Registered by its own app state, and
   * read by it and by the notice cards, whose "Watch" is greyed while it is open.
   */
  public static final String WORKSPACE_BROWSER = "workspaceBrowser";

  /**
   * Name of the workspace browser's confirmation — replacing a session, or overwriting a file.
   * Registered and read by the workspace app state only.
   */
  public static final String WORKSPACE_DIALOG = "workspaceDialog";

  /**
   * Name of the list of transitions the mission timeline opens on a group of markers. Registered by
   * the window's own app state only.
   */
  public static final String TRACK_LIST = "trackList";

  /**
   * Name of the help. Its depth sends it away before the window or the modal it explains, and after
   * a confirmation. Registered by its own app state only.
   */
  public static final String HELP = "help";

  public HudSurface {
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(layerSource, "layerSource");
    Objects.requireNonNull(openCheck, "openCheck");
    Objects.requireNonNull(dismissAction, "dismissAction");
  }

  /**
   * @return the depth of the surface right now
   */
  public float layer() {
    return (float) layerSource.getAsDouble();
  }

  public boolean isOpen() {
    return openCheck.getAsBoolean();
  }

  public void dismiss() {
    dismissAction.run();
  }
}
