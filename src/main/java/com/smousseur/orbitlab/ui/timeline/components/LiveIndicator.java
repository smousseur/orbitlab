package com.smousseur.orbitlab.ui.timeline.components;

import com.jme3.math.Vector2f;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.IconComponent;
import com.smousseur.orbitlab.app.OrekitTime;
import com.smousseur.orbitlab.app.SimulationClock;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.timeline.TimelineButton;
import com.smousseur.orbitlab.ui.timeline.TimelineStyles;
import org.orekit.time.AbsoluteDate;

/**
 * The LIVE button: a light and a label, both green while the clock shows real time. Otherwise it is
 * a grey button like its neighbours, and a click brings the clock back to real time.
 *
 * <p>The light answers one question — is the displayed time the real time now? — and nothing else.
 * Whether the clock is advancing is the play/pause button's answer to give; an indicator that
 * reported the pause as well left the capsule with two readings of the same state and no way to
 * tell which one spoke about the live feed.
 *
 * <p>A click seeks the clock to real UTC now, sets speed to 1× and starts playback. The {@code
 * onLiveReset} callback is invoked so the parent widget can synchronise derived state (speed index,
 * scrubber position).
 */
public class LiveIndicator {

  /** Odd, like the 25 pixels of the label it centres: an even one puts it between two columns. */
  private static final float WIDTH = 55f;

  private static final float HEIGHT = 24f;

  /** How far the frame goes to the left of the cluster, so that the light stays where it starts. */
  private static final float FRAME_OVERHANG = 5f;

  private static final float LED_SIZE = 16f;
  private static final float LED_MARGIN = 2f;
  private static final float TRAILING_GAP = 10f;

  private static final String LABEL_TEXT = "LIVE";

  /** A dot in its halo. */
  private static final String LIT_LED = "glyph-live-active.png";

  /** The same dot, fainter and without a halo. */
  private static final String UNLIT_LED = "glyph-live-muted.png";

  /**
   * Distance tolerated between simulation time and wall-clock UTC before the light goes out, in
   * seconds. The clock adds up the duration of every frame, and stays within a few milliseconds of
   * real time that way. But a frame only reaches it once it is over: the tolerance keeps the light
   * on through a frame that takes long to draw.
   */
  private static final double LIVE_TOLERANCE_SECONDS = 2.0;

  private final TimelineButton button;

  /** Absent when its image is missing: the label then says the state alone. */
  private final IconComponent led;

  private final float rightEdgeX;

  public LiveIndicator(
      Container root,
      float capsuleHeight,
      float startX,
      SimulationClock clock,
      Runnable onLiveReset) {

    button = new TimelineButton(LABEL_TEXT, 12, WIDTH, HEIGHT, FormStyles.TEXT_SECONDARY);
    // Lemur draws a black copy of a button's text one pixel away. It smears letters this small, and
    // the pixel it takes from the layout puts them astride two rows of the screen.
    button.setShadowColor(null);
    led = makeLed();
    if (led != null) {
      button.setGlyph(led);
    }
    button.addClickCommands(
        source -> {
          clock.seek(OrekitTime.utcNow());
          clock.setSpeed(1.0);
          clock.setPlaying(true);
          onLiveReset.run();
        });

    float x = startX - FRAME_OVERHANG;
    button.setLocalTranslation(x, -(capsuleHeight - HEIGHT) * 0.5f, 1f);
    root.attachChild(button);
    this.rightEdgeX = x + WIDTH + TRAILING_GAP;
  }

  /**
   * Whether the clock is showing real time now: playing forward at 1× and still within {@link
   * #LIVE_TOLERANCE_SECONDS} of the wall clock.
   *
   * <p>Playing at 1× is not enough on its own, which is why the drift is measured: replaying a
   * scrubbed-to date at 1× advances the clock exactly like the live feed while showing a time that
   * is not now. The speed test is subsumed by the drift test in the long run — at 60× the tolerance
   * is left behind in 34 ms — but it keeps the frames right after a speed change honest rather than
   * merely quick to correct.
   *
   * @param playing whether the clock advances on update
   * @param speed the clock speed, in simulated seconds per application second
   * @param simTime the simulation time
   * @param wallTime real UTC now
   * @return {@code true} when the button should be lit
   */
  public static boolean isLive(
      boolean playing, double speed, AbsoluteDate simTime, AbsoluteDate wallTime) {
    return playing
        && Double.compare(speed, 1.0) == 0
        && Math.abs(simTime.durationFrom(wallTime)) <= LIVE_TOLERANCE_SECONDS;
  }

  /**
   * Lights the button up, or makes it a button to click again.
   *
   * @param live whether the clock is showing real time now, as decided by {@link #isLive}
   */
  public void refresh(boolean live) {
    if (led != null) {
      led.setImageTexture(TimelineStyles.tex(live ? LIT_LED : UNLIT_LED));
    }
    button.setLit(live);
  }

  /** X coordinate of the first free pixel after this cluster (position for the next divider). */
  public float rightEdge() {
    return rightEdgeX;
  }

  private static IconComponent makeLed() {
    if (TimelineStyles.tex(LIT_LED) == null || TimelineStyles.tex(UNLIT_LED) == null) {
      return null;
    }
    IconComponent icon = new IconComponent("interface/timeline/" + UNLIT_LED);
    icon.setIconSize(new Vector2f(LED_SIZE, LED_SIZE));
    icon.setMargin(LED_MARGIN, 0f);
    icon.setHAlignment(HAlignment.Left);
    icon.setVAlignment(VAlignment.Center);
    return icon;
  }
}
