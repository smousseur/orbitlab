package com.smousseur.orbitlab.states.mission;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HelpTopic;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.window.problem.MissionScheduler;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.form.ConfirmDialog;
import com.smousseur.orbitlab.ui.mission.wizard.MissionWizardStep;
import com.smousseur.orbitlab.ui.mission.wizard.MissionWizardWidget;
import com.smousseur.orbitlab.ui.mission.wizard.WizardPrefill;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class MissionWizardAppState extends BaseAppState {
  private static final Logger logger = LogManager.getLogger(MissionWizardAppState.class);

  private final ApplicationContext context;
  private MissionWizardWidget widget;
  private AutoCloseable surfaceHandle;

  /** Held while the wizard is open: what makes its current step the subject of the help. */
  private AutoCloseable helpHandle;

  private ConfirmDialog discardDialog;
  private AutoCloseable discardDialogHandle;

  private ExecutorService creationExecutor;
  private MissionCreation creation;

  /**
   * Where the open wizard searches the launch windows of the mission it describes. Its own thread
   * and not the creation's: a search answers a keystroke, and must not queue behind a creation that
   * flies a lunar mission for a minute or more.
   */
  private ExecutorService windowSearchExecutor;

  /** True while the open wizard is editing an existing mission, which changes what we ask. */
  private boolean editing;

  public MissionWizardAppState(ApplicationContext context) {
    this.context = context;
  }

  public boolean isWizardVisible() {
    return widget != null && widget.isVisible();
  }

  @Override
  protected void initialize(Application app) {
    surfaceHandle =
        context
            .hudSurfaces()
            .register(
                new HudSurface(
                    HudSurface.MISSION_WIZARD,
                    UiLayers.MODAL,
                    this::isWizardVisible,
                    this::confirmDiscard));
    creationExecutor = Executors.newSingleThreadExecutor(r -> daemon(r, "mission-creator"));
    windowSearchExecutor =
        Executors.newSingleThreadExecutor(r -> daemon(r, "launch-window-search"));
    creation =
        new MissionCreation(
            context.missionContext(),
            MissionScheduler::schedule,
            creationExecutor,
            context.eventBus());
  }

  private static Thread daemon(Runnable task, String name) {
    Thread thread = new Thread(task, name);
    thread.setDaemon(true);
    return thread;
  }

  @Override
  protected void cleanup(Application app) {
    closeDiscardDialog();
    closeWizard();
    HudSurfaces.closeQuietly(surfaceHandle, logger);
    surfaceHandle = null;
    if (creationExecutor != null) {
      creationExecutor.shutdownNow();
      creationExecutor = null;
      creation = null;
    }
    if (windowSearchExecutor != null) {
      windowSearchExecutor.shutdownNow();
      windowSearchExecutor = null;
    }
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}

  @Override
  public void update(float tpf) {
    EventBus bus = context.eventBus();
    EventBus.UiNavigationEvent.OpenMissionWizard open = bus.pollOpenWizard();
    if (open != null) {
      openWizard(open.missionId());
    }
    EventBus.UiNavigationEvent.CreateMission create = bus.pollCreateMission();
    if (create != null) {
      creation.create(create.type(), create.values());
    }
    EventBus.UiNavigationEvent.UpdateMission edit = bus.pollUpdateMission();
    if (edit != null) {
      creation.update(edit.missionId(), edit.values());
    }
    if (discardDialog != null) {
      discardDialog.update(getApplication().getCamera());
    }
    if (widget != null) {
      widget.update(tpf, getApplication().getCamera());
    }
  }

  /**
   * Asks before throwing away an open wizard, on ESC and on the header's cross. Both are easy to
   * hit by accident on a form four steps deep. For ESC that is the whole reason the key stopped
   * quitting the application; closing the wizard without asking would just move the same loss one
   * level down.
   *
   * <p>A mission opened and left as it was has nothing to lose, so its wizard closes at once; a new
   * mission is always asked about. The Cancel button stays immediate — it is already explicit.
   */
  private void confirmDiscard() {
    if (widget == null || discardDialog != null) return;

    if (editing && !widget.isModified()) {
      closeWizard();
      return;
    }
    String question = editing ? "Discard changes?" : "Discard this mission?";
    askThen(new ConfirmDialog(question, "Discard", Look.DANGER), this::closeWizard);
  }

  /**
   * Opens a question above the wizard. Saying no to it, with its Cancel button or with ESC, goes
   * back to the form as it was typed.
   */
  private void askThen(ConfirmDialog dialog, Runnable action) {
    discardDialog = dialog;
    discardDialog.setOnCancel(this::closeDiscardDialog);
    discardDialog.setOnConfirm(
        () -> {
          closeDiscardDialog();
          action.run();
        });
    discardDialog.attachTo(context.guiGraph().getModalNode());
    discardDialogHandle =
        context
            .hudSurfaces()
            .register(
                new HudSurface(
                    HudSurface.DISCARD_DIALOG,
                    UiLayers.DIALOG,
                    discardDialog::isVisible,
                    this::closeDiscardDialog));
  }

  private void closeDiscardDialog() {
    if (discardDialog != null) {
      discardDialog.close();
      discardDialog = null;
    }
    HudSurfaces.closeQuietly(discardDialogHandle, logger);
    discardDialogHandle = null;
  }

  /**
   * Opens the wizard, blank or prefilled on an existing mission.
   *
   * @param missionId the mission to edit, or {@code null} to create a new one
   */
  private void openWizard(MissionId missionId) {
    if (widget != null) return;

    MissionEntry edited = null;
    if (missionId != null) {
      edited = context.missionContext().findMission(missionId).orElse(null);
      MissionSpec spec = edited == null ? null : edited.spec().orElse(null);
      if (spec == null) {
        logger.warn("Edit ignored: mission [{}] is not editable", missionId.shortForm());
        return;
      }
      context.missionContext().setSelectedMissionType(spec.type());
    }

    Map<String, Object> initialValues = edited == null ? null : WizardPrefill.fromEntry(edited);
    MissionEntry entry = edited;

    editing = entry != null;
    widget = new MissionWizardWidget(context, initialValues, windowSearchExecutor);
    widget.setOnCancel(this::closeWizard);
    widget.setOnClose(this::confirmDiscard);
    widget.setOnSubmit(
        entry == null ? values -> submit(null, values) : values -> confirmUpdate(entry, values));
    widget.setOnHelp(context.helpState()::toggle);
    widget.attachTo(context.guiGraph().getModalNode());
    helpHandle =
        context.helpState().explain(() -> topicOf(widget.currentStep()), widget::drawnArea);
    logger.info("Mission Wizard opened{}", editing ? " on [" + entry.id().shortForm() + "]" : "");
  }

  /**
   * Updates a mission, whose trajectory is lost with the description it was computed for: one that
   * has a trajectory is asked about first, under the name the list still shows.
   */
  private void confirmUpdate(MissionEntry edited, Map<String, Object> values) {
    if (edited.getEphemeris().isEmpty()) {
      submit(edited.id(), values);
    } else if (discardDialog == null) {
      askThen(
          ConfirmDialog.forLossOfTrajectory(edited.mission().getName()),
          () -> submit(edited.id(), values));
    }
  }

  /**
   * Hands the aggregated wizard values to the create or the update path, then closes the wizard.
   */
  private void submit(MissionId editedMissionId, Map<String, Object> values) {
    EventBus bus = context.eventBus();
    if (editedMissionId == null) {
      logger.info("Mission Wizard CREATE_MISSION values = {}", values);
      MissionType type = context.missionContext().getSelectedMissionType();
      bus.publishUiNavigation(new EventBus.UiNavigationEvent.CreateMission(type, values));
    } else {
      logger.info(
          "Mission Wizard UPDATE_MISSION [{}] values = {}", editedMissionId.shortForm(), values);
      bus.publishUiNavigation(
          new EventBus.UiNavigationEvent.UpdateMission(editedMissionId, values));
    }
    bus.publishUiNavigation(new EventBus.UiNavigationEvent.OpenMissionManagement());
    closeWizard();
  }

  private static HelpTopic topicOf(MissionWizardStep step) {
    return switch (step) {
      case MISSION -> HelpTopic.WIZARD_MISSION;
      case SITE -> HelpTopic.WIZARD_SITE;
      case PARAMETERS -> HelpTopic.WIZARD_PARAMETERS;
      case LAUNCHER -> HelpTopic.WIZARD_LAUNCHER;
    };
  }

  private void closeWizard() {
    closeDiscardDialog();
    HudSurfaces.closeQuietly(helpHandle, logger);
    helpHandle = null;
    if (widget != null) {
      widget.close();
      widget = null;
      editing = false;
      logger.info("Mission Wizard closed");
    }
  }
}
