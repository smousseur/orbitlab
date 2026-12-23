package com.smousseur.orbitlab.states.mission;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.DisplaySettings;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import com.smousseur.orbitlab.states.time.MissionTimelineVisibility;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.menu.AppMenuBar;
import com.smousseur.orbitlab.ui.menu.AppMenuItem;
import com.smousseur.orbitlab.ui.menu.AppMenuSpec;
import java.util.List;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Owns the menu bar in the band at the top of the screen: what its four menus hold, which one is
 * open, and what each entry does.
 *
 * <p>The entries open nothing themselves. The free windows go through the window list, which
 * decides between opening, raising and closing; the windows owned by other states are asked for by
 * an {@link EventBus} event, and the display settings are flipped in place, their renderers reading
 * them every frame.
 */
public final class AppMenuBarAppState extends BaseAppState {

  private static final Logger logger = LogManager.getLogger(AppMenuBarAppState.class);

  private static final String MENU_ORBITLAB = "orbitlab";
  private static final String MENU_WINDOWS = "windows";
  private static final String MENU_SHOW = "show";
  private static final String MENU_HELP = "help";

  /** Opens the mission creation wizard. */
  private static final String ITEM_NEW_MISSION = "newMission";

  /** Opens the workspace browser to read a saved session. */
  private static final String ITEM_OPEN_WORKSPACE = "openWorkspace";

  /** Writes the open workspace again, or opens the browser when there is none. */
  private static final String ITEM_SAVE_WORKSPACE = "saveWorkspace";

  /** Opens the workspace browser to write the current session under a name. */
  private static final String ITEM_SAVE_WORKSPACE_AS = "saveWorkspaceAs";

  /** Quits the application, as the cross of its window does. */
  private static final String ITEM_QUIT = "quit";

  /**
   * Opens the MISSIONS panel, brings it to the front when another window covers it, and closes it
   * otherwise; carries a check mark, like the four entries below.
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
   * Same rule as {@link #ITEM_MISSION_PANEL}, for the time capsule. Never greyed: the clock always
   * has something to show; opening it turns the preference back on.
   */
  private static final String ITEM_TIMELINE = "timeline";

  /**
   * Same rule as {@link #ITEM_TELEMETRY}, for the mission timeline window. Greyed while there is no
   * computed, visible mission to follow.
   */
  private static final String ITEM_MISSION_TIMELINE = "missionTimeline";

  /** Puts every window, open or closed, back where it opened before the user moved it. */
  private static final String ITEM_RESET_POSITIONS = "resetPositions";

  /**
   * Toggles whether the orbits of the planets and of the Moon are drawn; their points stay. Global,
   * on by default.
   */
  private static final String ITEM_SHOW_ORBITS = "showOrbits";

  /**
   * Toggles whether mission trajectory ribbons are drawn at all — every mission, the followed
   * object included. Global, on by default.
   */
  private static final String ITEM_SHOW_TRAJECTORIES = "showTrajectories";

  /**
   * Toggles whether jettisoned debris are shown beyond their close-range 3D mesh (far-range icon
   * and ground track). Global, off by default.
   */
  private static final String ITEM_SHOW_DEBRIS = "showDebris";

  /**
   * Toggles whether the names of the planets, the missions and the debris are drawn; a hovered
   * point shows its name all the same. Global, on by default.
   */
  private static final String ITEM_SHOW_LABELS = "showLabels";

  /**
   * Same rule as {@link #ITEM_MISSION_PANEL}, for the help, which opens on the window the user is
   * on.
   */
  private static final String ITEM_HELP = "openHelp";

  /** Opens the window that says which version of the application runs. */
  private static final String ITEM_ABOUT = "about";

  /**
   * The four menus, in the order their titles read from the left. Public so that the tests of the
   * bar lay out the menus the application really shows.
   */
  public static final List<AppMenuSpec> MENUS =
      List.of(
          AppMenuSpec.of(
                  MENU_ORBITLAB,
                  "ORBITLAB",
                  List.of(
                      AppMenuItem.action(ITEM_NEW_MISSION, "New mission...", "wizard/icon-plus"),
                      AppMenuItem.action(
                          ITEM_OPEN_WORKSPACE, "Open workspace...", "workspace/icon-open"),
                      AppMenuItem.action(
                          ITEM_SAVE_WORKSPACE, "Save workspace", "workspace/icon-save"),
                      AppMenuItem.action(
                          ITEM_SAVE_WORKSPACE_AS, "Save workspace as...", "workspace/icon-save-as"),
                      AppMenuItem.action(ITEM_QUIT, "Quit", "common/icon-close")
                          .withSeparatorBefore()))
              .withIcon("brand/orbitlab-16"),
          AppMenuSpec.of(
              MENU_WINDOWS,
              "WINDOWS",
              List.of(
                  AppMenuItem.toggle(ITEM_MISSION_PANEL, "Missions", "missions/icon-action-view"),
                  AppMenuItem.toggle(
                      ITEM_MANAGE_MISSIONS, "Mission management", "missions/icon-action-manage"),
                  AppMenuItem.toggle(ITEM_TELEMETRY, "Telemetry", "missions/icon-action-telemetry"),
                  AppMenuItem.toggle(ITEM_TIMELINE, "Timeline", "missions/icon-action-clock"),
                  AppMenuItem.toggle(
                      ITEM_MISSION_TIMELINE, "Mission timeline", "missions/icon-action-timeline"),
                  AppMenuItem.action(
                          ITEM_RESET_POSITIONS, "Reset positions", "missions/icon-action-reset")
                      .withSeparatorBefore())),
          AppMenuSpec.of(
                  MENU_SHOW,
                  "SHOW",
                  List.of(
                      AppMenuItem.toggle(ITEM_SHOW_ORBITS, "Orbits"),
                      AppMenuItem.toggle(ITEM_SHOW_TRAJECTORIES, "Trajectories"),
                      AppMenuItem.toggle(ITEM_SHOW_DEBRIS, "Debris"),
                      AppMenuItem.toggle(ITEM_SHOW_LABELS, "Labels")))
              .staysOpenAfterAChoice(),
          AppMenuSpec.of(
                  MENU_HELP,
                  "?",
                  List.of(
                      AppMenuItem.toggle(ITEM_HELP, "Help"),
                      AppMenuItem.action(ITEM_ABOUT, "About")))
              .standsAtTheRightEnd());

  private final ApplicationContext context;
  private final AppMenuModel model = new AppMenuModel(MENUS);

  private AppMenuBar bar;
  private AutoCloseable surfaceHandle;

  public AppMenuBarAppState(ApplicationContext context) {
    this.context = Objects.requireNonNull(context, "context");
  }

  @Override
  protected void initialize(Application app) {
    bar = new AppMenuBar(context.guiGraph().getMissionPanelNode(), MENUS);
    bar.layout(app.getCamera().getWidth(), app.getCamera().getHeight());
    bar.setOnTitleClicked(
        menuId -> {
          model.clickTitle(menuId);
          syncMenu();
        });
    bar.setOnTitleEntered(
        menuId -> {
          if (model.isOpen()) {
            model.hoverTitle(menuId);
            syncMenu();
          }
        });
    bar.setOnDismiss(
        () -> {
          model.close();
          syncMenu();
        });
    bar.setOnItemClicked(id -> model.select(id).ifPresent(this::runMenuAction));

    surfaceHandle =
        context
            .hudSurfaces()
            .register(
                new HudSurface(
                    HudSurface.APP_MENU,
                    UiLayers.MENU_DROPDOWN,
                    model::isOpen,
                    () -> {
                      model.close();
                      syncMenu();
                    }));
    syncMenu();
  }

  @Override
  public void update(float tpf) {
    if (bar != null) {
      bar.update(getApplication().getCamera());
    }
  }

  @Override
  protected void cleanup(Application app) {
    HudSurfaces.closeQuietly(surfaceHandle, logger);
    surfaceHandle = null;
    if (bar != null) {
      bar.close();
      bar = null;
    }
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}

  /** Runs the action an enabled entry stands for. The model has already closed its menu, or not. */
  private void runMenuAction(String itemId) {
    switch (itemId) {
      case ITEM_NEW_MISSION -> publish(new EventBus.UiNavigationEvent.OpenMissionWizard());
      case ITEM_OPEN_WORKSPACE ->
          publish(new EventBus.UiNavigationEvent.OpenWorkspaceBrowser(WorkspaceBrowserMode.OPEN));
      case ITEM_SAVE_WORKSPACE -> publish(new EventBus.UiNavigationEvent.SaveWorkspace());
      case ITEM_SAVE_WORKSPACE_AS ->
          publish(new EventBus.UiNavigationEvent.OpenWorkspaceBrowser(WorkspaceBrowserMode.SAVE));
      case ITEM_QUIT -> publish(new EventBus.UiNavigationEvent.QuitApplication());
      case ITEM_MISSION_PANEL -> activatePanel();
      case ITEM_MANAGE_MISSIONS -> activateManagement();
      case ITEM_TELEMETRY -> activateTelemetry();
      case ITEM_TIMELINE -> activateTimeline();
      case ITEM_MISSION_TIMELINE -> activateMissionTimeline();
      case ITEM_RESET_POSITIONS -> resetPositions();
      case ITEM_SHOW_ORBITS -> toggleOrbits();
      case ITEM_SHOW_TRAJECTORIES -> toggleTrajectories();
      case ITEM_SHOW_DEBRIS -> toggleDebris();
      case ITEM_SHOW_LABELS -> toggleLabels();
      case ITEM_HELP -> context.helpState().toggle();
      case ITEM_ABOUT -> publish(new EventBus.UiNavigationEvent.OpenAbout());
      default -> throw new IllegalStateException("Unwired menu item: " + itemId);
    }
    syncMenu();
  }

  /**
   * Pushes the model's state onto the bar. The check marks of the six windows are read from the
   * window list, which every window registers in; asking the states that own them directly is
   * forbidden by {@code CLAUDE.md}. <i>Telemetry</i> is enabled only while an object is followed,
   * and <i>Mission timeline</i> only while that object's mission has a track to show.
   *
   * <p>{@code syncMenu()} runs only on interactions with the bar, so the marks and the enabled
   * state are correct every time a menu opens — the only moment they are visible. A window asked
   * for by an event opens on the next frame, after this ran: its mark is set at the next opening.
   */
  private void syncMenu() {
    if (bar == null) return;
    model.setChecked(ITEM_MISSION_PANEL, context.hudWindows().isOpen(HudWindow.MISSION_PANEL));
    model.setChecked(
        ITEM_MANAGE_MISSIONS, context.hudWindows().isOpen(HudWindow.MISSION_MANAGEMENT));
    model.setChecked(ITEM_TELEMETRY, context.hudWindows().isOpen(HudWindow.TELEMETRY));
    model.setEnabled(ITEM_TELEMETRY, context.missionContext().getTelemetryFocus() != null);
    model.setChecked(ITEM_TIMELINE, context.hudWindows().isOpen(HudWindow.TIMELINE));
    model.setChecked(
        ITEM_MISSION_TIMELINE, context.hudWindows().isOpen(HudWindow.MISSION_TIMELINE));
    model.setEnabled(
        ITEM_MISSION_TIMELINE, MissionTimelineVisibility.isAvailable(context.missionContext()));
    model.setChecked(ITEM_SHOW_ORBITS, context.displaySettings().isOrbitsVisible());
    model.setChecked(ITEM_SHOW_TRAJECTORIES, context.displaySettings().isTrajectoriesVisible());
    model.setChecked(ITEM_SHOW_DEBRIS, context.displaySettings().isDebrisVisible());
    model.setChecked(ITEM_SHOW_LABELS, context.displaySettings().isLabelsVisible());
    model.setChecked(ITEM_HELP, context.hudWindows().isOpen(HudWindow.HELP));
    bar.setOpenMenu(model.openMenu().orElse(null));
    for (AppMenuItem item : model.items()) {
      bar.setEnabled(item.id(), model.isEnabled(item.id()));
      if (item.isToggle()) {
        bar.setChecked(item.id(), model.isChecked(item.id()));
      }
    }
  }

  /**
   * Opens the MISSIONS panel by an event its state reads on its next update; the window list
   * accepts the panel being raised before it is on screen.
   */
  private void activatePanel() {
    context
        .hudWindows()
        .activateFromMenu(
            HudWindow.MISSION_PANEL,
            () -> publish(new EventBus.UiNavigationEvent.OpenMissionDisplay()));
  }

  /** Same as {@link #activatePanel()}, by the event the <i>Manage</i> button publishes. */
  private void activateManagement() {
    context
        .hudWindows()
        .activateFromMenu(
            HudWindow.MISSION_MANAGEMENT,
            () -> publish(new EventBus.UiNavigationEvent.OpenMissionManagement()));
  }

  /** Turns the preference back on; {@code TelemetryWidgetAppState} shows the window from it. */
  private void activateTelemetry() {
    context
        .hudWindows()
        .activateFromMenu(
            HudWindow.TELEMETRY, () -> context.displaySettings().setTelemetryVisible(true));
  }

  /** Turns the preference back on; {@code TimelineWidgetAppState} shows the capsule from it. */
  private void activateTimeline() {
    context
        .hudWindows()
        .activateFromMenu(
            HudWindow.TIMELINE, () -> context.displaySettings().setTimelineVisible(true));
  }

  /** Turns the preference back on; {@code MissionTimelineAppState} shows the window from it. */
  private void activateMissionTimeline() {
    context
        .hudWindows()
        .activateFromMenu(
            HudWindow.MISSION_TIMELINE,
            () -> context.displaySettings().setMissionTimelineVisible(true));
  }

  /** Forgets first: a window with no place kept is put where it first opens. */
  private void resetPositions() {
    context.windowPlaces().forgetAll();
    context.hudWindows().placeAll();
  }

  /** Flips the global "show orbits" preference; the scene state reads it each frame. */
  private void toggleOrbits() {
    DisplaySettings settings = context.displaySettings();
    settings.setOrbitsVisible(!settings.isOrbitsVisible());
  }

  /** Flips the global "show labels" preference; the icons are given it each frame. */
  private void toggleLabels() {
    DisplaySettings settings = context.displaySettings();
    settings.setLabelsVisible(!settings.isLabelsVisible());
  }

  /** Flips the global "show trajectories" preference; the renderers read it each frame. */
  private void toggleTrajectories() {
    DisplaySettings settings = context.displaySettings();
    settings.setTrajectoriesVisible(!settings.isTrajectoriesVisible());
  }

  /** Flips the global "show debris" preference; the renderers read it each frame. */
  private void toggleDebris() {
    DisplaySettings settings = context.displaySettings();
    settings.setDebrisVisible(!settings.isDebrisVisible());
  }

  private void publish(EventBus.UiNavigationEvent event) {
    context.eventBus().publishUiNavigation(event);
  }
}
