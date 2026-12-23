package com.smousseur.orbitlab.ui.help;

import com.jme3.font.BitmapFont;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.WindowPlaces;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.component.TextFit;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.form.WindowDragHandler;
import com.smousseur.orbitlab.ui.form.WindowHeader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The window of the help: a title bar, a text on two columns, and a link at its foot. Its height
 * follows the text, from a top edge that stays where it is; nothing scrolls.
 *
 * <p>It is one of {@code HudWindows}, which gives it its depth: it moves like the others, and comes
 * in front or goes behind as the user clicks it or another. It blocks nothing around it, but takes
 * the clicks and the wheel that land on it, since the window it explains may lie right behind.
 *
 * <p>Presentation only: it is told what to write, and reports the two clicks it can receive.
 */
public final class HelpPanel implements AutoCloseable {

  public static final float WIDTH = 400f;

  static final float PAD = 16f;

  /** Width of the column of the gestures, their gap to the effects included. */
  static final float GESTURE_WIDTH = 118f;

  private static final float EFFECT_WIDTH = WIDTH - 2f * PAD - GESTURE_WIDTH;

  /** One line of the font, which leaves enough room between two lines of the same text. */
  private static final float LINE = 16f;

  /** Added between two rows, so that a text on two lines reads as one. */
  private static final float ROW_GAP = 2f;

  /** Between the title bar and the text: less than at the sides, the bar being a line already. */
  private static final float TOP_GAP = 12f;

  private static final float HEADING_GAP = 6f;
  private static final float LINK_GAP = 6f;
  private static final float LINK_HEIGHT = 28f;

  private static final int UNLIMITED = Integer.MAX_VALUE;

  private static final float Z_TEXT = 1f;

  private final Container root;
  private final Runnable onLink;
  private final Runnable onClose;

  /** What is written, taken off and written again when the text changes. */
  private final List<Spatial> written = new ArrayList<>();

  /** Where the panel was put, to tell whether the user has moved it since. */
  private final Vector2f placedAt = new Vector2f();

  /**
   * Builds the panel empty and off the screen.
   *
   * @param places told when the panel is moved, like for any window, though it keeps nothing of it
   * @param onLink run by a click on the link at the foot
   * @param onClose run by a click on the cross
   */
  public HelpPanel(WindowPlaces places, Runnable onLink, Runnable onClose) {
    this.onLink = Objects.requireNonNull(onLink, "onLink");
    this.onClose = Objects.requireNonNull(onClose, "onClose");
    root = new Container();
    TbtQuadBackgroundComponent shell = FormStyles.shellBg();
    shell.setMargin(0f, 0f);
    root.setBackground(shell);
    HudWindowRoot.mark(root, HudWindow.HELP, WindowHeader.HEIGHT, places);
    MouseEventControl.addListenersToSpatial(root, new Shield());
  }

  /**
   * Writes a text in place of the one before.
   *
   * @param text what to write
   * @param link what the link at the foot says, or {@code null} for no link
   */
  public void show(HelpText text, String link) {
    Objects.requireNonNull(text, "text");
    written.forEach(Spatial::removeFromParent);
    written.clear();

    WindowHeader header =
        new WindowHeader("HELP - " + text.name().toUpperCase(Locale.ROOT), WIDTH, onClose);
    write(header.getNode(), 0f, 0f);

    float y = -WindowHeader.HEIGHT - TOP_GAP;
    y = paragraph(text.purpose(), PAD, y, WIDTH - 2f * PAD);
    for (HelpText.Section section : text.sections()) {
      y -= HEADING_GAP;
      line(section.heading(), UiKit.ibmPlexMono(11), FormStyles.ACCENT_BRIGHT, PAD, y);
      y -= LINE + ROW_GAP;
      for (HelpText.Row row : section.rows()) {
        line(row.gesture(), UiKit.sora(12), FormStyles.TEXT_PRIMARY, PAD, y);
        y = paragraph(row.effect(), PAD + GESTURE_WIDTH, y, EFFECT_WIDTH);
      }
    }
    if (link == null) {
      y -= PAD;
    } else {
      y -= LINK_GAP;
      link(link, y);
      y -= LINK_HEIGHT + LINK_GAP;
    }

    root.setPreferredSize(new Vector3f(WIDTH, -y, 0f));
    root.setSize(root.getPreferredSize());
  }

  /** Writes a text over as many lines as it takes; returns where the next one starts. */
  private float paragraph(String text, float x, float top, float room) {
    BitmapFont font = UiKit.sora(12);
    float y = top;
    for (String line : TextFit.wrap(text, room, UNLIMITED, font::getLineWidth)) {
      line(line, font, FormStyles.TEXT_SECONDARY, x, y);
      y -= LINE;
    }
    return y - ROW_GAP;
  }

  private void line(String text, BitmapFont font, ColorRGBA color, float x, float y) {
    Label label = new Label(text, FormStyles.STYLE);
    label.setFont(font);
    label.setColor(color);
    write(label, x, y);
  }

  private void link(String text, float y) {
    float width = (float) Math.ceil(UiKit.sora(12).getLineWidth(text)) + 2f;
    ActionButton link = new ActionButton(text, Look.TEXT, width, LINK_HEIGHT);
    link.addClickCommands(source -> onLink.run());
    write(link, PAD, y);
  }

  /** Puts an element in the panel. No layout sizes what is attached: it is given its own size. */
  private void write(Panel element, float x, float y) {
    element.setSize(element.getPreferredSize());
    element.setLocalTranslation(x, y, Z_TEXT);
    root.attachChild(element);
    written.add(element);
  }

  /**
   * @param modalNode the node modals live in
   */
  public void attachTo(Node modalNode) {
    modalNode.attachChild(root);
  }

  @Override
  public void close() {
    root.removeFromParent();
  }

  /**
   * Puts the panel somewhere on the screen.
   *
   * @param corner its top left corner
   */
  public void place(Vector2f corner) {
    placedAt.set(corner);
    root.setLocalTranslation(corner.x, corner.y, root.getLocalTranslation().z);
  }

  /**
   * Draws the panel at another depth, without moving it.
   *
   * @param z its depth among the windows
   */
  public void setDepth(float z) {
    HudWindowRoot.setDepth(root, z);
  }

  /**
   * @return whether the user has moved the panel since it was last placed
   */
  public boolean isMoved() {
    Vector3f at = root.getLocalTranslation();
    return at.x != placedAt.x || at.y != placedAt.y;
  }

  /**
   * Pulls the panel back inside the screen, after the render surface has changed size.
   *
   * @param screenWidth width of the render surface in pixels
   * @param screenHeight height of the render surface in pixels
   */
  public void keepOnScreen(int screenWidth, int screenHeight) {
    WindowDragHandler.clamp(root, screenWidth, screenHeight, WindowHeader.HEIGHT);
  }

  public float height() {
    return root.getPreferredSize().y;
  }

  /**
   * @return the rectangle the panel covers on the screen
   */
  public ScreenRect area() {
    Vector3f at = root.getLocalTranslation();
    return new ScreenRect(at.x, at.y - height(), at.x + WIDTH, at.y);
  }

  /**
   * Keeps to the panel what reaches its background: every button, which the default listener
   * consumes, and the motions, the wheel being one. Lemur hands a motion nobody consumed to what
   * lies behind, where the mission timeline would zoom.
   */
  private static final class Shield extends DefaultMouseListener {

    @Override
    public void mouseMoved(MouseMotionEvent event, Spatial target, Spatial capture) {
      event.setConsumed();
    }
  }
}
