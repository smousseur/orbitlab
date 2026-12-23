package com.smousseur.orbitlab.app.settings;

import com.smousseur.orbitlab.app.DisplaySettings;
import com.smousseur.orbitlab.app.WindowPlaces;
import java.util.Map;

/**
 * The settings of the application between two launches.
 *
 * @param formatVersion the schema the file was written with; one above {@link
 *     #CURRENT_FORMAT_VERSION} is not read, since nothing here knows what it holds
 * @param display what the user chose to show, {@link SavedDisplay#NONE} when the file says nothing
 *     of it
 * @param windows where the user has put the windows, by their name; empty when the file says
 *     nothing of it
 */
public record SettingsFile(
    int formatVersion, SavedDisplay display, Map<String, WindowPlaces.Place> windows) {

  /** The version this build writes, and the highest one it reads. */
  public static final int CURRENT_FORMAT_VERSION = 1;

  /** What is read when there is no file, or none that can be used. */
  public static final SettingsFile NONE = new SettingsFile(CURRENT_FORMAT_VERSION, null, null);

  public SettingsFile {
    display = display == null ? SavedDisplay.NONE : display;
    windows = windows == null ? Map.of() : windows;
  }

  /**
   * Takes the settings as they are now.
   *
   * @param display the display settings in use
   * @param windows the places of the windows
   * @return the file to write
   */
  public static SettingsFile of(DisplaySettings display, WindowPlaces windows) {
    return new SettingsFile(CURRENT_FORMAT_VERSION, SavedDisplay.of(display), windows.all());
  }
}
