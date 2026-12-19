package com.smousseur.orbitlab.ui.component;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.InsetsComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.Objects;

/**
 * The button of every window: a text, a {@link Look} and a size.
 *
 * <p>Two white 9-slices make its skin, one for the inside and one for the edge, and the button
 * tints them with the colours of its state. The states are normal, hovered and disabled, and {@link
 * #resetColors()} is the only place that paints them: Lemur calls it each time the pointer or the
 * keyboard focus comes or goes. The focus shows nowhere, so the last button clicked looks like the
 * others.
 *
 * <p>The whole box answers the pointer, a text-only button included: a skin tinted to nothing is
 * still there to be picked.
 */
public final class ActionButton extends Button {

  public static final float WIDTH = 120f;
  public static final float HEIGHT = 34f;

  /** Height of a button standing in a toolbar rather than at the foot of a window. */
  public static final float COMPACT_HEIGHT = 28f;

  /** Corner of the two skins, in pixels: they are 18 pixels wide. */
  private static final int SKIN_BORDER = 8;

  private static final ColorRGBA NONE = new ColorRGBA(1f, 1f, 1f, 0f);

  private static final Paint DISABLED =
      new Paint(FormStyles.DISABLED_FILL, FormStyles.DISABLED_EDGE, FormStyles.DISABLED_TEXT);

  private static final Paint DISABLED_TEXT_ONLY = new Paint(NONE, NONE, FormStyles.TEXT_LO);

  private final Look look;
  private final TbtQuadBackgroundComponent fill;
  private final TbtQuadBackgroundComponent edge;

  /** The colours of one state. */
  private record Paint(ColorRGBA fill, ColorRGBA edge, ColorRGBA text) {}

  /** What a button is for, which decides its colours. */
  public enum Look {
    /** The main action of a window. */
    PRIMARY(
        new Paint(FormStyles.ACTION, NONE, FormStyles.TEXT_PRIMARY),
        new Paint(FormStyles.ACTION_HOVER, NONE, FormStyles.TEXT_PRIMARY)),

    /** An action that loses something. */
    DANGER(
        new Paint(FormStyles.DESTRUCTIVE, NONE, FormStyles.TEXT_PRIMARY),
        new Paint(FormStyles.DESTRUCTIVE_HOVER, NONE, FormStyles.TEXT_PRIMARY)),

    /** Everything else that stands beside one of the first two. */
    OUTLINE(
        new Paint(NONE, FormStyles.EDGE, FormStyles.TEXT_SECONDARY),
        new Paint(FormStyles.EDGE_FILL_HOVER, FormStyles.EDGE_HOVER, FormStyles.TEXT_PRIMARY)),

    /** A secondary action inside a screen: a word, without a box. */
    TEXT(
        new Paint(NONE, NONE, FormStyles.ACCENT_BRIGHT),
        new Paint(NONE, NONE, FormStyles.TEXT_PRIMARY));

    private final Paint rest;
    private final Paint hovered;

    Look(Paint rest, Paint hovered) {
      this.rest = rest;
      this.hovered = hovered;
    }
  }

  /** A button of the common size, {@value #WIDTH} by {@value #HEIGHT}. */
  public ActionButton(String text, Look look) {
    this(text, look, WIDTH, HEIGHT);
  }

  /**
   * @param text what the button does, as a verb
   * @param look what the button is for
   * @param width the width drawn, in pixels
   * @param height the height drawn, in pixels
   */
  public ActionButton(String text, Look look, float width, float height) {
    super(text, FormStyles.STYLE);
    this.look = Objects.requireNonNull(look, "look");
    fill = skin("button-fill");
    edge = skin("button-edge");
    // Lemur lays the background layer over the border layer. The other way round, the inside of a
    // hovered button covers its own edge.
    setBorder(fill);
    setBackground(edge);
    setInsetsComponent(new InsetsComponent(new Insets3f(0, 0, 0, 0)));
    setFont(UiKit.sora(look == Look.TEXT ? 12 : 13));
    setTextHAlignment(HAlignment.Center);
    setTextVAlignment(VAlignment.Center);
    setPreferredSize(new Vector3f(width, height, 0));
    resetColors();
  }

  private static TbtQuadBackgroundComponent skin(String name) {
    TbtQuadBackgroundComponent skin = UiKit.commonBg9(name, SKIN_BORDER);
    skin.setMargin(0f, 0f);
    return skin;
  }

  /** {@inheritDoc} Lemur leaves a button disabled under the pointer in its hovered colours. */
  @Override
  public void setEnabled(boolean enabled) {
    super.setEnabled(enabled);
    resetColors();
  }

  @Override
  protected void resetColors() {
    Paint paint = paint();
    fill.setColor(paint.fill);
    edge.setColor(paint.edge);
    setColor(paint.text);
  }

  private Paint paint() {
    if (!isEnabled()) {
      return look == Look.TEXT ? DISABLED_TEXT_ONLY : DISABLED;
    }
    return isHighlightOn() ? look.hovered : look.rest;
  }
}
