package com.smousseur.orbitlab.ui.timeline.mission;

import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.IconComponent;
import com.smousseur.orbitlab.app.SimulationClock;
import com.smousseur.orbitlab.ui.component.Tooltip;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.timeline.TimelineButton;
import com.smousseur.orbitlab.ui.timeline.TimelineStyles;
import java.util.Optional;
import java.util.function.Function;
import org.orekit.time.AbsoluteDate;

/**
 * One of the two buttons that take the clock from phase to phase. It moves the clock and leaves it
 * playing or paused, as it was.
 *
 * <p>With nowhere to go it is grey, and is then another element, which listens to nothing: Lemur
 * hands the pointer and its clicks to the first element that listens, and a button always does.
 */
final class PhaseStepButton {

  static final float WIDTH = 20f;

  private static final float HEIGHT = MissionTimelineWidget.BUTTON_HEIGHT;
  private static final Vector2f GLYPH_SIZE = new Vector2f(10f, 12f);

  private final Node root;
  private final SimulationClock clock;
  private final Function<AbsoluteDate, Optional<AbsoluteDate>> target;
  private final TimelineButton button;
  private final Label grey;

  /**
   * Attaches the button to its window, grey until {@link #refresh} says otherwise.
   *
   * @param root the widget root
   * @param at the top-left corner of the button, in the space of the root
   * @param glyph the drawing of the button, a file of {@code interface/timeline/}
   * @param name what its tooltip says
   * @param clock the clock it moves
   * @param target gives where a click goes from a date, or nothing when there is nowhere to go
   */
  PhaseStepButton(
      Node root,
      Vector3f at,
      String glyph,
      String name,
      SimulationClock clock,
      Function<AbsoluteDate, Optional<AbsoluteDate>> target) {
    this.root = root;
    this.clock = clock;
    this.target = target;

    button = new TimelineButton("", 12, WIDTH, HEIGHT, FormStyles.TEXT_PRIMARY);
    button.setGlyph(glyph(glyph));
    button.addClickCommands(source -> target.apply(clock.now()).ifPresent(clock::seek));
    button.setLocalTranslation(at);
    Tooltip.on(button, name);

    grey = new Label("", TimelineStyles.STYLE);
    IconComponent greyGlyph = glyph(glyph);
    greyGlyph.setColor(FormStyles.TEXT_LO);
    grey.setIcon(greyGlyph);
    grey.setBackground(TimelineStyles.buttonBackground("btn-hover.png"));
    grey.setPreferredSize(new Vector3f(WIDTH, HEIGHT, 0f));
    grey.setSize(grey.getPreferredSize());
    grey.setLocalTranslation(at);
    root.attachChild(grey);
  }

  /** Greys the button, or brings it back, after what a click would do now. */
  void refresh() {
    boolean usable = target.apply(clock.now()).isPresent();
    if (usable == (button.getParent() != null)) {
      return;
    }
    (usable ? grey : button).removeFromParent();
    root.attachChild(usable ? button : grey);
  }

  private static IconComponent glyph(String name) {
    IconComponent icon = new IconComponent("interface/timeline/" + name);
    icon.setIconSize(GLYPH_SIZE);
    icon.setHAlignment(HAlignment.Center);
    icon.setVAlignment(VAlignment.Center);
    return icon;
  }
}
