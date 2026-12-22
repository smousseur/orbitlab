package com.smousseur.orbitlab.ui.timeline.mission;

import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.IconComponent;
import com.smousseur.orbitlab.ui.component.Tooltip;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.timeline.TimelineButton;
import com.smousseur.orbitlab.ui.timeline.TimelineStyles;
import java.util.function.BooleanSupplier;

/**
 * One of the small buttons of the header of the mission track: to the next phase, closer, and their
 * opposites.
 *
 * <p>With nothing to do it is grey, and is then another element, which listens to nothing: Lemur
 * hands the pointer and its clicks to the first element that listens, and a button always does.
 */
final class TrackButton {

  static final float WIDTH = 20f;

  private static final float HEIGHT = MissionTimelineWidget.BUTTON_HEIGHT;
  private static final int FONT_SIZE = 12;
  private static final Vector2f GLYPH_SIZE = new Vector2f(10f, 12f);

  private final Node root;
  private final BooleanSupplier usable;
  private final TimelineButton button;
  private final Label grey;

  /**
   * Attaches the button to its window, grey until {@link #refresh} says otherwise.
   *
   * @param root the widget root
   * @param at the top-left corner of the button, in the space of the root
   * @param face what is on it: a text, or the name of a drawing of {@code interface/timeline/}
   * @param name what its tooltip says
   * @param usable whether a click would do something now
   * @param action what a click does
   */
  TrackButton(
      Node root, Vector3f at, String face, String name, BooleanSupplier usable, Runnable action) {
    this.root = root;
    this.usable = usable;

    boolean drawn = face.endsWith(".png");
    String text = drawn ? "" : face;
    button = new TimelineButton(text, FONT_SIZE, WIDTH, HEIGHT, FormStyles.TEXT_PRIMARY);
    button.addClickCommands(source -> action.run());
    button.setLocalTranslation(at);
    Tooltip.on(button, name);

    grey = new Label(text, TimelineStyles.STYLE);
    grey.setFont(TimelineStyles.mono(FONT_SIZE));
    grey.setFontSize(FONT_SIZE);
    grey.setColor(FormStyles.TEXT_LO);
    grey.setTextHAlignment(HAlignment.Center);
    grey.setTextVAlignment(VAlignment.Center);
    if (drawn) {
      button.setGlyph(glyph(face));
      IconComponent greyGlyph = glyph(face);
      greyGlyph.setColor(FormStyles.TEXT_LO);
      grey.setIcon(greyGlyph);
    }
    grey.setBackground(TimelineStyles.buttonBackground("btn-hover.png"));
    grey.setPreferredSize(new Vector3f(WIDTH, HEIGHT, 0f));
    grey.setSize(grey.getPreferredSize());
    grey.setLocalTranslation(at);
    root.attachChild(grey);
  }

  /** Greys the button, or brings it back, after what a click would do now. */
  void refresh() {
    boolean live = usable.getAsBoolean();
    if (live == (button.getParent() != null)) {
      return;
    }
    (live ? grey : button).removeFromParent();
    root.attachChild(live ? button : grey);
  }

  private static IconComponent glyph(String name) {
    IconComponent icon = new IconComponent("interface/timeline/" + name);
    icon.setIconSize(GLYPH_SIZE);
    icon.setHAlignment(HAlignment.Center);
    icon.setVAlignment(VAlignment.Center);
    return icon;
  }
}
