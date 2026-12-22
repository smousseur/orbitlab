package com.smousseur.orbitlab.app;

import java.util.Objects;

/**
 * What the help can explain: the application as a whole, a free window, a step of the mission
 * wizard, or the workspace browser.
 *
 * <p>A topic of a free window carries the name the window has in {@link HudWindows}, which is how
 * the focus chooses it. The others are given by the app state that owns the modal, through {@link
 * HelpState#explain}.
 */
public enum HelpTopic {
  /** How the application is used, and its keyboard shortcuts. */
  GENERAL,
  MISSIONS_PANEL(HudWindow.MISSION_PANEL),
  MISSION_MANAGEMENT(HudWindow.MISSION_MANAGEMENT),
  TELEMETRY(HudWindow.TELEMETRY),
  TIME_CAPSULE(HudWindow.TIMELINE),
  MISSION_TIMELINE(HudWindow.MISSION_TIMELINE),
  WIZARD_MISSION,
  WIZARD_SITE,
  WIZARD_PARAMETERS,
  WIZARD_LAUNCHER,
  WORKSPACES;

  /** Name of the free window explained, {@code null} for what is not one. */
  private final String windowName;

  HelpTopic() {
    this(null);
  }

  HelpTopic(String windowName) {
    this.windowName = windowName;
  }

  /**
   * Finds the topic of a free window.
   *
   * @param windowName the window's name in {@link HudWindows}
   * @return its topic, {@link #GENERAL} for a window that has none
   */
  static HelpTopic ofWindow(String windowName) {
    Objects.requireNonNull(windowName, "windowName");
    for (HelpTopic topic : values()) {
      if (windowName.equals(topic.windowName)) {
        return topic;
      }
    }
    return GENERAL;
  }
}
