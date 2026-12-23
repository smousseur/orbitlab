package com.smousseur.orbitlab.states.mission;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.mission.display.MissionDisplayPanelWidget;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Owns the non-modal {@link MissionDisplayPanelWidget} and the ESC key. Drains telemetry focus
 * events, applies the panel's auto-coherence rules ({@link MissionDisplayPanelRules}), and forwards
 * UI actions through the {@link EventBus}. The panel is opened by {@link
 * EventBus.UiNavigationEvent.OpenMissionDisplay}, published by the menu bar of {@link
 * AppMenuBarAppState}.
 */
public final class MissionDisplayPanelAppState extends BaseAppState implements ActionListener {

  private static final Logger logger = LogManager.getLogger(MissionDisplayPanelAppState.class);

  private static final String ACTION_DISMISS = "hud.dismiss";

  private final ApplicationContext context;
  private final MissionDisplayPanelRules rules = new MissionDisplayPanelRules();

  private MissionDisplayPanelWidget widget;
  private Node parentNode;
  private InputManager inputManager;
  private AutoCloseable panelHandle;

  public MissionDisplayPanelAppState(ApplicationContext context) {
    this.context = Objects.requireNonNull(context, "context");
  }

  @Override
  protected void initialize(Application app) {
    parentNode = context.guiGraph().getMissionPanelNode();
    widget = new MissionDisplayPanelWidget(context);
    place();
    widget.setOnManageClicked(this::publishOpenManagement);
    widget.setOnClose(this::closePanel);
    widget.setOnHideAll(this::handleHideAll);
    widget.setRowListener(buildRowListener());
    widget.attachTo(parentNode);
    widget.setVisible(false);
    panelHandle =
        context
            .hudWindows()
            .register(
                new HudWindow(
                    HudWindow.MISSION_PANEL,
                    () -> widget != null && widget.isVisible(),
                    () -> widget == null ? ScreenRect.EMPTY : widget.drawnArea(),
                    this::place,
                    z -> {
                      if (widget != null) {
                        widget.setDepth(z);
                      }
                    },
                    this::closePanel));

    // ESC sends away the topmost open surface, and nothing else. SimpleApplication binds the same
    // key to quitting the application and its listener cannot be unregistered from here, so this
    // one owns the key outright; quitting is the menu's Quit entry, or the cross of the window.
    inputManager = app.getInputManager();
    if (inputManager.hasMapping(SimpleApplication.INPUT_MAPPING_EXIT)) {
      inputManager.deleteMapping(SimpleApplication.INPUT_MAPPING_EXIT);
    }
    inputManager.addMapping(ACTION_DISMISS, new KeyTrigger(KeyInput.KEY_ESCAPE));
    inputManager.addListener(this, ACTION_DISMISS);
  }

  /**
   * Under the breadcrumb band, not against the top edge: the band is permanent and reserves its own
   * height.
   */
  private void place() {
    Camera screen = getApplication().getCamera();
    widget.layoutTopLeft(screen.getWidth(), screen.getHeight(), AppStyles.HUD_TOP_OFFSET_PX);
  }

  @Override
  public void update(float tpf) {
    drainTelemetryFocusEvents();
    rules.applyStatusTransitionRules(context.missionContext());
    if (widget != null) {
      if (context.eventBus().pollOpenMissionDisplay() != null) {
        widget.show(parentNode);
      }
      widget.update();
    }
  }

  @Override
  protected void cleanup(Application app) {
    if (inputManager != null) {
      inputManager.removeListener(this);
      inputManager.deleteMapping(ACTION_DISMISS);
      inputManager = null;
    }
    if (widget != null) {
      widget.close();
      widget = null;
    }
    HudSurfaces.closeQuietly(panelHandle, logger);
    panelHandle = null;
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}

  @Override
  public void onAction(String name, boolean isPressed, float tpf) {
    if (!ACTION_DISMISS.equals(name) || !isPressed) {
      return;
    }
    context.hudSurfaces().dismissTopmost();
  }

  private void closePanel() {
    widget.setVisible(false);
    context.hudWindows().sendToBack(HudWindow.MISSION_PANEL);
  }

  /**
   * Asks for the mission management window, which opens it or brings it to the front when it is
   * already open. The <i>Manage</i> button publishes it and never closes the window.
   */
  private void publishOpenManagement() {
    context.eventBus().publishUiNavigation(new EventBus.UiNavigationEvent.OpenMissionManagement());
  }

  private MissionDisplayPanelWidget.RowListener buildRowListener() {
    EventBus bus = context.eventBus();
    return new MissionDisplayPanelWidget.RowListener() {
      @Override
      public void onToggleTelemetry(MissionId missionId, boolean currentlyOn) {
        if (currentlyOn) {
          bus.publishTelemetryFocus(null);
          return;
        }
        context.displaySettings().setTelemetryVisible(true);
        context.hudWindows().bringToFront(HudWindow.TELEMETRY);
        bus.publishTelemetryFocus(missionId);
      }

      @Override
      public void onToggleVisibility(MissionId missionId) {
        bus.publishMissionAction(missionId, EventBus.MissionAction.TOGGLE_VISIBLE);
      }
    };
  }

  private void handleHideAll() {
    MissionContext mc = context.missionContext();
    EventBus bus = context.eventBus();
    for (MissionEntry entry : mc.getMissions()) {
      if (entry.mission().getStatus() == MissionStatus.READY && entry.isVisible()) {
        bus.publishMissionAction(entry.id(), EventBus.MissionAction.TOGGLE_VISIBLE);
      }
    }
    // R8: clear telemetry on hide-all.
    bus.publishTelemetryFocus(null);
  }

  private void drainTelemetryFocusEvents() {
    MissionContext mc = context.missionContext();
    EventBus.MissionTelemetryFocusRequest req = context.eventBus().pollTelemetryFocus();
    while (req != null) {
      MissionDisplayPanelRules.applyTelemetryFocus(mc, req.missionId());
      req = context.eventBus().pollTelemetryFocus();
    }
  }
}
