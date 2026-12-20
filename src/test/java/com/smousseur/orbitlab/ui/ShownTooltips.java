package com.smousseur.orbitlab.ui;

import com.jme3.scene.Node;
import com.simsilica.lemur.Label;
import com.smousseur.orbitlab.ui.component.Tooltip;
import com.smousseur.orbitlab.ui.component.TooltipCard;
import java.util.List;

/** Reads the tooltips as the user does: by leaving the pointer on an element. */
public final class ShownTooltips {

  private ShownTooltips() {}

  /** What an element says once the pointer has stayed on it, line by line. */
  public static List<String> saidBy(Node element) {
    SimulatedPointer.enter(element);
    element.updateLogicalState(Tooltip.DELAY);
    List<String> said = under(element);
    SimulatedPointer.leave(element);
    return said;
  }

  /** What every card open under a node says, line by line. */
  public static List<String> under(Node node) {
    return node.descendantMatches(TooltipCard.class).stream()
        .flatMap(card -> card.descendantMatches(Label.class).stream())
        .map(Label::getText)
        .toList();
  }
}
