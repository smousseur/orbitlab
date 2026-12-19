package com.smousseur.orbitlab.ui.component;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A mode or an option that is on or off: a track with a knob in it, and what it turns on at its
 * right.
 *
 * <p>The track and the label are one target. A click turns the switch and tells the listener, once;
 * {@link #setOn} turns it without telling anyone, since whoever calls it already knows. A click
 * also takes the keyboard away from the field being typed in, as a click on a button does: some
 * fields only take their value into account when they are left.
 */
public final class ToggleSwitch {

  public static final float TRACK_WIDTH = 30f;
  public static final float TRACK_HEIGHT = 16f;

  private static final float KNOB_SIZE = 10f;

  /** Room left between the knob and the edge of the track, on three sides. */
  private static final float KNOB_INSET = 3f;

  private static final float LABEL_GAP = 8f;

  /** Holds the target alone: a column stretches what it holds, and the click zone with it. */
  private final Container node = new Container(new BoxLayout(Axis.X, FillMode.None));

  private final Container target = new Container(new BoxLayout(Axis.X, FillMode.None));
  private final QuadBackgroundComponent fill = skin("switch-track");
  private final QuadBackgroundComponent edge = skin("switch-edge");
  private final QuadBackgroundComponent knobSkin = skin("switch-knob");
  private final Panel knob = new Panel(KNOB_SIZE, KNOB_SIZE, FormStyles.STYLE);
  private final Label label;
  private final Hover hover;

  private boolean on;

  /**
   * Builds a switch that is off.
   *
   * @param text what the switch turns on
   * @param height the height of the line it stands on, which it is centred in
   * @param onToggled told the new state after each click
   */
  public ToggleSwitch(String text, float height, Consumer<Boolean> onToggled) {
    Objects.requireNonNull(onToggled, "onToggled");
    // Laid although it shows nothing: the gap between the track and the label would not be picked.
    target.setBackground(new QuadBackgroundComponent(FormStyles.NO_FILL.clone()));
    node.setBackground(null);
    node.addChild(target);

    Panel track = new Panel(TRACK_WIDTH, TRACK_HEIGHT, FormStyles.STYLE);
    track.setBorder(fill);
    track.setBackground(edge);
    knob.setBackground(knobSkin);
    // Attached by hand, so no layout sizes it.
    knob.setSize(new Vector3f(KNOB_SIZE, KNOB_SIZE, 0f));
    track.attachChild(knob);

    Container trackColumn = target.addChild(new Container(new BoxLayout(Axis.Y, FillMode.None)));
    trackColumn.setBackground(null);
    float pad = (height - TRACK_HEIGHT) / 2f;
    trackColumn.addChild(UiKit.vSpacer(pad));
    trackColumn.addChild(track);
    trackColumn.addChild(UiKit.vSpacer(pad));

    target.addChild(UiKit.hSpacer(LABEL_GAP));

    label = target.addChild(new Label(text, FormStyles.STYLE));
    label.setFont(UiKit.ibmPlexMono(11));
    label.setTextVAlignment(VAlignment.Center);
    label.setPreferredSize(new Vector3f(label.getPreferredSize().x, height, 0f));

    hover =
        Hover.on(
            target,
            this::paint,
            () -> {
              GuiGlobals.getInstance().requestFocus(null);
              setOn(!on);
              onToggled.accept(on);
            });
  }

  private static QuadBackgroundComponent skin(String name) {
    QuadBackgroundComponent skin = UiKit.flat(name);
    skin.setMargin(0f, 0f);
    return skin;
  }

  public Container getNode() {
    return node;
  }

  public boolean isOn() {
    return on;
  }

  /** Turns the switch without telling the listener. */
  public void setOn(boolean on) {
    this.on = on;
    hover.repaint();
  }

  private void paint(Hover.State state) {
    boolean lit = state == Hover.State.HOVERED;
    ColorRGBA inside = lit ? FormStyles.HOVER_FILL : FormStyles.NO_FILL;
    fill.setColor(on ? FormStyles.ACCENT_BRIGHT : inside);
    edge.setColor(on ? FormStyles.NO_FILL : FormStyles.TEXT_LO);
    knobSkin.setColor(on ? FormStyles.ON_ACCENT : FormStyles.TEXT_SECONDARY);
    knob.setLocalTranslation(
        on ? TRACK_WIDTH - KNOB_SIZE - KNOB_INSET : KNOB_INSET, -KNOB_INSET, 0.5f);
    label.setColor(on || lit ? FormStyles.TEXT_PRIMARY : FormStyles.TEXT_SECONDARY);
  }
}
