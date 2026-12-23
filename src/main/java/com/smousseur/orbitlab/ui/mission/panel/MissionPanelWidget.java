package com.smousseur.orbitlab.ui.mission.panel;

import com.jme3.input.event.MouseButtonEvent;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.form.ConfirmDialog;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.form.WindowDragHandler;
import com.smousseur.orbitlab.ui.form.WindowHeader;
import com.smousseur.orbitlab.ui.mission.detail.MissionDetailView;
import com.smousseur.orbitlab.ui.timeline.TimelineWidget;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.orekit.time.AbsoluteDate;

/**
 * Non-modal mission management window: orchestrates a {@link WindowHeader}, a {@link
 * MissionListView} and a {@link PanelFooter}, at the depth {@code HudWindows} gives it. Per-row
 * actions (Edit / Compute or Stop / Delete) and the footer's next step (Compute, then Watch) are
 * routed to {@link MissionContext} and the {@link EventBus}.
 *
 * <p>It carries no backdrop: the scene below stays live and only the window's own bounds swallow
 * clicks. Its confirmation is another matter — a {@link ConfirmDialog} is blocking by nature and
 * keeps its own veil on the modal layer, above this window.
 */
public class MissionPanelWidget implements AutoCloseable {
  private static final Logger logger = LogManager.getLogger(MissionPanelWidget.class);

  private static final float WINDOW_WIDTH = 720f;
  // Set by the detail screen, which has to hold the longest stage chain, a GEO mission's on a
  // three-core launcher: with its 14 stages the screen draws 429 px under its 20 px top margin,
  // against the 452 this height leaves between the header and the footer. BoxLayout in
  // FillMode.None neither shrinks nor clips its children, so a content area too short does not
  // scroll — it draws over the footer.
  private static final float WINDOW_HEIGHT = 588f;
  private static final float CONTENT_HEIGHT =
      WINDOW_HEIGHT - WindowHeader.HEIGHT - PanelFooter.HEIGHT;

  private final MissionContext missionContext;
  private final EventBus eventBus;
  private final HudSurfaces hudSurfaces;

  private final Container root;
  private final MissionListView listView;
  private final PanelFooter footer;

  /** Modal node the confirmation is attached to; resolved once, at construction. */
  private final Node modalNode;

  private ConfirmDialog confirmDialog;
  private BooleanSupplier questionRelevant = () -> true;
  private AutoCloseable confirmDialogHandle;

  /** Position the window opens at; null means "centre it". Set by the app state on reopening. */
  private Vector3f initialPosition;

  private boolean placed = false;
  private int lastWidth;
  private int lastHeight;

  /** Which of the two content screens the panel is showing. */
  private enum Screen {
    LIST,
    DETAIL
  }

  private Screen screen = Screen.LIST;
  private MissionId detailMissionId;
  private Container detailNode;

  private List<String> lastSnapshot = List.of();
  private boolean visible = false;

  private Runnable onClose = () -> {};
  private Runnable onNewMission = () -> {};

  public MissionPanelWidget(ApplicationContext context) {
    Objects.requireNonNull(context, "context");
    this.missionContext = context.missionContext();
    this.eventBus = context.eventBus();
    this.hudSurfaces = context.hudSurfaces();
    this.modalNode = context.guiGraph().getModalNode();

    root = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    root.setPreferredSize(new Vector3f(WINDOW_WIDTH, WINDOW_HEIGHT, 0));
    root.setBackground(FormStyles.shellBg());
    root.getInsetsComponent().setInsets(new Insets3f(0, 0, 0, 0));
    root.setBorder(null);
    FormStyles.clearMargin(root.getBackground());
    HudWindowRoot.mark(root, HudWindow.MISSION_MANAGEMENT, WindowHeader.HEIGHT);

    WindowHeader header = new WindowHeader("MISSION MANAGEMENT", WINDOW_WIDTH, () -> onClose.run());

    listView = new MissionListView(WINDOW_WIDTH, CONTENT_HEIGHT);
    listView.setOnNewMission(() -> onNewMission.run());
    listView.setRowListener(buildRowListener());

    footer = new PanelFooter(WINDOW_WIDTH);
    footer.setOnShowDetails(entry -> showDetail(entry.id()));
    footer.setOnCompute(this::compute);
    footer.setOnWatch(
        entry ->
            eventBus.publishUiNavigation(new EventBus.UiNavigationEvent.WatchMission(entry.id())));

    root.addChild(header.getNode());
    root.addChild(listView.getNode());
    root.addChild(footer.getNode());

    // The window has no backdrop of its own, so this is what stops a click inside it from reaching
    // the 3D scene and selecting a body: only its own bounds swallow clicks.
    MouseEventControl.addListenersToSpatial(
        root,
        new DefaultMouseListener() {
          @Override
          public void click(MouseButtonEvent event, Spatial target, Spatial capture) {
            event.setConsumed();
          }
        });

    refresh();
  }

  /**
   * Attaches the window to the mission panel layer. It is not modal: the scene below stays live,
   * and only the window's own bounds swallow clicks.
   *
   * @param parentNode the node this window lives in — {@code guiGraph().getMissionPanelNode()}
   */
  public void attachTo(Node parentNode) {
    parentNode.attachChild(root);
    visible = true;
  }

  @Override
  public void close() {
    closeConfirmDialog();
    root.removeFromParent();
    visible = false;
  }

  public boolean isVisible() {
    return visible;
  }

  public void update(float tpf, Camera cam) {
    if (!visible) return;
    place(cam.getWidth(), cam.getHeight());
    if (confirmDialog != null && !questionRelevant.getAsBoolean()) {
      closeConfirmDialog();
    }
    if (confirmDialog != null) {
      confirmDialog.update(cam);
    }

    List<String> snapshot = buildSnapshot();
    if (!snapshot.equals(lastSnapshot)) {
      lastSnapshot = snapshot;
      refresh();
    }

    // Advancement is deliberately absent from the snapshot: a computation leaves the status alone,
    // so the list is not rebuilt while it runs and the two widgets below mutate their own spinner
    // and label in place. Putting an evaluation counter in the snapshot would rebuild every row at
    // the counter's own rate, for as long as the computation lasts.
    if (screen == Screen.LIST) {
      listView.update(tpf);
    }
    footer.update(tpf);
  }

  public void setOnClose(Runnable action) {
    this.onClose = action != null ? action : () -> {};
  }

  public void setOnNewMission(Runnable action) {
    this.onNewMission = action != null ? action : () -> {};
  }

  private MissionListView.RowListener buildRowListener() {
    return new MissionListView.RowListener() {
      @Override
      public void onSelect(MissionId missionId) {
        selectMission(missionId);
      }

      @Override
      public void onEdit(MissionId missionId) {
        logger.info("Editing mission [{}]", missionId.shortForm());
        eventBus.publishUiNavigation(new EventBus.UiNavigationEvent.OpenMissionWizard(missionId));
      }

      @Override
      public void onCompute(MissionId missionId) {
        missionContext.findMission(missionId).ifPresent(entry -> compute(entry));
      }

      @Override
      public void onStop(MissionId missionId) {
        missionContext.findMission(missionId).ifPresent(entry -> stop(entry));
      }

      @Override
      public void onSetMode(MissionId missionId, OptimizationType type) {
        missionContext
            .findMission(missionId)
            .ifPresent(
                entry -> {
                  entry.chooseOptimizationType(type);
                  refresh();
                });
      }

      @Override
      public void onDelete(MissionId missionId) {
        missionContext
            .findMission(missionId)
            .ifPresent(
                entry ->
                    askThen(
                        ConfirmDialog.forLossOf("Delete", entry.mission().getName()),
                        () -> deleteMission(missionId)));
      }
    };
  }

  /**
   * Computes a mission in the chosen mode. Its trajectory is erased as soon as the computation is
   * launched, so a mission that has one is asked about first.
   */
  private void compute(MissionEntry entry) {
    Runnable launch =
        () -> eventBus.publishMissionAction(entry.id(), EventBus.MissionAction.OPTIMIZE);
    if (entry.getEphemeris().isEmpty()) {
      launch.run();
      return;
    }
    askThen(ConfirmDialog.forLossOfTrajectory(entry.mission().getName()), launch);
  }

  /**
   * Stops the computation of a mission, or takes it out of the queue. The computation goes on while
   * the user is asked, and the question leaves with it if it ends first.
   */
  private void stop(MissionEntry entry) {
    askThen(
        ConfirmDialog.forStopOf(entry.mission().getName()),
        () -> eventBus.publishMissionAction(entry.id(), EventBus.MissionAction.STOP),
        () -> isComputing(entry.id()));
  }

  private boolean isComputing(MissionId missionId) {
    return missionContext
        .findMission(missionId)
        .filter(entry -> entry.mission().getStatus() == MissionStatus.COMPUTING)
        .isPresent();
  }

  private void askThen(ConfirmDialog dialog, Runnable action) {
    askThen(dialog, action, () -> true);
  }

  /**
   * Opens a confirmation. Nothing is done until the user confirms; the dialog's own backdrop
   * shields this window meanwhile, so no second confirmation can stack.
   *
   * <p>The dialog registers itself as a surface, so ESC cancels it the same way the Cancel button
   * does — and, being the higher layer, it is sent away before the window underneath it.
   *
   * @param dialog the question
   * @param action what confirming does
   * @param relevant whether the question still makes sense; the first frame it does not, the dialog
   *     closes as if it were cancelled
   */
  private void askThen(ConfirmDialog dialog, Runnable action, BooleanSupplier relevant) {
    if (confirmDialog != null) return;

    confirmDialog = dialog;
    questionRelevant = relevant;
    confirmDialog.setOnCancel(this::closeConfirmDialog);
    confirmDialog.setOnConfirm(
        () -> {
          closeConfirmDialog();
          action.run();
        });
    confirmDialog.attachTo(modalNode);
    // Registered only now: before attachTo, isVisible() would report open with nothing yet on
    // screen, which HudSurface's contract does not allow.
    confirmDialogHandle =
        hudSurfaces.register(
            new HudSurface(
                HudSurface.MISSION_DIALOG,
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

  private void deleteMission(MissionId missionId) {
    missionContext.removeMission(missionId);
    eventBus.publishMissionAction(missionId, EventBus.MissionAction.DELETE);
  }

  private void selectMission(MissionId missionId) {
    boolean again = missionId.equals(missionContext.getSelectedMissionId());
    missionContext.setSelectedMissionId(again ? null : missionId);
    refresh();
  }

  private void showDetail(MissionId missionId) {
    detailMissionId = missionId;
    screen = Screen.DETAIL;
    refresh();
  }

  private void showList() {
    detailMissionId = null;
    screen = Screen.LIST;
    refresh();
  }

  /**
   * Detaches whichever content screen is currently mounted between the header and the footer. Both
   * screens are rebuilt from scratch on every refresh, so nothing is lost by removing them.
   */
  private void clearContent() {
    listView.getNode().removeFromParent();
    if (detailNode != null) {
      detailNode.removeFromParent();
      detailNode = null;
    }
  }

  private void refresh() {
    List<MissionEntry> entries = missionContext.getMissions();
    MissionEntry selected = missionContext.getSelectedMission().orElse(null);
    if (entries.isEmpty()) {
      footer.clear();
    } else {
      footer.setSelectedMission(selected);
    }

    // The details are opened on the selected mission, and only last as long as it stays selected.
    if (screen == Screen.DETAIL
        && (selected == null
            || !selected.id().equals(detailMissionId)
            || selected.mission().getStatus() == MissionStatus.COMPUTING)) {
      screen = Screen.LIST;
      detailMissionId = null;
    }

    clearContent();

    if (screen == Screen.DETAIL) {
      MissionDetailView detail = new MissionDetailView(selected, WINDOW_WIDTH, CONTENT_HEIGHT);
      detail.setOnBack(this::showList);
      detailNode = detail.getNode();
      root.addChild(detailNode);
    } else {
      listView.refresh(entries, missionContext.getSelectedMissionId());
      root.addChild(listView.getNode());
    }

    // Lemur appends children, so re-adding the content would leave it below the footer.
    footer.getNode().removeFromParent();
    root.addChild(footer.getNode());
  }

  private List<String> buildSnapshot() {
    List<MissionEntry> entries = missionContext.getMissions();
    MissionId selected = missionContext.getSelectedMissionId();
    MissionId telemetered = missionContext.getTelemetryFocusMissionId();
    List<String> snapshot = new ArrayList<>(entries.size() + 2);
    snapshot.add("sel=" + (selected == null ? "" : selected));
    snapshot.add("tel=" + (telemetered == null ? "" : telemetered));
    snapshot.add("screen=" + screen + ":" + (detailMissionId == null ? "" : detailMissionId));
    for (MissionEntry entry : entries) {
      // Keyed on the id so two homonymous missions produce distinct snapshot lines. Both modes are
      // part of the snapshot because the footer's details line compares them: a mode set outside
      // this panel must still redraw the selection details. The result markers
      // are there for the same reason at the result line: a FAILED -> FAILED recomputation with a
      // different message, or a result landing while the status is already READY, changes what the
      // footer and the detail view must say without changing the status.
      //
      // The composition revision stands for everything a wizard edit rewrites at once — the name in
      // the row, the type and the site in the footer, the stage chain in the detail view — none of
      // which moves the status or the result markers. Listing those fields here instead would go
      // stale the next time one of the three surfaces renders one more of them.
      snapshot.add(
          entry.id()
              + ":"
              + entry.mission().getStatus()
              + ":"
              + entry.isVisible()
              + ":"
              + entry.getOptimizationType()
              + ":"
              + entry.getChosenOptimizationType()
              + ":"
              + entry.getAchievedOrbit().isPresent()
              + ":"
              // The optimizer says the mission is ready before the computation, its disposal tail
              // included, hands the trajectory over: the footer's Watch comes alive only then.
              + entry.getEphemeris().isPresent()
              + ":"
              + entry.getLastError().orElse("")
              + ":"
              + entry.compositionRevision()
              // Set beside applySpec() on the edit path, and on its own by a launch-window
              // computation; the footer's schedule line shows it either way.
              + ":"
              + entry.getScheduledDate().map(AbsoluteDate::toString).orElse(""));
    }
    return snapshot;
  }

  /**
   * Sets where the window appears when it is next shown. Passing {@code null} centres it.
   *
   * @param position a translation previously read from {@link #getPosition()}
   */
  public void setInitialPosition(Vector3f position) {
    this.initialPosition = position == null ? null : position.clone();
  }

  /**
   * Returns the window's current translation, so the app state can reopen it where the user left
   * it. The window itself keeps no memory across instances.
   *
   * @return a copy of the current local translation
   */
  public Vector3f getPosition() {
    return root.getLocalTranslation().clone();
  }

  /**
   * Draws the window at the depth the window list assigned to it.
   *
   * @param z the depth
   */
  public void setDepth(float z) {
    HudWindowRoot.setDepth(root, z);
  }

  /**
   * @return the rectangle the window draws on, as it is now
   */
  public ScreenRect drawnArea() {
    return HudWindowRoot.drawnArea(root);
  }

  /**
   * Places the window on its first frame, then leaves it alone: after that the user moves it, with
   * {@link WindowDragHandler} or with the ALT drag of {@code HudInputRelay}, and the window list
   * sets its depth. A resize moves it again, and it only clamps: the window is pulled back inside
   * the new bounds without cancelling where the user put it.
   *
   * <p>Both first-placement branches are clamped. A remembered position was recorded against
   * whatever surface the window was last closed on, and resizing while the window is closed changes
   * the bounds without this method ever seeing the resize — {@code lastWidth} and {@code
   * lastHeight} are seeded on the first call, so the resize branch never fires for it. The other
   * position is centred in the room between the band at the top of the screen and the time capsule,
   * which is in front of this window and would hide its footer. It needs the clamp too: on a screen
   * shorter than the window, the band and the capsule together it lands above the top bound, and
   * the first pixel of the first drag would then snap the window away from the cursor.
   */
  private void place(int screenWidth, int screenHeight) {
    if (!placed) {
      placed = true;
      lastWidth = screenWidth;
      lastHeight = screenHeight;
      float z = root.getLocalTranslation().z;
      if (initialPosition != null) {
        // Only x and y come from the remembered position: z is the depth the window list gave the
        // root, and a remembered z would be the one of the last opening.
        root.setLocalTranslation(initialPosition.x, initialPosition.y, z);
      } else {
        root.setLocalTranslation(
            Math.round((screenWidth - WINDOW_WIDTH) / 2f),
            Math.round(
                (TimelineWidget.CAPSULE_TOP_PX
                        + screenHeight
                        - AppStyles.BREADCRUMB_BAND_HEIGHT_PX
                        + WINDOW_HEIGHT)
                    / 2f),
            z);
      }
      WindowDragHandler.clamp(root, screenWidth, screenHeight, WindowHeader.HEIGHT);
      return;
    }
    if (screenWidth != lastWidth || screenHeight != lastHeight) {
      lastWidth = screenWidth;
      lastHeight = screenHeight;
      WindowDragHandler.clamp(root, screenWidth, screenHeight, WindowHeader.HEIGHT);
    }
  }
}
