package com.smousseur.orbitlab.states.mission;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.DisplaySettings;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.ScenarioBrowserMode;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.states.time.MissionTimelineVisibility;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.form.ConfirmDialog;
import com.smousseur.orbitlab.ui.menu.AppMenu;
import com.smousseur.orbitlab.ui.menu.AppMenuItem;
import com.smousseur.orbitlab.ui.mission.display.MissionDisplayPanelWidget;
import java.util.List;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Owns the top-left {@link AppMenu} and the non-modal {@link MissionDisplayPanelWidget}. Drains
 * telemetry focus events, applies the panel's auto-coherence rules ({@link
 * MissionDisplayPanelRules}), and forwards UI actions through the {@link EventBus}. The menu
 * entries of the four free windows — this panel, mission management, telemetry and the mission
 * timeline — all go through the window list, which decides between opening, raising and closing.
 */
public final class MissionDisplayPanelAppState extends BaseAppState implements ActionListener {

  private static final Logger logger = LogManager.getLogger(MissionDisplayPanelAppState.class);

  /**
   * Opens the mission display panel, brings it to the front when another window covers it, and
   * closes it otherwise; carries a check mark, like the three entries below.
   */
  private static final String ITEM_MISSION_PANEL = "missionPanel";

  /** Same rule as {@link #ITEM_MISSION_PANEL}, for the mission management window. */
  private static final String ITEM_MANAGE_MISSIONS = "manageMissions";

  /**
   * Same rule as {@link #ITEM_MISSION_PANEL}, for the telemetry window. Greyed while no object is
   * followed, since there is nothing to show; opening it turns the preference back on.
   */
  private static final String ITEM_TELEMETRY = "telemetry";

  /**
   * Same rule as {@link #ITEM_TELEMETRY}, for the mission timeline window. Greyed while there is no
   * computed, visible mission to follow.
   */
  private static final String ITEM_MISSION_TIMELINE = "missionTimeline";

  /**
   * Toggles whether jettisoned debris are shown beyond their close-range 3D mesh (far-range icon
   * and ground track). Global, off by default (PHY-5 / L7).
   */
  private static final String ITEM_SHOW_DEBRIS = "showDebris";

  /**
   * Toggles whether mission trajectory ribbons are drawn at all — every mission, the followed
   * object included. Global, on by default.
   */
  private static final String ITEM_SHOW_TRAJECTORIES = "showTrajectories";

  /** Opens the mission creation wizard. */
  private static final String ITEM_NEW_MISSION = "newMission";

  /** Opens the scenario browser to read a saved session. */
  private static final String ITEM_OPEN_SCENARIO = "openScenario";

  /** Opens the scenario browser to write the current session. */
  private static final String ITEM_SAVE_SCENARIO = "saveScenario";

  /** Quits the application, behind a confirmation. */
  private static final String ITEM_QUIT = "quit";

  private static final List<AppMenuItem> MENU_ITEMS =
      List.of(
          AppMenuItem.toggle(ITEM_MISSION_PANEL, "Missions", "missions/icon-action-view"),
          AppMenuItem.toggle(
              ITEM_MANAGE_MISSIONS, "Mission management", "missions/icon-action-manage"),
          AppMenuItem.toggle(ITEM_TELEMETRY, "Telemetry", "missions/icon-action-telemetry"),
          AppMenuItem.toggle(
              ITEM_MISSION_TIMELINE, "Mission timeline", "missions/icon-action-timeline"),
          // Icon is a placeholder (reuses the "view" eye) until a debris icon is authored.
          AppMenuItem.toggle(ITEM_SHOW_DEBRIS, "Show debris", "missions/icon-action-view"),
          // Same placeholder eye as Show debris, until a trajectory icon is authored.
          AppMenuItem.toggle(
              ITEM_SHOW_TRAJECTORIES, "Show trajectories", "missions/icon-action-view"),
          AppMenuItem.action(ITEM_NEW_MISSION, "New mission...", "wizard/icon-plus")
              .withSeparatorBefore(),
          AppMenuItem.action(ITEM_OPEN_SCENARIO, "Open scenario...", "scenario/icon-open")
              .withSeparatorBefore(),
          AppMenuItem.action(ITEM_SAVE_SCENARIO, "Save scenario...", "scenario/icon-save"),
          AppMenuItem.action(ITEM_QUIT, "Quit", "common/icon-close").withSeparatorBefore());

  private static final String ACTION_DISMISS = "hud.dismiss";

  private final ApplicationContext context;
  private final MissionDisplayPanelRules rules = new MissionDisplayPanelRules();
  private final AppMenuModel menuModel = new AppMenuModel(MENU_ITEMS);

  private AppMenu menu;
  private MissionDisplayPanelWidget widget;
  private Node parentNode;
  private InputManager inputManager;
  private AutoCloseable menuSurfaceHandle;
  private AutoCloseable panelHandle;
  private AutoCloseable quitDialogHandle;
  private ConfirmDialog quitDialog;

  public MissionDisplayPanelAppState(ApplicationContext context) {
    this.context = Objects.requireNonNull(context, "context");
  }

  @Override
  protected void initialize(Application app) {
    int sh = app.getCamera().getHeight();
    // Under the breadcrumb band, not against the top edge: the band is permanent and reserves its
    // own height.
    float topOffset = AppStyles.HUD_TOP_OFFSET_PX;

    menu = new AppMenu(context, MENU_ITEMS);
    menu.layoutTopLeft(sh, topOffset);
    menu.setOnTitleClicked(
        () -> {
          menuModel.toggle();
          syncMenu();
        });
    menu.setOnDismiss(
        () -> {
          menuModel.close();
          syncMenu();
        });
    menu.setOnItemClicked(id -> menuModel.select(id).ifPresent(this::runMenuAction));

    menuSurfaceHandle =
        context
            .hudSurfaces()
            .register(
                new HudSurface(
                    HudSurface.APP_MENU,
                    UiLayers.MENU_DROPDOWN,
                    menuModel::isOpen,
                    () -> {
                      menuModel.close();
                      syncMenu();
                    }));

    parentNode = context.guiGraph().getMissionPanelNode();
    widget = new MissionDisplayPanelWidget(context);
    widget.layoutTopLeft(sh, topOffset);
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
                    z -> {
                      if (widget != null) {
                        widget.setDepth(z);
                      }
                    },
                    this::closePanel));
    syncMenu();

    // ESC sends away the topmost open surface, and nothing else. SimpleApplication binds the same
    // key to quitting the application and its listener cannot be unregistered from here, so this
    // one owns the key outright; quitting has moved to the menu's Quit entry, behind a
    // confirmation.
    inputManager = app.getInputManager();
    if (inputManager.hasMapping(SimpleApplication.INPUT_MAPPING_EXIT)) {
      inputManager.deleteMapping(SimpleApplication.INPUT_MAPPING_EXIT);
    }
    inputManager.addMapping(ACTION_DISMISS, new KeyTrigger(KeyInput.KEY_ESCAPE));
    inputManager.addListener(this, ACTION_DISMISS);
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
    if (menu != null) {
      menu.update(getApplication().getCamera());
    }
    if (quitDialog != null) {
      quitDialog.update(getApplication().getCamera());
    }
  }

  @Override
  protected void cleanup(Application app) {
    if (inputManager != null) {
      inputManager.removeListener(this);
      inputManager.deleteMapping(ACTION_DISMISS);
      inputManager = null;
    }
    closeQuitDialog();
    HudSurfaces.closeQuietly(menuSurfaceHandle, logger);
    menuSurfaceHandle = null;
    if (widget != null) {
      widget.close();
      widget = null;
    }
    HudSurfaces.closeQuietly(panelHandle, logger);
    panelHandle = null;
    if (menu != null) {
      menu.close();
      menu = null;
    }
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

  /** Runs the action an enabled entry stands for. The model has already closed the menu. */
  private void runMenuAction(String itemId) {
    switch (itemId) {
      case ITEM_MISSION_PANEL -> activatePanel();
      case ITEM_MANAGE_MISSIONS -> activateManagement();
      case ITEM_TELEMETRY -> activateTelemetry();
      case ITEM_MISSION_TIMELINE -> activateMissionTimeline();
      case ITEM_SHOW_DEBRIS -> toggleDebris();
      case ITEM_SHOW_TRAJECTORIES -> toggleTrajectories();
      case ITEM_NEW_MISSION -> publishOpenWizard();
      case ITEM_OPEN_SCENARIO -> publishOpenScenarioBrowser(ScenarioBrowserMode.OPEN);
      case ITEM_SAVE_SCENARIO -> publishOpenScenarioBrowser(ScenarioBrowserMode.SAVE);
      case ITEM_QUIT -> confirmQuit();
      default -> throw new IllegalStateException("Unwired menu item: " + itemId);
    }
    syncMenu();
  }

  /**
   * Pushes the model's state onto the widget. The check marks of the four windows are read from the
   * window list, which every window registers in; asking {@code MissionPanelWidgetAppState} or
   * {@code TelemetryWidgetAppState} directly is forbidden by {@code CLAUDE.md}. <i>Telemetry</i> is
   * enabled only while an object is followed, and <i>Mission timeline</i> only while that object's
   * mission has a track to show.
   *
   * <p>{@code syncMenu()} runs only on menu interactions, so the marks and the enabled state are
   * correct every time the dropdown opens — the only moment they are visible.
   */
  private void syncMenu() {
    if (menu == null) return;
    menuModel.setChecked(ITEM_MISSION_PANEL, context.hudWindows().isOpen(HudWindow.MISSION_PANEL));
    menuModel.setChecked(
        ITEM_MANAGE_MISSIONS, context.hudWindows().isOpen(HudWindow.MISSION_MANAGEMENT));
    menuModel.setChecked(ITEM_TELEMETRY, context.hudWindows().isOpen(HudWindow.TELEMETRY));
    menuModel.setEnabled(ITEM_TELEMETRY, context.missionContext().getTelemetryFocus() != null);
    menuModel.setChecked(
        ITEM_MISSION_TIMELINE, context.hudWindows().isOpen(HudWindow.MISSION_TIMELINE));
    menuModel.setEnabled(
        ITEM_MISSION_TIMELINE, MissionTimelineVisibility.isAvailable(context.missionContext()));
    menuModel.setChecked(ITEM_SHOW_DEBRIS, context.displaySettings().isDebrisVisible());
    menuModel.setChecked(ITEM_SHOW_TRAJECTORIES, context.displaySettings().isTrajectoriesVisible());
    menu.setOpen(menuModel.isOpen());
    for (AppMenuItem item : menuModel.items()) {
      menu.setEnabled(item.id(), menuModel.isEnabled(item.id()));
      if (item.isToggle()) {
        menu.setChecked(item.id(), menuModel.isChecked(item.id()));
      }
    }
  }

  private void activatePanel() {
    if (widget == null) return;
    context.hudWindows().activateFromMenu(HudWindow.MISSION_PANEL, () -> widget.show(parentNode));
  }

  /**
   * Opens the management window by the same event the <i>Manage</i> button publishes; its state
   * reads it on its next update, and the list accepts the window being raised before it exists.
   */
  private void activateManagement() {
    context
        .hudWindows()
        .activateFromMenu(HudWindow.MISSION_MANAGEMENT, this::publishOpenManagement);
  }

  /** Turns the preference back on; {@code TelemetryWidgetAppState} shows the window from it. */
  private void activateTelemetry() {
    context
        .hudWindows()
        .activateFromMenu(
            HudWindow.TELEMETRY, () -> context.displaySettings().setTelemetryVisible(true));
  }

  /** Turns the preference back on; {@code MissionTimelineAppState} shows the window from it. */
  private void activateMissionTimeline() {
    context
        .hudWindows()
        .activateFromMenu(
            HudWindow.MISSION_TIMELINE,
            () -> context.displaySettings().setMissionTimelineVisible(true));
  }

  private void closePanel() {
    widget.setVisible(false);
    context.hudWindows().sendToBack(HudWindow.MISSION_PANEL);
  }

  /** Flips the global "show debris" preference; the renderers read it each frame (PHY-5 / L7). */
  private void toggleDebris() {
    DisplaySettings settings = context.displaySettings();
    settings.setDebrisVisible(!settings.isDebrisVisible());
  }

  /** Flips the global "show trajectories" preference; the renderers read it each frame. */
  private void toggleTrajectories() {
    DisplaySettings settings = context.displaySettings();
    settings.setTrajectoriesVisible(!settings.isTrajectoriesVisible());
  }

  /**
   * Asks for the mission management window, which opens it or brings it to the front when it is
   * already open. The <i>Manage</i> button publishes it and never closes the window.
   */
  private void publishOpenManagement() {
    context.eventBus().publishUiNavigation(new EventBus.UiNavigationEvent.OpenMissionManagement());
  }

  private void publishOpenWizard() {
    context.eventBus().publishUiNavigation(new EventBus.UiNavigationEvent.OpenMissionWizard());
  }

  /**
   * Asks for the scenario browser. Which mode it opens in is decided here and nowhere else — the
   * window is built per opening and never switches mode once up.
   */
  private void publishOpenScenarioBrowser(ScenarioBrowserMode mode) {
    context
        .eventBus()
        .publishUiNavigation(new EventBus.UiNavigationEvent.OpenScenarioBrowser(mode));
  }

  /**
   * Opens the quit confirmation. The dialog registers itself as a surface, so ESC cancels it the
   * same way the Cancel button does.
   */
  private void confirmQuit() {
    if (quitDialog != null) return;

    quitDialog = new ConfirmDialog("Quit OrbitLab?", "Quit", Look.PRIMARY);
    quitDialog.setOnCancel(this::closeQuitDialog);
    quitDialog.setOnConfirm(
        () -> {
          closeQuitDialog();
          getApplication().stop();
        });
    quitDialog.attachTo(context.guiGraph().getModalNode());
    // Registered only now: before attachTo, isVisible() (and the dialog itself) would report
    // open with nothing yet on screen, which HudSurface's contract does not allow.
    quitDialogHandle =
        context
            .hudSurfaces()
            .register(
                new HudSurface(
                    HudSurface.QUIT_DIALOG,
                    UiLayers.DIALOG,
                    quitDialog::isVisible,
                    this::closeQuitDialog));
  }

  private void closeQuitDialog() {
    if (quitDialog != null) {
      quitDialog.close();
      quitDialog = null;
    }
    HudSurfaces.closeQuietly(quitDialogHandle, logger);
    quitDialogHandle = null;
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
