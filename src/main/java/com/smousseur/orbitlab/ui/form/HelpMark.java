package com.smousseur.orbitlab.ui.form;

import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Label;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.Hover;
import java.util.Objects;

/**
 * The "?" that opens and closes the help: the same place in a header, the same size and the same
 * greys as the {@link CloseCross} it stands beside. Like the cross, it wears no tooltip.
 */
public final class HelpMark {

  /** Side of the box the mark is centred in, the size of the cross. */
  public static final float SIZE = CloseCross.ICON_SIZE;

  private static final String TEXT = "?";

  private HelpMark() {}

  /**
   * Puts a "?" somewhere.
   *
   * @param parent the spatial the mark belongs to, whose local space the position is given in
   * @param left x of the left edge of its box
   * @param top y of the top edge of its box
   * @param z depth of the click zone, in front of what the parent draws
   * @param onHelp run by a click, which it consumes
   */
  public static void attach(Node parent, float left, float top, float z, Runnable onHelp) {
    Objects.requireNonNull(parent, "parent");
    Objects.requireNonNull(onHelp, "onHelp");

    Label mark = new Label(TEXT, FormStyles.STYLE);
    mark.setFont(UiKit.sora(13));
    mark.setSize(mark.getPreferredSize());
    Vector3f size = mark.getSize();
    // On whole pixels: a text laid between two of them is drawn blurred.
    mark.setLocalTranslation(
        Math.round(CloseCross.ZONE_MARGIN + (SIZE - size.x) / 2f),
        -Math.round(CloseCross.ZONE_MARGIN + (SIZE - size.y) / 2f),
        1f);

    Container zone = CloseCross.clickZone(left, top, z);
    zone.attachChild(mark);
    Hover.on(
        zone,
        state ->
            mark.setColor(
                state == Hover.State.HOVERED ? FormStyles.TEXT_PRIMARY : FormStyles.TEXT_LO),
        onHelp);
    parent.attachChild(zone);
  }
}
