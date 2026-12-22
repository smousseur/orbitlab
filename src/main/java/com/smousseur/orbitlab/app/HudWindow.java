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
 * @param isCompanion whether the window is read while working in another one: it never takes the
 *     focus, and stays within reach while a modal is up
 */
public record HudWindow(
    String name,
    BooleanSupplier openCheck,
    Supplier<ScreenRect> drawnArea,
    DepthSink depthSink,
    Runnable closeAction,
    boolean isCompanion) {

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

  /** Name of the help, the one companion. */
  public static final String HELP = "help";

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

  /**
   * Creates an ordinary window, one the user works in.
   *
   * @param name identifier of the window, unique in the list
   * @param openCheck tells whether the window is currently on screen
   * @param drawnArea the rectangle the window draws on, as it is now
   * @param depthSink receives the depth the list assigns to the window
   * @param closeAction closes the window
   */
  public HudWindow(
      String name,
      BooleanSupplier openCheck,
      Supplier<ScreenRect> drawnArea,
      DepthSink depthSink,
      Runnable closeAction) {
    this(name, openCheck, drawnArea, depthSink, closeAction, false);
  }

  public boolean isOpen() {
    return openCheck.getAsBoolean();
  }
}
