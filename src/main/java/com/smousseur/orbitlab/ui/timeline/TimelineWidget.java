package com.smousseur.orbitlab.ui.timeline;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.texture.Texture2D;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.OrekitTime;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.SimulationClock;
import com.smousseur.orbitlab.app.WindowPlaces;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.form.CloseCross;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.form.WindowDragHandler;
import com.smousseur.orbitlab.ui.timeline.components.*;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Lemur-based "Capsule console" timeline, a free window that first opens at the bottom of the HUD.
 *
 * <p>This class is the orchestrator: it owns the root container, positions dividers and the closing
 * cross, and coordinates the five sub-components that own their own Lemur elements.
 *
 * <p>The capsule has no title bar: every spot of it that does nothing else moves it, and its whole
 * height counts as its header, so it stays whole on screen when it is dragged.
 *
 * <ul>
 *   <li>{@link LiveIndicator} — LIVE button, lit only while the clock shows real time
 *   <li>{@link TransportControls} — step-back, play/pause, step-forward
 *   <li>{@link ClockDisplay} — UTC date label, editable to seek to a typed date
 *   <li>{@link SpeedStepper} — speed ± buttons and label
 *   <li>{@link ScrubberTrack} — timeline scrubber with playhead
 * </ul>
 */
public class TimelineWidget implements AutoCloseable {

  private static final Logger logger = LogManager.getLogger(TimelineWidget.class);

  /**
   * Geometry of the time capsule where it first opens, public because it is the anchor the windows
   * opened above it measure from — the mission timeline sits {@code BOTTOM_MARGIN_PX +
   * CAPSULE_HEIGHT + HUD_STACK_GAP_PX} up and shares this width and centring. Re-deriving these
   * numbers at the other end would let a resize of the capsule silently desynchronise whatever
   * opens on it, with no signal from the compiler.
   */
  public static final float CAPSULE_WIDTH = 600f;

  public static final float CAPSULE_HEIGHT = 52f;

  public static final float BOTTOM_MARGIN_PX = AppStyles.HUD_MARGIN_PX + 10f;

  /**
   * The y of the capsule's top edge where it first opens. The mission timeline first opens above
   * it, and the mission management window centred between it and the band.
   */
  public static final float CAPSULE_TOP_PX = BOTTOM_MARGIN_PX + CAPSULE_HEIGHT;

  private static final float CAPSULE_PAD_X = 14f;
  private static final float DIVIDER_HEIGHT = CAPSULE_HEIGHT - 20f;

  /** What the closing cross takes at the right end: its icon and the gap before it. */
  private static final float CLOSE_ROOM = CloseCross.ICON_SIZE + 10f;

  private final SimulationClock clock;
  private final Node parent;
  private final WindowPlaces places;
  private final Container root;

  private final LiveIndicator liveIndicator;
  private final TransportControls transportControls;
  private final ClockDisplay clockDisplay;
  private final SpeedStepper speedStepper;
  private final ScrubberTrack scrubberTrack;
  private final AutoCloseable speedSubscription;

  private int speedIndex = 0;
  private boolean live;
  private boolean playing;
  private boolean visible;
  private float topBound;

  /**
   * Builds the capsule. Nothing is on screen until {@link #setVisible} is called: the root is not
   * attached to the GUI node here.
   *
   * @param context the application context providing the simulation clock and GUI scene graph
   * @param onClose run when the closing cross is clicked
   */
  public TimelineWidget(ApplicationContext context, Runnable onClose) {
    this.clock = Objects.requireNonNull(context, "context must not be null").clock();
    Objects.requireNonNull(onClose, "onClose");
    this.parent = context.guiGraph().getTimelineNode();
    this.places = context.windowPlaces();

    root = new Container(TimelineStyles.STYLE);
    applyCapsuleBackground(root);
    Vector3f capsuleSize = new Vector3f(CAPSULE_WIDTH, CAPSULE_HEIGHT, 0f);
    root.setPreferredSize(capsuleSize);
    root.setSize(capsuleSize);
    UiKit.shield(root);
    HudWindowRoot.mark(root, HudWindow.TIMELINE, CAPSULE_HEIGHT, places);

    // Live indicator — leftmost cluster
    liveIndicator =
        new LiveIndicator(root, CAPSULE_HEIGHT, CAPSULE_PAD_X, clock, this::onLiveReset);

    // Divider 1 (after live indicator)
    float divider1X = liveIndicator.rightEdge();
    placeDivider(divider1X);

    // Transport controls (step-back, play/pause, step-forward)
    float transportStart = divider1X + 1f + 10f;
    transportControls = new TransportControls(root, CAPSULE_HEIGHT, transportStart, clock);

    // Divider 2 (after transport controls)
    float divider2X = transportControls.rightEdge();
    placeDivider(divider2X);

    CloseCross.attach(
        root,
        CAPSULE_WIDTH - CAPSULE_PAD_X - CloseCross.ICON_SIZE,
        -(CAPSULE_HEIGHT - CloseCross.ICON_SIZE) / 2f,
        2f,
        onClose);

    // Clock display — anchored left of the closing cross
    float rightEnd = CAPSULE_WIDTH - CAPSULE_PAD_X - CLOSE_ROOM;
    clockDisplay = new ClockDisplay(root, CAPSULE_WIDTH, CAPSULE_HEIGHT, rightEnd, clock);

    // Divider 3 (left of clock display)
    float divider3X = clockDisplay.leftEdge() - 10f - 1f;
    placeDivider(divider3X);

    // Speed stepper — right of the scrubber
    float stepperRight = divider3X - 10f;
    speedStepper = new SpeedStepper(root, CAPSULE_HEIGHT, stepperRight, this::onSpeedDelta);

    // Scrubber — fills the middle space between transport and stepper
    float scrubberStart = divider2X + 1f + 10f;
    float scrubberEnd = speedStepper.leftEdge() - 10f;
    scrubberTrack =
        new ScrubberTrack(root, CAPSULE_HEIGHT, scrubberStart, scrubberEnd, this::applySpeedIndex);

    speedIndex = SpeedStepper.speedToIndex(clock.speed());
    speedStepper.refresh(speedIndex);
    live = isClockLive();
    playing = clock.isPlaying();
    liveIndicator.refresh(live);
    transportControls.refresh(playing);
    scrubberTrack.refresh(speedIndex);

    // The clock owns the speed; this widget only displays it. Subscribing is what keeps the
    // stepper and the scrubber honest when something other than this widget calls setSpeed —
    // the mission timeline's "go to mission start" button being the first such caller. Routing that
    // reset through an EventBus message instead would have worked, but it
    // would have left the next external caller desynchronised and added an event to work around
    // a defect rather than fixing it.
    //
    // Events are published on the thread that called setSpeed, and every caller in this
    // application is on the render thread, so touching Lemur elements from here is safe.
    speedSubscription =
        clock.subscribe(
            event -> {
              if (event instanceof SimulationClock.SpeedChanged changed) {
                syncSpeedIndex(changed.newSpeed());
              }
            });
  }

  /**
   * Re-derives the displayed speed index from the clock. A no-op when the widget is the origin of
   * the change: {@link #applySpeedIndex(int)} writes the field before calling the clock.
   *
   * @param speed the clock's new speed
   */
  private void syncSpeedIndex(double speed) {
    int next = SpeedStepper.speedToIndex(speed);
    if (next == speedIndex) {
      return;
    }
    speedIndex = next;
    speedStepper.refresh(next);
    scrubberTrack.refresh(next);
  }

  /**
   * Updates the widget state. Called once per frame from {@link
   * com.smousseur.orbitlab.states.time.TimelineWidgetAppState}.
   *
   * @param tpf time per frame in seconds (unused, follows JME3 convention)
   */
  public void update(float tpf) {
    clockDisplay.update(clock.now(), topBound - root.getLocalTranslation().y);
    refreshPlaybackState();
  }

  /**
   * Places the widget where the user left it, or at the bottom centre of the screen when it was
   * never moved.
   *
   * @param screenWidth the current screen width in pixels
   * @param screenHeight the current screen height in pixels
   */
  public void layoutBottomCenter(int screenWidth, int screenHeight) {
    Vector3f size = root.getPreferredSize();
    float x = (screenWidth - size.x) * 0.5f;
    float y = BOTTOM_MARGIN_PX + size.y;
    HudWindowRoot.place(root, places, new Vector2f(x, y), screenWidth, screenHeight);
    topBound = screenHeight - WindowDragHandler.TopBound.FREE_WINDOW.reserve();
  }

  /**
   * Attaches or detaches the whole widget. It reopens where it was left: the root keeps its place
   * while detached. Closing it ends a date entry in progress.
   *
   * @param value whether the capsule is on screen
   */
  public void setVisible(boolean value) {
    if (value == visible) {
      return;
    }
    visible = value;
    if (visible) {
      parent.attachChild(root);
    } else {
      clockDisplay.cancelEdit();
      root.removeFromParent();
    }
  }

  /**
   * @return {@code true} while the capsule is on screen
   */
  public boolean isVisible() {
    return visible;
  }

  /**
   * Draws the widget at the depth the window list assigned to it.
   *
   * @param z the depth
   */
  public void setDepth(float z) {
    HudWindowRoot.setDepth(root, z);
  }

  /**
   * @return the rectangle the widget draws on, as it is now; empty while it is hidden
   */
  public ScreenRect drawnArea() {
    return visible ? HudWindowRoot.drawnArea(root) : ScreenRect.EMPTY;
  }

  @Override
  public void close() {
    HudSurfaces.closeQuietly(speedSubscription, logger);
    root.removeFromParent();
    visible = false;
  }

  /**
   * Re-derives the live dot and the play/pause glyph from the clock. The two are read separately:
   * the dot answers "is this the real time now?", the glyph "is the clock advancing?". Deriving
   * both from the playing state alone — what this widget did — made a pause read as a loss of live
   * and left the capsule saying the same thing twice.
   */
  private void refreshPlaybackState() {
    boolean nextLive = isClockLive();
    if (nextLive != live) {
      live = nextLive;
      liveIndicator.refresh(live);
    }
    boolean nextPlaying = clock.isPlaying();
    if (nextPlaying != playing) {
      playing = nextPlaying;
      transportControls.refresh(playing);
    }
  }

  private boolean isClockLive() {
    return LiveIndicator.isLive(clock.isPlaying(), clock.speed(), clock.now(), OrekitTime.utcNow());
  }

  private void onLiveReset() {
    speedIndex = 0;
    speedStepper.refresh(0);
    scrubberTrack.refresh(0);
    refreshPlaybackState();
  }

  private void onSpeedDelta(int delta) {
    applySpeedIndex(speedIndex + delta);
  }

  private void applySpeedIndex(int next) {
    int nextSpeed = clamp(next, SpeedStepper.MIN_INDEX, SpeedStepper.MAX_INDEX);
    if (nextSpeed == speedIndex) return;
    speedIndex = nextSpeed;
    clock.setSpeed(SpeedStepper.mapIndexToSpeed(speedIndex));
    speedStepper.refresh(speedIndex);
    scrubberTrack.refresh(speedIndex);
  }

  private void placeDivider(float x) {
    Panel d = new Panel(1f, DIVIDER_HEIGHT, TimelineStyles.STYLE);
    Texture2D tex = TimelineStyles.tex("divider.png");
    if (tex != null) {
      d.setBackground(new QuadBackgroundComponent(tex));
    } else {
      d.setBackground(new QuadBackgroundComponent(FormStyles.withAlpha(FormStyles.CYAN, 0.60f)));
    }
    d.setSize(d.getPreferredSize());
    float y = -(CAPSULE_HEIGHT - DIVIDER_HEIGHT) * 0.5f;
    d.setLocalTranslation(x, y, 1f);
    root.attachChild(d);
  }

  private void applyCapsuleBackground(Container c) {
    TbtQuadBackgroundComponent capsule = TimelineStyles.capsuleBackground();
    if (capsule != null) {
      c.setBackground(capsule);
    } else {
      c.setBackground(new QuadBackgroundComponent(new ColorRGBA(0.06f, 0.14f, 0.22f, 0.95f)));
    }
  }

  private static int clamp(int v, int lo, int hi) {
    return Math.max(lo, Math.min(hi, v));
  }
}
