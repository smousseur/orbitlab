package com.smousseur.orbitlab.ui.mission;

import com.jme3.math.ColorRGBA;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.report.ReportPage.Tone;

/** The colour the application gives to what a report says. */
public final class MissionToneColor {

  private MissionToneColor() {}

  /**
   * @param tone what the text means
   * @return the colour to write it in
   */
  public static ColorRGBA of(Tone tone) {
    return switch (tone) {
      case VALUE -> FormStyles.TEXT_PRIMARY;
      case GOOD -> FormStyles.SUCCESS;
      case WARNING -> FormStyles.WARNING;
      case BAD -> FormStyles.DANGER;
    };
  }
}
