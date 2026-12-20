package com.smousseur.orbitlab.ui.component;

import com.jme3.collision.Collidable;
import com.jme3.collision.CollisionResults;
import com.jme3.font.BitmapFont;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The card a tooltip is drawn on: as large as the lines it holds, and nothing to the pointer.
 *
 * <p>It covers what surrounds the element it names, such as the row above an icon. Were it picked,
 * it would keep the pointer on its element and take the clicks meant for what is under it: a child
 * of an icon hands its events to that icon.
 *
 * <p>No layout sizes it nor places it: whoever opens it attaches it by hand, so that nothing moves
 * to make room for it.
 */
public final class TooltipCard extends Container {

  static final float PAD_X = 8f;
  static final float PAD_Y = 5f;

  private static final float LINE_GAP = 1f;
  private static final int SKIN_BORDER = 8;

  /** One line of the card, in the font and the colour of its author. */
  public record Line(String text, BitmapFont font, ColorRGBA color) {
    public Line {
      Objects.requireNonNull(text, "text");
      Objects.requireNonNull(font, "font");
      Objects.requireNonNull(color, "color");
    }
  }

  private final List<Label> labels = new ArrayList<>();
  private List<Line> written = List.of();

  public TooltipCard() {
    // Lemur draws the background over the border.
    setBorder(skin("button-fill", FormStyles.TOOLTIP_FILL));
    setBackground(skin("button-edge", FormStyles.EDGE_HOVER));
  }

  private static TbtQuadBackgroundComponent skin(String name, ColorRGBA color) {
    TbtQuadBackgroundComponent skin = UiKit.commonBg9(name, SKIN_BORDER);
    skin.setMargin(0f, 0f);
    skin.setColor(color);
    return skin;
  }

  /**
   * Replaces what the card says and fits it to the new text. Does nothing when the text is the one
   * it already holds, so it can be called on every frame and on every move of the pointer.
   *
   * @param lines the lines from top to bottom
   */
  public void write(List<Line> lines) {
    if (lines.equals(written)) {
      return;
    }
    written = List.copyOf(lines);
    labels.forEach(Label::removeFromParent);
    labels.clear();

    float widest = 0f;
    float bottom = -PAD_Y;
    for (Line line : written) {
      if (!labels.isEmpty()) {
        bottom -= LINE_GAP;
      }
      Label label = label(line);
      label.setLocalTranslation(PAD_X, bottom, 1f);
      attachChild(label);
      labels.add(label);
      widest = Math.max(widest, label.getSize().x);
      bottom -= label.getSize().y;
    }
    Vector3f size =
        new Vector3f((float) Math.ceil(widest) + 2f * PAD_X, (float) Math.ceil(PAD_Y - bottom), 0f);
    setPreferredSize(size);
    setSize(size);
  }

  private static Label label(Line line) {
    Label label = new Label(line.text(), FormStyles.STYLE);
    label.setFont(line.font());
    label.setColor(line.color());
    label.setBackground(null);
    label.setSize(label.getPreferredSize());
    return label;
  }

  /** Never hit, so the pointer goes to what the card covers. */
  @Override
  public int collideWith(Collidable other, CollisionResults results) {
    return 0;
  }
}
