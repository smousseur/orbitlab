package com.smousseur.orbitlab.states.mission;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.renderer.Camera;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.ui.telemetry.TelemetryWidget;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Application state that manages the mission telemetry HUD widget.
 *
 * <p>Telemetry is shown when a mission is selected, READY, visible, has an ephemeris, and the user
 * has not turned the window off. All values come from the pre-computed ephemeris — no Orekit calls
 * at runtime.
 */
public final class TelemetryWidgetAppState extends BaseAppState {

  private static final Logger logger = LogManager.getLogger(TelemetryWidgetAppState.class);

  private final ApplicationContext context;
  private TelemetryWidget widget;
  private AutoCloseable windowHandle;

  public TelemetryWidgetAppState(ApplicationContext context) {
    this.context = context;
  }

  @Override
  protected void initialize(Application app) {
    widget =
        new TelemetryWidget(
            context,
            missionId -> context.focusController().select(new FollowedObject.Primary(missionId)),
            this::dismiss);
    widget.setVisible(false);
    place();
    windowHandle =
        context
            .hudWindows()
            .register(
                new HudWindow(
                    HudWindow.TELEMETRY,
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
    widget.layoutTopRight(screen.getWidth(), screen.getHeight());
  }

  @Override
  public void update(float tpf) {
    MissionContext mc = context.missionContext();
    FollowedObject object = mc.getTelemetryFocus();
    if (object == null || !context.displaySettings().isTelemetryVisible()) {
      hide();
      return;
    }

    // Gated on the parent mission — READY and visible — whichever of its objects is followed; the
    // panels stay mission-level too (SEL-1 / L2). The object only changes which ephemeris is read.
    MissionEntry entry = mc.findMission(object.mission()).orElse(null);
    if (entry == null || entry.mission().getStatus() != MissionStatus.READY || !entry.isVisible()) {
      hide();
      return;
    }

    MissionEphemeris eph = mc.ephemerisOf(object).orElse(null);
    if (eph == null) {
      hide();
      return;
    }

    widget.setVisible(true);
    widget.updateFromEphemeris(eph, context.clock().now(), entry.mission(), object);
  }

  /**
   * Hides the widget and sends it to the back of the window list. It does nothing when the widget
   * is already hidden: {@code update} calls it on every frame the telemetry is not shown, and a
   * window brought to the front on that same frame must not be undone.
   */
  private void hide() {
    if (!widget.isVisible()) {
      return;
    }
    widget.setVisible(false);
    context.hudWindows().sendToBack(HudWindow.TELEMETRY);
  }

  /** Turns the preference off, so the window stays away until it is asked for again. */
  private void dismiss() {
    context.displaySettings().setTelemetryVisible(false);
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
