package com.smousseur.orbitlab.ui.component;

import com.jme3.font.BitmapFont;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.form.CloseCross;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A card that says something happened: a computation that succeeded, with "Watch" to go and see it,
 * a workspace saved, or a failure, with its reason.
 *
 * <p>Every card has the same width and is as tall as what it says. Its title holds on one line, the
 * name it carries cut when it has to be; the reason holds on {@link #REASON_LINES} lines at most,
 * the whole of it being in the log. A stripe on its left edge tells success from failure at a
 * glance, in green or in amber: red is kept for what is lost.
 *
 * <p>Its children are placed by hand, as the mock-up measured them, and nothing moves to make room
 * for them. The card takes the pointer, so a click on it never reaches what it covers; only its
 * cross and its "Watch" do anything.
 */
public final class NoticeCard extends Container {

  /** Width of every card. */
  public static final float WIDTH = 300f;

  /** Room of the title, between the left edge and the cross. */
  public static final float TITLE_ROOM = 250f;

  /** How many lines a reason may take. */
  public static final int REASON_LINES = 3;

  private static final float PAD_X = 14f;
  private static final float PAD_Y = 12f;
  private static final float GAP = 6f;
  private static final float STRIPE_WIDTH = 3f;
  private static final float STRIPE_INSET = 4f;
  private static final float WATCH_WIDTH = 96f;

  /** What a card is for. */
  public enum Tone {
    SUCCESS,
    FAILURE
  }

  /**
   * What a card says.
   *
   * @param tone success or failure
   * @param before what the title says before the name it carries
   * @param name the name the title carries, which is what is cut when the title is too long
   * @param after what the title says after the name
   * @param reason why it failed, or {@code null} for nothing under the title
   * @param watch whether the card offers to watch what it speaks of
   */
  public record Content(
      Tone tone, String before, String name, String after, String reason, boolean watch) {

    public Content {
      Objects.requireNonNull(tone, "tone");
      Objects.requireNonNull(before, "before");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(after, "after");
    }

    /**
     * @param mission the name of the mission computed
     * @return the card of a computation that succeeded, with "Watch"
     */
    public static Content ready(String mission) {
      return new Content(Tone.SUCCESS, "", mission, " is ready", null, true);
    }

    /**
     * @param workspace the name of the workspace written
     * @return the card of a workspace that was saved, with nothing to click but its cross
     */
    public static Content saved(String workspace) {
      return new Content(Tone.SUCCESS, "\"", workspace, "\" saved", null, false);
    }

    /**
     * @param mission the name of the mission that failed
     * @param reason why it failed
     * @return the card of a mission that failed
     */
    public static Content failed(String mission, String reason) {
      return failure("", mission, " failed", reason);
    }

    /**
     * @param before what the title says before the name
     * @param name the name the title carries
     * @param after what the title says after the name
     * @param reason why it failed
     * @return the card of a failure
     */
    public static Content failure(String before, String name, String after, String reason) {
      return new Content(Tone.FAILURE, before, name, after, reason, false);
    }
  }

  private final ActionButton watchButton;

  /**
   * @param content what the card says
   * @param onClose run by its cross
   * @param onWatch run by its "Watch", if it has one
   */
  public NoticeCard(Content content, Runnable onClose, Runnable onWatch) {
    Objects.requireNonNull(content, "content");
    Objects.requireNonNull(onClose, "onClose");
    Objects.requireNonNull(onWatch, "onWatch");
    setBackground(FormStyles.shellBg());
    setBorder(null);

    Label title = title(content);
    List<Label> reason = reason(content);
    float height = PAD_Y + title.getPreferredSize().y;
    if (!reason.isEmpty()) {
      height += GAP;
      for (Label line : reason) {
        height += line.getPreferredSize().y;
      }
    }
    if (content.watch()) {
      height += GAP + ActionButton.COMPACT_HEIGHT;
    }
    height += PAD_Y;
    Vector3f size = new Vector3f(WIDTH, height, 0f);
    setPreferredSize(size);
    setSize(size);

    attachChild(stripe(content.tone(), height));
    place(title, PAD_X, -PAD_Y);
    CloseCross.attach(this, WIDTH - PAD_X - CloseCross.ICON_SIZE, -PAD_Y - 1f, 1f, onClose);
    float top = -PAD_Y - title.getPreferredSize().y - GAP;
    for (Label line : reason) {
      place(line, PAD_X, top);
      top -= line.getPreferredSize().y;
    }
    if (content.watch()) {
      watchButton =
          new ActionButton("Watch", Look.PRIMARY, WATCH_WIDTH, ActionButton.COMPACT_HEIGHT);
      watchButton.addClickCommands(source -> onWatch.run());
      watchButton.setSize(watchButton.getPreferredSize());
      watchButton.setLocalTranslation(
          WIDTH - PAD_X - WATCH_WIDTH, -(height - PAD_Y - ActionButton.COMPACT_HEIGHT), 1f);
      attachChild(watchButton);
    } else {
      watchButton = null;
    }
    UiKit.shield(this);
  }

  /**
   * Greys "Watch" out, or lights it up. Does nothing on a card without one.
   *
   * @param enabled whether watching would be served now
   */
  public void setWatchEnabled(boolean enabled) {
    if (watchButton != null && watchButton.isEnabled() != enabled) {
      watchButton.setEnabled(enabled);
    }
  }

  /**
   * Whether a point of the screen lies on the card, its edges included.
   *
   * @param point the point, in screen pixels from the bottom left
   * @return {@code true} when the card covers it
   */
  public boolean covers(Vector2f point) {
    Vector3f topLeft = getWorldTranslation();
    return point.x >= topLeft.x
        && point.x <= topLeft.x + WIDTH
        && point.y <= topLeft.y
        && point.y >= topLeft.y - getSize().y;
  }

  private static Label title(Content content) {
    BitmapFont font = UiKit.sora(13);
    String text =
        TextFit.around(
            content.before(), content.name(), content.after(), TITLE_ROOM, font::getLineWidth);
    return label(text, font, FormStyles.TEXT_PRIMARY);
  }

  private static List<Label> reason(Content content) {
    List<Label> lines = new ArrayList<>();
    if (content.reason() == null) {
      return lines;
    }
    BitmapFont font = UiKit.ibmPlexMono(11);
    for (String line :
        TextFit.wrap(content.reason(), WIDTH - 2 * PAD_X, REASON_LINES, font::getLineWidth)) {
      lines.add(label(line, font, FormStyles.TEXT_SECONDARY));
    }
    return lines;
  }

  private static Label label(String text, BitmapFont font, ColorRGBA color) {
    Label label = new Label(text, FormStyles.STYLE);
    label.setFont(font);
    label.setColor(color);
    label.setBackground(null);
    return label;
  }

  private void place(Label label, float x, float y) {
    label.setSize(label.getPreferredSize());
    label.setLocalTranslation(x, y, 1f);
    attachChild(label);
  }

  private static Container stripe(Tone tone, float height) {
    Container stripe = new Container();
    stripe.setBackground(
        new QuadBackgroundComponent(
            tone == Tone.SUCCESS ? FormStyles.SUCCESS : FormStyles.WARNING));
    Vector3f size = new Vector3f(STRIPE_WIDTH, height - 2 * STRIPE_INSET, 0f);
    stripe.setPreferredSize(size);
    stripe.setSize(size);
    stripe.setLocalTranslation(1f, -STRIPE_INSET, 1f);
    return stripe;
  }
}
