package com.smousseur.orbitlab.ui.timeline.components;

import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.VAlignment;
import com.smousseur.orbitlab.ui.component.Tooltip;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.timeline.TimelineButton;
import com.smousseur.orbitlab.ui.timeline.TimelineStyles;
import com.smousseur.orbitlab.ui.timeline.TimelineWidget;
import java.util.function.IntConsumer;

/**
 * Speed stepper cluster: minus button, speed label, plus button.
 *
 * <p>Anchored to a right edge and laid out right-to-left. Speed constants and conversion methods
 * are {@code static} so {@link ScrubberTrack} and {@link TimelineWidget} can share them.
 */
public class SpeedStepper {

  public static final int MIN_INDEX = -16;
  public static final int MAX_INDEX = 16;

  private static final double[] ABS_SPEED = {
    1, 2, 5, 10, 30, 60, 300, 600, 1800, 3600, 21600, 86400, 432000, 864000, 1728000, 3456000,
    6912000
  };

  private static final float BTN_SIZE = 18f;
  private static final float LABEL_WIDTH = 44f;
  private static final float LABEL_HEIGHT = 16f;
  private static final float GAP = 4f;

  private final Label speedLabel;
  private final float leftEdgeX;
  private int speedIndex;

  public SpeedStepper(Container root, float capsuleHeight, float rightEnd, IntConsumer onChange) {
    float stepperWidth = BTN_SIZE + GAP + LABEL_WIDTH + GAP + BTN_SIZE;
    float stepperStart = rightEnd - stepperWidth;
    this.leftEdgeX = stepperStart;

    Button minusBtn = makeButton("-");
    minusBtn.addClickCommands(s -> onChange.accept(-1));
    Tooltip.on(minusBtn, () -> speedAfter(-1));
    place(minusBtn, root, stepperStart, BTN_SIZE, capsuleHeight, 1f);

    speedLabel = new Label(formatSpeedLabel(0), TimelineStyles.STYLE);
    speedLabel.setFont(TimelineStyles.mono(12));
    speedLabel.setFontSize(12f);
    speedLabel.setColor(FormStyles.CYAN);
    speedLabel.setBackground(null);
    speedLabel.setTextHAlignment(HAlignment.Center);
    speedLabel.setTextVAlignment(VAlignment.Center);
    speedLabel.setPreferredSize(new Vector3f(LABEL_WIDTH, LABEL_HEIGHT, 0f));
    speedLabel.setSize(speedLabel.getPreferredSize());
    place(speedLabel, root, stepperStart + BTN_SIZE + GAP, LABEL_HEIGHT, capsuleHeight, 1f);

    Button plusBtn = makeButton("+");
    plusBtn.addClickCommands(s -> onChange.accept(+1));
    Tooltip.on(plusBtn, () -> speedAfter(+1));
    place(
        plusBtn,
        root,
        stepperStart + BTN_SIZE + GAP + LABEL_WIDTH + GAP,
        BTN_SIZE,
        capsuleHeight,
        1f);
  }

  /** Updates the speed label, and what the two buttons announce, to the given speed index. */
  public void refresh(int speedIndex) {
    this.speedIndex = speedIndex;
    speedLabel.setText(formatSpeedLabel(speedIndex));
  }

  /**
   * What a button's tooltip says: the speed a click sets, or the current one at the end of the
   * table, where a click changes nothing. "Slower" and "faster" would be wrong on either side of
   * real time, since the minus button also speeds a rewind up.
   */
  private String speedAfter(int delta) {
    int next = Math.clamp(speedIndex + delta, MIN_INDEX, MAX_INDEX);
    // The font of the tooltips has no multiplication sign, and draws nothing in its place.
    return "Speed " + formatSpeedLabel(next).replace('×', 'x');
  }

  /** X coordinate of the stepper's left edge, used to bound the scrubber track on the right. */
  public float leftEdge() {
    return leftEdgeX;
  }

  /** Maps a speed index to an absolute speed value with sign. */
  public static double mapIndexToSpeed(int i) {
    if (i == 0) return 1.0;
    int a = Math.abs(i);
    return Math.copySign(ABS_SPEED[a], i);
  }

  /**
   * The inverse of {@link #mapIndexToSpeed(int)}: the stepper index that best represents a clock
   * speed.
   *
   * <p>Exists because the clock, not the capsule, owns the speed. Any caller of {@code
   * SimulationClock.setSpeed} outside the capsule — the mission timeline's "go to mission start"
   * button is the first — would otherwise leave the capsule displaying the previous value.
   *
   * <p>Snaps to the nearest table entry: a speed the stepper cannot itself produce still has to
   * show something, and the nearest step is the only honest answer. A magnitude of 1 maps to index
   * 0 whatever its sign, because {@code mapIndexToSpeed} never yields −1.
   *
   * @param speed the clock speed, in simulated seconds per application second
   * @return an index within {@link #MIN_INDEX}…{@link #MAX_INDEX}
   */
  public static int speedToIndex(double speed) {
    double magnitude = Math.abs(speed);
    int best = 0;
    double bestError = Double.MAX_VALUE;
    for (int i = 0; i < ABS_SPEED.length; i++) {
      double error = Math.abs(ABS_SPEED[i] - magnitude);
      if (error < bestError) {
        bestError = error;
        best = i;
      }
    }
    return speed < 0 ? -best : best;
  }

  /** Returns a human-readable label for the given speed index, e.g. "+1×", "+5m/s", "-1h/s". */
  static String formatSpeedLabel(int i) {
    if (i == 0) return "+1×";
    int a = Math.abs(i);
    String sign = i < 0 ? "-" : "+";
    return sign
        + switch (a) {
          case 1 -> "2×";
          case 2 -> "5×";
          case 3 -> "10×";
          case 4 -> "30×";
          case 5 -> "1m/s";
          case 6 -> "5m/s";
          case 7 -> "10m/s";
          case 8 -> "30m/s";
          case 9 -> "1h/s";
          case 10 -> "6h/s";
          case 11 -> "1d/s";
          case 12 -> "5d/s";
          case 13 -> "10d/s";
          case 14 -> "20d/s";
          case 15 -> "40d/s";
          case 16 -> "80d/s";
          default -> "?";
        };
  }

  private static Button makeButton(String text) {
    Button button = new TimelineButton(text, 14, BTN_SIZE, BTN_SIZE, FormStyles.TEXT_SECONDARY);
    button.setInsets(new Insets3f(0, 0, 0, 0));
    return button;
  }

  private static void place(
      Spatial s, Container root, float x, float height, float capsuleHeight, float z) {
    float y = -(capsuleHeight - height) * 0.5f;
    s.setLocalTranslation(x, y, z);
    root.attachChild(s);
  }
}
