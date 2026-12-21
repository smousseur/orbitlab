package com.smousseur.orbitlab.app;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * One free window of the HUD, as {@link HudWindows} sees it: what it takes to order it, tell
 * whether it is covered, and close it. The window's owner keeps the truth about all of it.
 *
 * @param name identifier of the window, unique in the list
 * @param openCheck tells whether the window is currently on screen
 * @param drawnArea the rectangle the window draws on, as it is now; empty when it draws nothing
 * @param depthSink receives the depth the list assigns to the window, to be applied to its root
 * @param closeAction closes the window; the owner calls {@link HudWindows#sendToBack} from it
 */
public record HudWindow(
    String name,
    BooleanSupplier openCheck,
    Supplier<ScreenRect> drawnArea,
    DepthSink depthSink,
    Runnable closeAction) {

  /** Name of the mission management window. */
  public static final String MISSION_MANAGEMENT = "missionManagement";

  /** Name of the mission panel. */
  public static final String MISSION_PANEL = "missionPanel";

  /** Name of the telemetry window. */
  public static final String TELEMETRY = "telemetry";

  /** Name of the mission timeline window. */
  public static final String MISSION_TIMELINE = "missionTimeline";

  /** Name of the time capsule: LIVE, playback, speed and date. */
  public static final String TIMELINE = "timeline";

  /** Receives the depth assigned to a window. */
  @FunctionalInterface
  public interface DepthSink {
    void accept(float z);
  }

  public HudWindow {
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(openCheck, "openCheck");
    Objects.requireNonNull(drawnArea, "drawnArea");
    Objects.requireNonNull(depthSink, "depthSink");
    Objects.requireNonNull(closeAction, "closeAction");
  }

  public boolean isOpen() {
    return openCheck.getAsBoolean();
  }
}
