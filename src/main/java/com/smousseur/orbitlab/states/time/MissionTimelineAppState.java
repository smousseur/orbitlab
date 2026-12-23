package com.smousseur.orbitlab.states.time;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.renderer.Camera;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.timeline.TimelineWidget;
import com.smousseur.orbitlab.ui.timeline.mission.MissionTimelineWidget;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Owns the mission timeline window: its visibility, the mission it follows, and when its content is
 * rebuilt.
 *
 * <p><b>The track follows the telemetry focus; it never drives it.</b> The focus rules live in
 * {@code MissionDisplayPanelRules} and are not duplicated here. One consequence is that no
 * retention code is needed: {@code MissionEntry.publish()} clears the ephemeris and drops the
 * mission back to {@code DRAFT} on a recomputation, R9 then disarms the focus, and the widget
 * simply disappears — it never holds a window whose ephemeris no longer exists.
 *
 * <p><b>Whether it is wanted is a display setting</b>, held by {@code DisplaySettings} like the
 * telemetry's: {@code ESC} and the application menu turn it off, the menu turns it back on, and it
 * survives a change of followed mission. It stays as it was left while there is no mission to show.
 *
 * <p><b>The ephemeris is read once per identity change, not per frame.</b> Segments, colours,
 * markers and graduations are rebuilt when the {@link MissionId} or the {@link MissionEphemeris}
 * instance changes; per frame only the playhead and its gap label move. The ephemeris is handed out
 * as one shared immutable instance, so an identity check is both sufficient and cheap.
 *
 * <p>No {@code getState(Class)}: everything comes through {@link ApplicationContext}.
 */
public final class MissionTimelineAppState extends BaseAppState {

  private static final Logger logger = LogManager.getLogger(MissionTimelineAppState.class);

  private final ApplicationContext context;

  private MissionTimelineWidget widget;
  private AutoCloseable windowHandle;
  private AutoCloseable listHandle;

  // Nullable identity of what the widget currently draws. Held as plain nullable fields because
  // Optional is a return type only in this repository.
  private MissionId boundMissionId;
  private MissionEphemeris boundEphemeris;

  /**
   * @param context the application context
   */
  public MissionTimelineAppState(ApplicationContext context) {
    this.context = context;
  }

  @Override
  protected void initialize(Application app) {
    widget = new MissionTimelineWidget(context, this::dismiss);
    place();
    widget.setVisible(false);
    windowHandle =
        context
            .hudWindows()
            .register(
                new HudWindow(
                    HudWindow.MISSION_TIMELINE,
                    () -> widget != null && widget.isVisible(),
                    () -> widget == null ? ScreenRect.EMPTY : widget.drawnArea(),
                    this::place,
                    z -> {
                      if (widget != null) {
                        widget.setDepth(z);
                      }
                    },
                    this::dismiss));
    listHandle =
        context
            .hudSurfaces()
            .register(
                new HudSurface(
                    HudSurface.TRACK_LIST,
                    UiLayers.TRACK_LIST,
                    () -> widget != null && widget.isTransitionListOpen(),
                    () -> widget.closeTransitionList()));
  }

  private void place() {
    Camera screen = getApplication().getCamera();
    widget.layoutAboveCapsule(screen.getWidth(), screen.getHeight(), capsuleTop());
  }

  @Override
  public void update(float tpf) {
    MissionEntry entry =
        MissionTimelineVisibility.shownMission(
                context.missionContext(), context.displaySettings().isMissionTimelineVisible())
            .orElse(null);
    if (entry == null) {
      hide();
      return;
    }

    MissionEphemeris ephemeris = entry.getEphemeris().orElse(null);
    if (ephemeris == null) {
      // shownMission already guarantees this, but the entry is written from the optimizer thread
      // and could in principle be cleared between the two reads.
      hide();
      return;
    }

    if (boundEphemeris != ephemeris || !entry.id().equals(boundMissionId)) {
      widget.bind(entry, ephemeris);
      boundMissionId = entry.id();
      boundEphemeris = ephemeris;
    }

    widget.setVisible(true);
    widget.updateNow(context.clock().now());
  }

  /**
   * Hides the window and sends it to the back of the window list. It does nothing when the window
   * is already hidden: {@code update} calls it on every frame the track is not shown, and a window
   * brought to the front on that same frame must not be undone.
   */
  private void hide() {
    if (!widget.isVisible()) {
      return;
    }
    widget.setVisible(false);
    context.hudWindows().sendToBack(HudWindow.MISSION_TIMELINE);
  }

  /** Turns the preference off, so the window stays away until it is asked for again. */
  private void dismiss() {
    context.displaySettings().setMissionTimelineVisible(false);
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
    HudSurfaces.closeQuietly(listHandle, logger);
    listHandle = null;
    boundMissionId = null;
    boundEphemeris = null;
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}

  /**
   * The y of the time capsule's top edge, read from the capsule itself rather than re-derived. It
   * is time, and time is at the bottom of this screen: the top-left is taken by the application
   * menu and the display panel, the top-right by telemetry, and a track is a wide object only the
   * bottom band can hold without covering the scene.
   */
  private static float capsuleTop() {
    return TimelineWidget.CAPSULE_TOP_PX;
  }
}
