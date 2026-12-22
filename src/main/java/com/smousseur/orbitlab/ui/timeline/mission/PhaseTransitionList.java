package com.smousseur.orbitlab.ui.timeline.mission;

import com.jme3.font.BitmapFont;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.Hover;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.timeline.TimelineStyles;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.orekit.time.AbsoluteDate;

/**
 * The transitions a group of markers stands for, one row each: a click on a row chooses it and
 * closes the list.
 *
 * <p>While it is open a transparent catcher covers the rest of the interface, as behind an open
 * menu: a press anywhere else closes the list and does nothing more. Nothing under it hears the
 * pointer, so the track shows no tooltip and its window cannot be moved from under the list.
 *
 * <p>It hangs from the node of the window rather than from the window, which would otherwise be
 * said to cover all the catcher does.
 */
final class PhaseTransitionList {

  /** Name of the list in the scene. */
  static final String NODE_NAME = "phaseTransitions";

  private static final float ROW_HEIGHT = 22f;
  private static final float PAD = 6f;
  private static final float ROW_PAD_X = 8f;
  private static final float SWATCH_SIZE = 8f;
  private static final float SWATCH_GAP = 8f;
  private static final float COLUMN_GAP = 20f;

  /** Between the list and the window it opens above. */
  private static final float WINDOW_GAP = 4f;

  /** From the left edge of the list to the middle of its swatches, which stand over the group. */
  private static final float ANCHOR_X = PAD + ROW_PAD_X + SWATCH_SIZE / 2f;

  /**
   * One transition.
   *
   * @param color the colour of the phase it opens
   * @param name the name of that phase
   * @param offset when it happens, counted from the start of the mission
   * @param date when it happens
   */
  record Row(ColorRGBA color, String name, String offset, AbsoluteDate date) {
    Row {
      Objects.requireNonNull(color, "color");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(offset, "offset");
      Objects.requireNonNull(date, "date");
    }
  }

  private final Node parent;
  private final Consumer<AbsoluteDate> onChoice;

  private final Node node = new Node(NODE_NAME);

  /**
   * @param parent the node the list is attached to while it is open, untranslated on screen
   * @param onChoice receives the date of the row clicked, once the list is closed
   */
  PhaseTransitionList(Node parent, Consumer<AbsoluteDate> onChoice) {
    this.parent = Objects.requireNonNull(parent, "parent");
    this.onChoice = Objects.requireNonNull(onChoice, "onChoice");
  }

  /**
   * Shows the list, in place of the one already open if there is one.
   *
   * @param rows the transitions, from the top of the list down
   * @param groupX x of the group on screen
   * @param window the track's window on screen
   * @param screen the size of the render surface in pixels
   */
  void open(List<Row> rows, float groupX, ScreenRect window, Vector2f screen) {
    close();
    Panel card = card(rows);
    Vector3f size = card.getSize();
    Vector2f at = place(groupX, window, new Vector2f(size.x, size.y), screen);
    card.setLocalTranslation(at.x, at.y, UiLayers.TRACK_LIST);
    node.attachChild(catcher(screen));
    node.attachChild(card);
    parent.attachChild(node);
  }

  /** Sends the list away; does nothing when it is not open. */
  void close() {
    node.removeFromParent();
    node.detachAllChildren();
  }

  /**
   * @return {@code true} while the list is on screen
   */
  boolean isOpen() {
    return node.getParent() != null;
  }

  /**
   * Where the list goes on screen: above the window, or under it when the room above is too small,
   * its swatches over the group. It never leaves the screen, sideways nor down.
   *
   * @param groupX x of the group on screen
   * @param window the track's window on screen
   * @param card width and height of the list
   * @param screen width and height of the screen
   * @return the top-left corner of the list, which is what a Lemur panel's translation is
   */
  static Vector2f place(float groupX, ScreenRect window, Vector2f card, Vector2f screen) {
    float above = window.top() + WINDOW_GAP + card.y;
    float top = above <= screen.y ? above : window.bottom() - WINDOW_GAP;
    float left = Math.max(0f, Math.min(groupX - ANCHOR_X, screen.x - card.x));
    // On whole pixels: a text laid between two of them is drawn blurred.
    return new Vector2f(Math.round(left), Math.round(Math.max(card.y, top)));
  }

  private Panel card(List<Row> rows) {
    BitmapFont font = TimelineStyles.mono(12);
    float nameWidth = 0f;
    float offsetWidth = 0f;
    for (Row row : rows) {
      nameWidth = Math.max(nameWidth, font.getLineWidth(row.name()));
      offsetWidth = Math.max(offsetWidth, font.getLineWidth(row.offset()));
    }
    float nameX = ROW_PAD_X + SWATCH_SIZE + SWATCH_GAP;
    float offsetRight = (float) Math.ceil(nameX + nameWidth + COLUMN_GAP + offsetWidth);
    float rowWidth = offsetRight + ROW_PAD_X;

    Panel card = sized(new Panel(), rowWidth + 2 * PAD, rows.size() * ROW_HEIGHT + 2 * PAD);
    // Lemur draws the background over the border.
    card.setBorder(skin("button-fill", FormStyles.TOOLTIP_FILL));
    card.setBackground(skin("button-edge", FormStyles.EDGE_HOVER));
    card.setSize(card.getPreferredSize());
    // Keeps a click on the margin from reaching the catcher, which would close the list.
    MouseEventControl.addListenersToSpatial(card, new DefaultMouseListener());

    for (int i = 0; i < rows.size(); i++) {
      Row row = rows.get(i);
      Panel line = line(row, rowWidth);
      line.setLocalTranslation(PAD, -PAD - i * ROW_HEIGHT, 1f);
      line.attachChild(text(row.name(), nameX, font, FormStyles.TEXT_PRIMARY));
      float offsetX = (float) Math.floor(offsetRight - font.getLineWidth(row.offset()));
      line.attachChild(text(row.offset(), offsetX, font, FormStyles.TEXT_SECONDARY));
      card.attachChild(line);
    }
    return card;
  }

  private Panel line(Row row, float width) {
    Panel line = sized(new Panel(), width, ROW_HEIGHT);
    TbtQuadBackgroundComponent fill = UiKit.rowBg();
    line.setBackground(fill);
    line.setSize(line.getPreferredSize());

    Panel swatch = sized(new Panel(), SWATCH_SIZE, SWATCH_SIZE);
    swatch.setBackground(new QuadBackgroundComponent(row.color()));
    swatch.setSize(swatch.getPreferredSize());
    swatch.setLocalTranslation(ROW_PAD_X, -(ROW_HEIGHT - SWATCH_SIZE) / 2f, 1f);
    line.attachChild(swatch);

    Hover.on(
        line,
        state -> fill.setColor(FormStyles.rowFill(state, false)),
        () -> {
          close();
          onChoice.accept(row.date());
        });
    return line;
  }

  private static Label text(String text, float x, BitmapFont font, ColorRGBA color) {
    Label label = new Label(text, TimelineStyles.STYLE);
    label.setFont(font);
    label.setFontSize(12f);
    label.setColor(color);
    label.setBackground(null);
    label.setTextVAlignment(VAlignment.Center);
    sized(label, (float) Math.ceil(font.getLineWidth(text)), ROW_HEIGHT);
    label.setSize(label.getPreferredSize());
    label.setLocalTranslation(x, 0f, 1f);
    return label;
  }

  /**
   * What closes the list. It listens for the press and not for the click, which a press followed by
   * a move is not: the user who tries to move the window from under the list would see nothing
   * happen. It also keeps the moves, which Lemur otherwise hands on to what is behind: the track
   * would open its tooltip over the list.
   */
  private Panel catcher(Vector2f screen) {
    Panel catcher = sized(new Panel(), screen.x, screen.y);
    catcher.setBackground(new QuadBackgroundComponent(new ColorRGBA(0f, 0f, 0f, 0f)));
    catcher.setSize(catcher.getPreferredSize());
    catcher.setLocalTranslation(0f, screen.y, UiLayers.TRACK_LIST_CATCHER);
    MouseEventControl.addListenersToSpatial(
        catcher,
        new DefaultMouseListener() {
          @Override
          public void mouseButtonEvent(MouseButtonEvent event, Spatial target, Spatial capture) {
            event.setConsumed();
            if (event.isPressed()) {
              close();
            }
          }

          @Override
          public void mouseEntered(MouseMotionEvent event, Spatial target, Spatial capture) {
            event.setConsumed();
          }

          @Override
          public void mouseMoved(MouseMotionEvent event, Spatial target, Spatial capture) {
            event.setConsumed();
          }
        });
    return catcher;
  }

  private static TbtQuadBackgroundComponent skin(String name, ColorRGBA color) {
    TbtQuadBackgroundComponent skin = UiKit.commonBg9(name, 8);
    skin.setMargin(0f, 0f);
    skin.setColor(color);
    return skin;
  }

  private static Panel sized(Panel panel, float width, float height) {
    panel.setPreferredSize(new Vector3f(width, height, 0f));
    return panel;
  }
}
