package com.smousseur.orbitlab.ui.mission.panel;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.core.GuiComponent;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.Hover;
import com.smousseur.orbitlab.ui.component.Tooltip;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The optimization mode of a mission: a frame around the current one, which opens under the pointer
 * on the two others, to its right.
 *
 * <p>The room of the three is kept whether it is open or not, so nothing moves in the row. The
 * modes that are not offered are taken off the scene rather than hidden: Lemur picks what is only
 * culled, and a click beside the frame is for the row.
 *
 * <p>It never changes the mode itself. Whoever is told of a choice applies it, or not, and builds
 * the row again.
 */
final class ModePicker {

  static final float CELL_WIDTH = 30f;
  static final float WIDTH = OptimizationType.values().length * CELL_WIDTH;
  static final String FRAME = "mode-frame";

  private static final float HEIGHT = 22f;
  private static final float ICON_SIZE = 15f;

  private final OptimizationType current;
  private final Container slot = new Container();
  private final Panel frame;

  /** What each mode is drawn and clicked on, from left to right once open. */
  private final Map<OptimizationType, Panel> cells = new LinkedHashMap<>();

  /** Whether the pointer is on one of the modes. */
  private boolean open;

  /**
   * @param current the mode the mission is in
   * @param enabled whether another one can be chosen; if not, the frame does not open
   * @param onSelect told the mode that is clicked, when it is not the current one
   */
  ModePicker(OptimizationType current, boolean enabled, Consumer<OptimizationType> onSelect) {
    this.current = Objects.requireNonNull(current, "current");
    Objects.requireNonNull(onSelect, "onSelect");

    slot.setBackground(null);
    slot.setInsets(new Insets3f(0, 0, 0, 0));
    slot.setPreferredSize(new Vector3f(WIDTH, HEIGHT, 0));

    TbtQuadBackgroundComponent edge = UiKit.wizardBg9("input", 8);
    edge.setMargin(0f, 0f);
    frame = panel(CELL_WIDTH, HEIGHT, edge);
    frame.setName(FRAME);
    frame.setLocalTranslation(0, 0, 1);
    slot.attachChild(frame);

    addCell(current, enabled, onSelect);
    for (OptimizationType mode : OptimizationType.values()) {
      if (mode != current) {
        addCell(mode, enabled, onSelect);
      }
    }
  }

  Container getNode() {
    return slot;
  }

  private void addCell(
      OptimizationType mode, boolean enabled, Consumer<OptimizationType> onSelect) {
    String name = mode.name().toLowerCase(Locale.ROOT);

    Panel cell = panel(CELL_WIDTH, HEIGHT, new QuadBackgroundComponent(FormStyles.NO_FILL.clone()));
    cell.setLocalTranslation(cells.size() * CELL_WIDTH, 0, 2);
    cells.put(mode, cell);

    QuadBackgroundComponent drawing = UiKit.rosterFlat("mode-" + name + "-white");
    Panel icon = panel(ICON_SIZE, ICON_SIZE, drawing);
    icon.setLocalTranslation((CELL_WIDTH - ICON_SIZE) / 2f, -(HEIGHT - ICON_SIZE) / 2f, 1);
    cell.attachChild(icon);

    Consumer<Hover.State> painter =
        state -> {
          drawing.setColor(tint(mode, state));
          open = state == Hover.State.HOVERED;
          layOut();
        };
    if (!enabled) {
      Hover.inert(painter);
      return;
    }
    Tooltip.on(cell, icon, title(mode), detail(mode));
    Hover.on(
        cell,
        painter,
        () -> {
          if (mode != current) {
            onSelect.accept(mode);
          }
        });
  }

  private static String title(OptimizationType mode) {
    return switch (mode) {
      case FAST -> "Fast";
      case BALANCED -> "Balanced";
      case PRECISE -> "Precise";
    };
  }

  private static String detail(OptimizationType mode) {
    return switch (mode) {
      case FAST -> "Quickest to compute";
      case BALANCED -> "Optimizes the transfer, low Earth orbits only";
      case PRECISE -> "Slowest, minimizes the propellant load";
    };
  }

  private ColorRGBA tint(OptimizationType mode, Hover.State state) {
    if (state == Hover.State.DISABLED) {
      return FormStyles.DISABLED_ICON;
    }
    return mode == current
        ? FormStyles.WARNING
        : RowActionIcons.tint(state, FormStyles.ACCENT_BRIGHT);
  }

  private void layOut() {
    frame.setSize(new Vector3f(open ? WIDTH : CELL_WIDTH, HEIGHT, 0));
    cells.forEach(
        (mode, cell) -> {
          if (open || mode == current) {
            slot.attachChild(cell);
          } else {
            cell.removeFromParent();
          }
        });
  }

  /** An element placed by hand: no layout gives it its size. */
  private static Panel panel(float width, float height, GuiComponent background) {
    Panel panel = new Panel(width, height);
    panel.setInsets(new Insets3f(0, 0, 0, 0));
    panel.setBackground(background);
    panel.setSize(panel.getPreferredSize());
    return panel;
  }
}
