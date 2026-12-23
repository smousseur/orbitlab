package com.smousseur.orbitlab.states.mission;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HelpTopic;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.settings.SettingsFile;
import com.smousseur.orbitlab.app.settings.SettingsStore;
import com.smousseur.orbitlab.engine.ApplicationWindow;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceCapture;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceLoadReport;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceSession;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceStore;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceFile;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceMission;
import com.smousseur.orbitlab.ui.Shortcuts;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.form.ConfirmDialog;
import com.smousseur.orbitlab.ui.form.UnsavedWork;
import com.smousseur.orbitlab.ui.mission.wizard.WizardPrefill;
import com.smousseur.orbitlab.ui.mission.workspace.WorkspaceBrowserWidget;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Owner of the workspace browser, and the only place a session is swapped.
 *
 * <p>It knows nothing of the menu that opens it and the menu knows nothing of it: the two speak
 * through {@link EventBus} and {@link ApplicationContext}, and the project rule against {@code
 * getState()} admits no exception here.
 *
 * <p>It also remembers which workspace is open, so that Ctrl+S and the menu write it again without
 * a window, and says in the title of the application which one it is and whether it has to be
 * saved.
 *
 * <p>The missions are left in two ways, by quitting and by opening another workspace, and neither
 * loses anything without a word: {@link #leaveThen} asks first.
 *
 * <p><b>The file is entirely converted before a single current mission is destroyed.</b> {@link
 * WorkspaceSession#restore} has already returned its entries by the time anything is removed, so a
 * corrupt or half-readable file costs a message and nothing else — never the session on screen.
 */
public final class WorkspaceAppState extends BaseAppState {

  private static final Logger logger = LogManager.getLogger(WorkspaceAppState.class);

  private static final String ACTION_CTRL = "workspace.ctrl";
  private static final String ACTION_SAVE = "workspace.save";

  /**
   * How often the missions are compared with those of the open workspace. Ten missions take 0.6 ms
   * to write down: too much to be spent on every frame, nothing once a second.
   */
  private static final float TITLE_SECONDS = 1f;

  private final ApplicationContext context;
  private final WorkspaceStore store;
  private final SettingsStore settings;
  private final OpenWorkspace openWorkspace = new OpenWorkspace();

  /** jME maps single keys, never two at once: whether Ctrl is held is kept here. */
  private final ActionListener saveKeys =
      new ActionListener() {
        private boolean ctrlHeld;

        @Override
        public void onAction(String name, boolean isPressed, float tpf) {
          if (ACTION_CTRL.equals(name)) {
            ctrlHeld = isPressed;
          } else if (isPressed && ctrlHeld && !Shortcuts.areMuted(context.hudSurfaces())) {
            context.eventBus().publishUiNavigation(new EventBus.UiNavigationEvent.SaveWorkspace());
          }
        }
      };

  private InputManager inputManager;
  private String title;
  private float titleAge;

  private WorkspaceBrowserModel model;
  private WorkspaceBrowserWidget browser;
  private AutoCloseable surfaceHandle;

  /** Held while the browser is open: what makes it the subject of the help. */
  private AutoCloseable helpHandle;

  /** What waits for the missions to be saved, or {@code null} when saving is all that is asked. */
  private Runnable onceSaved;

  private ConfirmDialog confirmDialog;
  private AutoCloseable confirmDialogHandle;

  /**
   * @param context the application context
   * @param store where workspaces are read and written
   * @param settings where the settings of the application are kept, written with each workspace
   */
  public WorkspaceAppState(
      ApplicationContext context, WorkspaceStore store, SettingsStore settings) {
    this.context = Objects.requireNonNull(context, "context");
    this.store = Objects.requireNonNull(store, "store");
    this.settings = Objects.requireNonNull(settings, "settings");
  }

  @Override
  protected void initialize(Application app) {
    surfaceHandle =
        context
            .hudSurfaces()
            .register(
                new HudSurface(
                    HudSurface.WORKSPACE_BROWSER,
                    () -> browser == null ? UiLayers.MODAL : browser.depth(),
                    this::isBrowserVisible,
                    this::closeBrowser));
    inputManager = app.getInputManager();
    inputManager.addMapping(
        ACTION_CTRL, new KeyTrigger(KeyInput.KEY_LCONTROL), new KeyTrigger(KeyInput.KEY_RCONTROL));
    inputManager.addMapping(ACTION_SAVE, new KeyTrigger(KeyInput.KEY_S));
    inputManager.addListener(saveKeys, ACTION_CTRL, ACTION_SAVE);
  }

  @Override
  protected void cleanup(Application app) {
    inputManager.removeListener(saveKeys);
    inputManager.deleteMapping(ACTION_CTRL);
    inputManager.deleteMapping(ACTION_SAVE);
    inputManager = null;
    closeConfirmDialog();
    closeBrowser();
    HudSurfaces.closeQuietly(surfaceHandle, logger);
    surfaceHandle = null;
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}

  @Override
  public void update(float tpf) {
    EventBus.UiNavigationEvent.OpenWorkspaceBrowser open =
        context.eventBus().pollOpenWorkspaceBrowser();
    if (open != null) {
      openBrowser(open.mode());
    }
    if (context.eventBus().pollSaveWorkspace() != null) {
      openWorkspace
          .name()
          .ifPresentOrElse(this::saveWorkspace, () -> openBrowser(WorkspaceBrowserMode.SAVE));
    }
    if (context.eventBus().pollQuitApplication() != null) {
      leaveThen(null, getApplication()::stop);
    }
    titleAge += tpf;
    if (titleAge >= TITLE_SECONDS) {
      showTitle(currentMissions());
    }
    if (confirmDialog != null) {
      confirmDialog.update(getApplication().getCamera());
    }
    if (browser != null) {
      browser.update(tpf, getApplication().getCamera());
    }
  }

  /** The missions a save would write now. */
  private List<WorkspaceMission> currentMissions() {
    return WorkspaceSession.missionsOf(
        context.missionContext().getMissions(), WizardPrefill::fromEntry);
  }

  private void showTitle(List<WorkspaceMission> missions) {
    titleAge = 0f;
    String current = openWorkspace.title(missions);
    if (!current.equals(title)) {
      title = current;
      getApplication().getContext().setTitle(current);
    }
  }

  private boolean isBrowserVisible() {
    return browser != null && browser.isVisible();
  }

  /**
   * Opens the browser in the requested mode, rebuilding both model and window.
   *
   * <p>Neither survives a closing: the mode is fixed for the life of a window, and the listing is
   * read from disk each time — a workspace saved by another instance since the last opening has to
   * show up.
   */
  private void openBrowser(WorkspaceBrowserMode mode) {
    closeBrowser();

    model = listing(mode);
    browser =
        new WorkspaceBrowserWidget(mode, context.hudSurfaces().isOpen(HudSurface.MISSION_WIZARD));
    browser.setOnCancel(this::closeBrowser);
    browser.setOnConfirm(this::confirmSelection);
    browser.setOnRowClicked(
        name -> {
          model.select(name);
          browser.setName(model.typedName());
          syncBrowser();
        });
    browser.setOnNameChanged(
        name -> {
          model.setTypedName(name);
          syncBrowser();
        });
    browser.setOnHelp(context.helpState()::toggle);
    browser.attachTo(context.guiGraph().getModalNode());
    helpHandle = context.helpState().explain(() -> HelpTopic.WORKSPACES, browser::drawnArea);
    syncBrowser();
  }

  /**
   * Pushes the model onto the window, the way {@code MissionDisplayPanelAppState} syncs its menu.
   */
  private void syncBrowser() {
    if (browser == null || model == null) return;
    List<WorkspaceBrowserWidget.Row> rows = new ArrayList<>();
    for (WorkspaceBrowserModel.Entry entry : model.entries()) {
      rows.add(new WorkspaceBrowserWidget.Row(entry.name(), entry.savedAt(), entry.missionCount()));
    }
    browser.setFolderError(model.folderError().orElse(null));
    browser.setRows(rows, model.selectedName().orElse(null));
    browser.setConfirmEnabled(model.isConfirmEnabled());
  }

  private void closeBrowser() {
    if (browser != null) {
      browser.close();
      browser = null;
    }
    HudSurfaces.closeQuietly(helpHandle, logger);
    helpHandle = null;
    model = null;
    onceSaved = null;
  }

  /**
   * Reads what the list can say about each workspace without opening it.
   *
   * <p>A file that cannot be parsed is <b>still listed</b>, with no date and no count. Hiding it
   * would leave the user staring at a name that exists on disk and nowhere on screen; listed, it
   * says what it is, and confirming it fails with the reason.
   *
   * <p>A folder that cannot be listed leaves the list empty and says why, in the list itself: the
   * window is on screen when the reading fails, and a word anywhere else would be read after it.
   */
  private WorkspaceBrowserModel listing(WorkspaceBrowserMode mode) {
    List<String> names;
    try {
      names = store.list();
    } catch (RuntimeException e) {
      logger.error("Workspace folder {} cannot be listed", store.directory(), e);
      return WorkspaceBrowserModel.unreadable(mode, MissionEntry.describeFailure(e));
    }

    List<WorkspaceBrowserModel.Entry> entries = new ArrayList<>();
    for (String name : names) {
      try {
        WorkspaceFile file = store.read(name);
        entries.add(new WorkspaceBrowserModel.Entry(name, file.savedAt(), file.missions().size()));
      } catch (RuntimeException e) {
        logger.warn("Workspace '{}' cannot be read: {}", name, e.getMessage());
        entries.add(new WorkspaceBrowserModel.Entry(name, null, 0));
      }
    }
    return new WorkspaceBrowserModel(mode, entries);
  }

  /**
   * Runs the confirm button: straight through, or behind a question when something would be lost.
   *
   * <p>Two irreversible gestures, two questions: opening replaces the missions on screen, saving
   * over another workspace replaces its file. The open one is written again without a question, as
   * it is by <i>Save workspace</i>.
   */
  private void confirmSelection() {
    if (model == null) return;
    String name = model.targetName().orElse(null);
    if (name == null) return;

    if (model.mode() == WorkspaceBrowserMode.SAVE) {
      boolean isOpenOne = openWorkspace.name().filter(name::equals).isPresent();
      if (model.wouldOverwrite() && !isOpenOne) {
        askThen(ConfirmDialog.forLossOf("Overwrite", name), () -> saveUnder(name));
      } else {
        saveUnder(name);
      }
      return;
    }
    leaveThen(name, () -> openWorkspace(name));
  }

  /** Saves under the name given in the browser, then goes on with what was waiting for it. */
  private void saveUnder(String name) {
    Runnable next = onceSaved;
    if (saveWorkspace(name) && next != null) {
      next.run();
    }
  }

  /**
   * Leaves the missions of the session for something else, at once when nothing would be lost, and
   * otherwise once the user has said what becomes of them. A question already on screen is
   * cancelled first: the cross of the window can be clicked over any of them. So is the list that
   * was waiting for a name to leave them.
   *
   * @param opening the workspace they are left for, or {@code null} to quit
   * @param next what to do once they are saved or given up
   */
  private void leaveThen(String opening, Runnable next) {
    context
        .hudSurfaces()
        .topmostOpen()
        .filter(surface -> surface.layer() >= UiLayers.DIALOG)
        .ifPresent(HudSurface::dismiss);
    if (onceSaved != null) {
      closeBrowser();
    }

    // Before the missions are read: one that ends in between has published its result by the time
    // it no longer counts, and would otherwise be neither under way nor to be saved.
    int computations = computationsToLose();
    UnsavedWork work =
        new UnsavedWork(
            openWorkspace.name().orElse(null),
            opening,
            openWorkspace.unsaved(currentMissions()),
            computations);
    if (work.isNone()) {
      next.run();
      return;
    }
    askThen(ConfirmDialog.forUnsaved(work), () -> saveThen(next));
    confirmDialog.setOnDiscard(
        () -> {
          closeConfirmDialog();
          next.run();
        });
    ApplicationWindow.bringToFront(getApplication().getContext());
  }

  /**
   * How many computations leaving the missions would stop for good, launch window searches
   * included. A mission flown again from its workspace is not one: its file holds what it flies.
   *
   * <p>Told by the progress and not by the status, which says a mission is ready a moment before
   * its trajectory is there to be saved.
   */
  private int computationsToLose() {
    return (int)
        context.missionContext().getMissions().stream()
            .filter(entry -> entry.getProgress().isPresent())
            .filter(entry -> entry.getPendingSolutions().isEmpty())
            .count();
  }

  /** Saves the open workspace, or asks for the name of a new one, and only then goes on. */
  private void saveThen(Runnable next) {
    String name = openWorkspace.name().orElse(null);
    if (name == null) {
      openBrowser(WorkspaceBrowserMode.SAVE);
      onceSaved = next;
    } else if (saveWorkspace(name)) {
      next.run();
    }
  }

  private void askThen(ConfirmDialog dialog, Runnable action) {
    if (confirmDialog != null) return;

    confirmDialog = dialog;
    confirmDialog.setOnCancel(this::closeConfirmDialog);
    confirmDialog.setOnConfirm(
        () -> {
          closeConfirmDialog();
          action.run();
        });
    confirmDialog.attachTo(context.guiGraph().getModalNode());
    // Registered only now: before attachTo, isVisible() would report open with nothing yet on
    // screen, which HudSurface's contract does not allow.
    confirmDialogHandle =
        context
            .hudSurfaces()
            .register(
                new HudSurface(
                    HudSurface.WORKSPACE_DIALOG,
                    UiLayers.DIALOG,
                    confirmDialog::isVisible,
                    this::closeConfirmDialog));
  }

  private void closeConfirmDialog() {
    if (confirmDialog != null) {
      confirmDialog.close();
      confirmDialog = null;
    }
    HudSurfaces.closeQuietly(confirmDialogHandle, logger);
    confirmDialogHandle = null;
  }

  /**
   * Writes the missions under a name, and tells how it went on a card.
   *
   * @return whether the file holds them all
   */
  private boolean saveWorkspace(String name) {
    try {
      WorkspaceCapture captured =
          WorkspaceSession.capture(
              context.missionContext().getMissions(),
              WizardPrefill::fromEntry,
              context.clock().now(),
              context.displaySettings());
      WorkspaceFile file = captured.file();
      store.write(name, file);
      settings.write(SettingsFile.of(context.displaySettings(), context.windowPlaces()));
      logger.info("Workspace '{}' saved with {} mission(s)", name, file.missions().size());
      openWorkspace.hold(name, file.missions());
      showTitle(file.missions());
      if (captured.leftOut().isEmpty()) {
        context.eventBus().publishWorkspaceSaved(name);
      } else {
        context.eventBus().publishNotice(leftOut(name, captured.leftOut()));
      }
      closeBrowser();
      return captured.leftOut().isEmpty();
    } catch (RuntimeException e) {
      // Caught wide, and on purpose: this runs on the render thread, where an escaping exception
      // takes the frame loop with it. The window stays open on a failure — the user still has the
      // name they typed, and closing would leave them with a card and nothing to try again with.
      logger.error("Workspace '{}' could not be saved", name, e);
      context
          .eventBus()
          .publishNotice(
              new EventBus.Notice(
                  "Could not save \"", name, "\"", MissionEntry.describeFailure(e)));
      return false;
    }
  }

  /**
   * The card of the missions a save had to leave out: one for all of them, a line each.
   *
   * @param workspace the name the workspace was saved under
   * @param leftOut the missions it does not hold
   * @return the card to publish
   */
  static EventBus.Notice leftOut(String workspace, List<WorkspaceCapture.LeftOut> leftOut) {
    return new EventBus.Notice(
        missions(leftOut.size()) + " left out of \"",
        workspace,
        "\"",
        lines(leftOut.stream().map(out -> out.missionName() + ": " + out.reason()).toList()));
  }

  /**
   * The card of the missions an opened workspace could not restore: one for all of them, a line
   * each.
   *
   * @param rejections the missions not restored
   * @return the card to publish
   */
  static EventBus.Notice notRestored(List<WorkspaceLoadReport.Rejection> rejections) {
    return new EventBus.Notice(
        missions(rejections.size()) + " not restored",
        "",
        "",
        lines(
            rejections.stream()
                .map(rejection -> rejection.missionName() + ": " + rejection.reason())
                .toList()));
  }

  private static String missions(int count) {
    return count + (count == 1 ? " mission" : " missions");
  }

  private static String lines(List<String> lines) {
    return String.join("\n", lines);
  }

  /**
   * Replaces the session with the one the file describes.
   *
   * <p>The order is the invariant of §6.3 and not a matter of taste: the file is read and converted
   * <b>first</b>, and only a report in hand authorises destroying anything. The clock follows,
   * because the orchestrator hides a mission whose ephemeris starts after the current instant — a
   * workspace whose missions launch in six months would otherwise restore into a black screen.
   */
  private void openWorkspace(String name) {
    WorkspaceLoadReport report;
    EventBus eventBus = context.eventBus();
    eventBus.publishUiNavigation(new EventBus.UiNavigationEvent.OpenMissionManagement());
    try {
      report = WorkspaceSession.restore(store.read(name));
    } catch (RuntimeException e) {
      // Nothing has been destroyed at this point, and nothing will be: a file that cannot be read
      // costs a card and leaves the session exactly as it was.
      logger.error("Workspace '{}' could not be opened", name, e);
      eventBus.publishNotice(
          new EventBus.Notice("Could not open \"", name, "\"", MissionEntry.describeFailure(e)));
      return;
    }

    MissionContext missionContext = context.missionContext();
    // Through the event bus rather than by hand: the orchestrator owns the renderers, and it is the
    // only place that can dispose one and drop a camera that was following it.
    for (MissionEntry entry : List.copyOf(missionContext.getMissions())) {
      eventBus.publishMissionAction(entry.id(), EventBus.MissionAction.DELETE);
    }
    missionContext.setSelectedMissionId(null);
    missionContext.setTelemetryFocusMissionId(null);

    for (MissionEntry entry : report.missions()) {
      missionContext.addMission(entry);
    }
    // The restored missions alone: those they replace are still in the context until the
    // orchestrator has served their deletion.
    List<WorkspaceMission> restored =
        WorkspaceSession.missionsOf(report.missions(), WizardPrefill::fromEntry);
    if (report.isWhole()) {
      openWorkspace.hold(name, restored);
    } else {
      openWorkspace.holdWithoutName(restored);
    }
    showTitle(restored);
    if (report.hasClockDate()) {
      context.clock().seek(report.clockDate());
    }
    report.display().applyTo(context.displaySettings());
    // Submitted last, once every mission is registered: the orchestrator resolves the request
    // against the context, and a mission not yet in it would simply be dropped.
    Set<MissionId> relaunched = new HashSet<>();
    for (MissionEntry entry : report.missions()) {
      if (entry.getPendingSolutions().isPresent()) {
        eventBus.publishMissionAction(entry.id(), EventBus.MissionAction.OPTIMIZE);
        relaunched.add(entry.id());
      }
    }
    if (!relaunched.isEmpty()) {
      eventBus.publishRelaunchedMissions(relaunched);
    }

    logger.info(
        "Workspace '{}' opened: {} mission(s) restored, {} rejected",
        name,
        report.missions().size(),
        report.rejections().size());
    for (WorkspaceLoadReport.Rejection rejection : report.rejections()) {
      logger.warn("Mission '{}' was not restored: {}", rejection.missionName(), rejection.reason());
    }
    if (report.hasRejections()) {
      eventBus.publishNotice(notRestored(report.rejections()));
    }
    closeBrowser();
  }
}
