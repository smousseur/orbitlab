package com.smousseur.orbitlab.ui.component;

import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.TooltipCard.Line;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Says what an element that wears no word is for, or what a cut text says in full, once the pointer
 * has stayed on it for a moment.
 *
 * <p>The wait keeps a pointer that crosses a list from opening a card on every icon. It is skipped
 * when another card has just been on screen: the user is then reading them one after the other.
 *
 * <p>The card is a child of the element it names. A list built again under the pointer takes its
 * icons off the scene, and the card has to go with its own: Lemur only tells the old icon that the
 * pointer left the next time it looks for what is under it. The skipped wait then opens the card of
 * the new icon at once.
 *
 * <p>Nothing is to be attached to an element that cannot be used: a tooltip listens to the pointer,
 * and Lemur hands it to the first element that does, where a disabled icon leaves it to its row.
 * The one exception is a grey choice among others that can be made, as in the mode picker: it takes
 * the pointer anyway, and its card says why it is grey.
 */
public final class Tooltip extends AbstractControl {

  /** How long the pointer has to stay on an element, in seconds. */
  public static final float DELAY = 0.4f;

  /** How long after a card has gone the next one still opens at once, in seconds. */
  private static final float GRACE = 0.4f;

  /** Between the element and its card, in pixels. */
  static final float GAP = 6f;

  /** Kept between a card and the edge of the screen, in pixels. */
  private static final float SCREEN_MARGIN = 4f;

  private final Panel anchor;
  private final Supplier<String> title;

  /** A second line under the title, or {@code null} when the title says it all. */
  private final String detail;

  /** Built by the first opening: most icons of a list are never pointed at. */
  private TooltipCard card;

  private boolean pointed;
  private float waited;

  private Tooltip(Panel anchor, Supplier<String> title, String detail) {
    this.anchor = Objects.requireNonNull(anchor, "anchor");
    this.title = Objects.requireNonNull(title, "title");
    this.detail = detail;
  }

  /**
   * Names an element whose purpose never changes.
   *
   * @param element the element the pointer is looked for on, and the card stands above
   * @param title what the card says
   */
  public static void on(Panel element, String title) {
    Objects.requireNonNull(title, "title");
    attach(element, new Tooltip(element, () -> title, null));
  }

  /**
   * Names an element whose purpose changes as it is used.
   *
   * @param element the element the pointer is looked for on, and the card stands above
   * @param title gives what the card says, asked again on every frame the card is open
   */
  public static void on(Panel element, Supplier<String> title) {
    attach(element, new Tooltip(element, title, null));
  }

  /**
   * Names an element that stands in a larger zone.
   *
   * @param zone what the pointer is looked for on
   * @param anchor what the card stands above, in the zone
   * @param title what the card says
   */
  public static void on(Panel zone, Panel anchor, String title) {
    Objects.requireNonNull(title, "title");
    attach(zone, new Tooltip(anchor, () -> title, null));
  }

  /**
   * Names an element that stands in a larger zone, and explains it.
   *
   * @param zone what the pointer is looked for on
   * @param anchor what the card stands above, in the zone
   * @param title the first line of the card
   * @param detail the second line of the card
   */
  public static void on(Panel zone, Panel anchor, String title, String detail) {
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(detail, "detail");
    attach(zone, new Tooltip(anchor, () -> title, detail));
  }

  private static void attach(Panel zone, Tooltip tooltip) {
    zone.addControl(tooltip);
    MouseEventControl.addListenersToSpatial(zone, tooltip.new Listener());
  }

  @Override
  protected void controlUpdate(float tpf) {
    if (!pointed) {
      return;
    }
    waited += tpf;
    // Asked for here and not once for all when the pointer comes: an element of the mode picker is
    // told of it while still out of the scene, and only reaches its top once it is updated.
    LastCard lastCard = LastCard.of(spatial);
    if (isOpen() || waited >= DELAY || lastCard.isRecent()) {
      open();
      lastCard.see();
    }
  }

  @Override
  protected void controlRender(RenderManager renderManager, ViewPort viewPort) {
    // The card is an ordinary element of the scene: nothing is drawn from here.
  }

  private boolean isOpen() {
    return card != null && card.getParent() != null;
  }

  /** Also called while the card is open: its text and the place of its element may have changed. */
  private void open() {
    if (card == null) {
      card = new TooltipCard();
    }
    card.write(lines());
    if (!isOpen()) {
      anchor.attachChild(card);
    }
    place();
  }

  private void close() {
    if (card != null) {
      card.removeFromParent();
    }
  }

  private List<Line> lines() {
    List<Line> lines = new ArrayList<>();
    lines.add(new Line(title.get(), UiKit.sora(12), FormStyles.TEXT_PRIMARY));
    if (detail != null) {
      lines.add(new Line(detail, UiKit.ibmPlexMono(11), FormStyles.TEXT_SECONDARY));
    }
    return lines;
  }

  private void place() {
    Vector3f at = anchor.getWorldTranslation();
    Vector3f size = card.getSize();
    float screenWidth = GuiGlobals.getInstance().getPopupState().getGuiSize().x;
    float centred = at.x + (anchor.getSize().x - size.x) / 2f;
    float rightmost = screenWidth - SCREEN_MARGIN - size.x;
    float left = Math.max(SCREEN_MARGIN, Math.min(centred, rightmost));
    float top = at.y + GAP + size.y;
    // On whole pixels: a text laid between two of them is drawn blurred.
    card.setLocalTranslation(
        Math.round(left) - at.x, Math.round(top) - at.y, UiLayers.TOOLTIP - at.z);
  }

  /**
   * Listens to the mouse events rather than the cursor ones. When a button is held on an element
   * that has left the scene, Lemur no longer looks for what is under the pointer if that element
   * listens to its cursor events: the whole interface would keep its hover as it was until the
   * release.
   */
  private final class Listener extends DefaultMouseListener {

    @Override
    public void mouseEntered(MouseMotionEvent event, Spatial target, Spatial capture) {
      pointed = true;
      waited = 0f;
    }

    @Override
    public void mouseExited(MouseMotionEvent event, Spatial target, Spatial capture) {
      pointed = false;
      close();
    }

    /** Leaves the event alone: the default implementation consumes every button. */
    @Override
    public void mouseButtonEvent(MouseButtonEvent event, Spatial target, Spatial capture) {}
  }

  /**
   * Remembers when a card was last on screen, for all the tooltips of one scene. It lives at the
   * top of that scene, which outlasts every element a card can stand on.
   */
  private static final class LastCard extends AbstractControl {

    private float age = Float.MAX_VALUE;

    static LastCard of(Spatial element) {
      Spatial top = element;
      while (top.getParent() != null) {
        top = top.getParent();
      }
      LastCard last = top.getControl(LastCard.class);
      if (last == null) {
        last = new LastCard();
        top.addControl(last);
      }
      return last;
    }

    boolean isRecent() {
      return age < GRACE;
    }

    void see() {
      age = 0f;
    }

    @Override
    protected void controlUpdate(float tpf) {
      age += tpf;
    }

    @Override
    protected void controlRender(RenderManager renderManager, ViewPort viewPort) {
      // It only counts time.
    }
  }
}
