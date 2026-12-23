package com.smousseur.orbitlab.states.time;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.renderer.Camera;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.ui.timeline.TimelineWidget;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Owns the time capsule window: its visibility and its place in the window list.
 *
 * <p><b>Whether it is wanted is a display setting</b>, held by {@code DisplaySettings} like the
 * telemetry's: its cross, {@code ESC} and the application menu turn it off, the menu turns it back
 * on. Closed, the clock keeps running and its keyboard shortcuts keep working.
 *
 * <p>No {@code getState(Class)}: everything comes through {@link ApplicationContext}.
 */
public final class TimelineWidgetAppState extends BaseAppState {

  private static final Logger logger = LogManager.getLogger(TimelineWidgetAppState.class);

  private final ApplicationContext context;
  private TimelineWidget widget;
  private AutoCloseable windowHandle;

  /**
   * Creates a new timeline widget state.
   *
   * @param context the application context providing clock and GUI graph information
   */
  public TimelineWidgetAppState(ApplicationContext context) {
    this.context = context;
  }

  @Override
  protected void initialize(Application app) {
    widget = new TimelineWidget(context, this::dismiss);
    place();
    windowHandle =
        context
            .hudWindows()
            .register(
                new HudWindow(
                    HudWindow.TIMELINE,
                    () -> widget != null && widget.isVisible(),
                    () -> widget == null ? ScreenRect.EMPTY : widget.drawnArea(),
                    this::place,
                    z -> {
                      if (widget != null) {
                        widget.setDepth(z);
                      }
                    },
                    this::dismiss));
  }

  private void place() {
    Camera screen = getApplication().getCamera();
    widget.layoutBottomCenter(screen.getWidth(), screen.getHeight());
  }

  @Override
  public void update(float tpf) {
    if (!context.displaySettings().isTimelineVisible()) {
      hide();
      return;
    }
    widget.setVisible(true);
    widget.update(tpf);
  }

  /**
   * Hides the window and sends it to the back of the window list. It does nothing when the window
   * is already hidden: {@code update} calls it on every frame the capsule is not wanted, and a
   * window brought to the front on that same frame must not be undone.
   */
  private void hide() {
    if (!widget.isVisible()) {
      return;
    }
    widget.setVisible(false);
    context.hudWindows().sendToBack(HudWindow.TIMELINE);
  }

  /** Turns the preference off, so the window stays away until it is asked for again. */
  private void dismiss() {
    context.displaySettings().setTimelineVisible(false);
    hide();
  }

  @Override
  protected void cleanup(Application app) {
    if (widget != null) {
      widget.close();
      widget = null;
    }
    HudSurfaces.closeQuietly(windowHandle, logger);
    windowHandle = null;
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}
}
