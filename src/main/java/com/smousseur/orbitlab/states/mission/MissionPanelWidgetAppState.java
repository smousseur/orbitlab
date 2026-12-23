package com.smousseur.orbitlab.states.mission;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.ui.mission.panel.MissionPanelWidget;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Owner of the non-modal mission management window. {@link
 * EventBus.UiNavigationEvent.OpenMissionManagement} opens it, or brings it to the front when it is
 * already open; it never closes it. The menu entry and the display panel's <i>Manage</i> button
 * publish that event.
 *
 * <p>The window closes from its own close button, from {@code ESC} when it is the one in front,
 * from the menu entry when nothing covers it, and from "Watch"; the last three reach {@link
 * #closePanel()} through the window list.
 *
 * <p>The window is built and destroyed on each opening: it opens at its place in {@link
 * com.smousseur.orbitlab.app.WindowPlaces}, or centred as long as the user has not moved it.
 */
public final class MissionPanelWidgetAppState extends BaseAppState {

  private static final Logger logger = LogManager.getLogger(MissionPanelWidgetAppState.class);

  private final ApplicationContext context;
  private MissionPanelWidget panel;
  private AutoCloseable windowHandle;

  public MissionPanelWidgetAppState(ApplicationContext context) {
    this.context = Objects.requireNonNull(context, "context");
  }

  @Override
  protected void initialize(Application app) {
    windowHandle =
        context
            .hudWindows()
            .register(
                new HudWindow(
                    HudWindow.MISSION_MANAGEMENT,
                    () -> panel != null,
                    () -> panel == null ? ScreenRect.EMPTY : panel.drawnArea(),
                    () -> {
                      if (panel != null) {
                        panel.placeAgain();
                      }
                    },
                    z -> {
                      if (panel != null) {
                        panel.setDepth(z);
                      }
                    },
                    this::closePanel));
  }

  @Override
  public void update(float tpf) {
    if (context.eventBus().pollOpenManagement() != null) {
      openPanel();
      context.hudWindows().bringToFront(HudWindow.MISSION_MANAGEMENT);
    }
    if (panel != null) {
      panel.update(tpf, getApplication().getCamera());
    }
  }

  @Override
  protected void cleanup(Application app) {
    closePanel();
    HudSurfaces.closeQuietly(windowHandle, logger);
    windowHandle = null;
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}

  private void openPanel() {
    if (panel != null) return;
    panel = new MissionPanelWidget(context);
    panel.setOnClose(this::closePanel);
    panel.setOnNewMission(
        () ->
            context
                .eventBus()
                .publishUiNavigation(new EventBus.UiNavigationEvent.OpenMissionWizard()));
    panel.attachTo(context.guiGraph().getMissionPanelNode());
  }

  private void closePanel() {
    if (panel != null) {
      panel.close();
      panel = null;
      context.hudWindows().sendToBack(HudWindow.MISSION_MANAGEMENT);
    }
  }
}
