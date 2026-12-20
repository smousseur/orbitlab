package com.smousseur.orbitlab.ui.timeline;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.IconComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.Objects;

/**
 * A button of the time controls, in the capsule or in the mission timeline: a short text or a glyph
 * or both, on a small rounded skin. They light up under the pointer.
 *
 * <p>{@link #resetColors()} is the only place that paints it: Lemur calls it each time the pointer
 * or the keyboard focus comes or goes. The focus shows nowhere, so the last button clicked looks
 * like the others.
 */
public final class TimelineButton extends Button {

  private static final String REST_SKIN = "btn-hover.png";
  private static final String HOVERED_SKIN = "btn-active.png";

  private final ColorRGBA rest;
  private IconComponent glyph;
  private boolean lit;

  /**
   * @param text what the button says, or an empty text when it wears a glyph
   * @param fontSize the size of the text, one of those {@link TimelineStyles#mono(int)} has
   * @param width the width drawn, in pixels
   * @param height the height drawn, in pixels
   * @param rest the colour of the text when the pointer is elsewhere
   */
  public TimelineButton(String text, int fontSize, float width, float height, ColorRGBA rest) {
    super(text, TimelineStyles.STYLE);
    this.rest = Objects.requireNonNull(rest, "rest");
    setFont(TimelineStyles.mono(fontSize));
    setFontSize(fontSize);
    setTextHAlignment(HAlignment.Center);
    setTextVAlignment(VAlignment.Center);
    setPreferredSize(new Vector3f(width, height, 0f));
    resetColors();
  }

  /** Draws a glyph on the button, which tints it from then on. */
  public void setGlyph(IconComponent glyph) {
    this.glyph = glyph;
    setIcon(glyph);
    resetColors();
  }

  /**
   * Lights the button up, or puts it out. Lit, it tells a state that a click would only set again:
   * its text and its glyph are green, its skin does not show, and the pointer changes nothing.
   */
  public void setLit(boolean lit) {
    this.lit = lit;
    resetColors();
  }

  @Override
  protected void resetColors() {
    if (lit) {
      // Hidden and not taken off: the skin holds the text and the glyph where they are.
      paint(FormStyles.LIVE, FormStyles.LIVE, REST_SKIN, FormStyles.NO_FILL);
    } else if (isHighlightOn()) {
      paint(FormStyles.TEXT_PRIMARY, ColorRGBA.White, HOVERED_SKIN, ColorRGBA.White);
    } else {
      paint(rest, FormStyles.TEXT_SECONDARY, REST_SKIN, ColorRGBA.White);
    }
  }

  private void paint(ColorRGBA text, ColorRGBA glyphTint, String skinName, ColorRGBA skinTint) {
    setColor(text);
    if (glyph != null) {
      glyph.setColor(glyphTint);
    }
    TbtQuadBackgroundComponent skin = TimelineStyles.buttonBackground(skinName);
    if (skin != null) {
      skin.setColor(skinTint);
      setBackground(skin);
    }
    // No layout sizes a button of the capsule, and Lemur draws nothing of a skin left unsized.
    setSize(getPreferredSize());
  }
}
