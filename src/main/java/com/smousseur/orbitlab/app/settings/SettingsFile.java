package com.smousseur.orbitlab.app.settings;

import com.smousseur.orbitlab.app.DisplaySettings;

/**
 * The settings of the application between two launches.
 *
 * @param formatVersion the schema the file was written with; one above {@link
 *     #CURRENT_FORMAT_VERSION} is not read, since nothing here knows what it holds
 * @param display what the user chose to show, {@link SavedDisplay#NONE} when the file says nothing
 *     of it
 */
public record SettingsFile(int formatVersion, SavedDisplay display) {

  /** The version this build writes, and the highest one it reads. */
  public static final int CURRENT_FORMAT_VERSION = 1;

  /** What is read when there is no file, or none that can be used. */
  public static final SettingsFile NONE = new SettingsFile(CURRENT_FORMAT_VERSION, null);

  public SettingsFile {
    display = display == null ? SavedDisplay.NONE : display;
  }

  /**
   * Takes the settings as they are now.
   *
   * @param display the display settings in use
   * @return the file to write
   */
  public static SettingsFile of(DisplaySettings display) {
    return new SettingsFile(CURRENT_FORMAT_VERSION, SavedDisplay.of(display));
  }
}
