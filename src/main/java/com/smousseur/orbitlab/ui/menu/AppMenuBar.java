package com.smousseur.orbitlab.ui.menu;

import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.IconComponent;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.MouseEventControl;
import com.simsilica.lemur.style.ElementId;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.Hover;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.form.ModalBackdrop;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The menu bar in the band at the top of the screen: one title per menu, from the left end of the
 * band to a thin divider, or at its right end, and under each title the menu it opens.
 *
 * <p>Purely presentation — it holds no open/closed truth and runs no action. Clicks and the pointer
 * entering a title are reported through {@link #setOnTitleClicked}, {@link #setOnTitleEntered},
 * {@link #setOnItemClicked} and {@link #setOnDismiss}; the owning app state decides what they mean
 * and pushes the resulting state back with {@link #setOpenMenu}, {@link #setChecked} and {@link
 * #setEnabled}.
 *
 * <p>The titles stand inside the band and nothing of a closed bar goes below it. The breadcrumb
 * starts at {@link AppStyles#BREADCRUMB_START_X_PX}, which is where the titles of the left end,
 * divider included.
 *
 * <p>Everything the widget shows comes from the {@code form} style: the titles carry {@code
 * menu.title.button}, the menus {@code menu} and the entries {@code menu.item}. The only calls that
 * touch a skin attribute here are the fills and colours that follow the pointer, the open menu, a
 * check mark and a disabled entry.
 */
public final class AppMenuBar implements AutoCloseable {

  /** Height of a title, centred in the band: its fill keeps 4 px of the band above and below it. */
  private static final float TITLE_HEIGHT = 28f;

  private static final float ITEM_HEIGHT = 32f;
  private static final float ICON_SIZE = 16f;
  private static final float CHECK_SIZE = 14f;

  /** Room kept between the longest label of a menu and the check mark at its right edge. */
  private static final float CHECK_GAP = 12f;

  /** Insets of the {@code menu} selector, counted twice in a menu's width and height. */
  private static final float DROPDOWN_PAD_X = 6f;

  private static final float DROPDOWN_PAD_Y = 8f;

  /** Gap between an entry's icon and its label, as a half-margin on each side of the icon box. */
  private static final float ICON_HALF_GAP = 3f;

  /** Same idea on a title, set in a larger font than the entries. */
  private static final float TITLE_ICON_HALF_GAP = 4f;

  private static final float SEPARATOR_HEIGHT = 1f;

  /**
   * Breathing room kept above and below a separator. The entries' hover frames are full-bleed, so
   * without it the rule would sit flush against the row it parts from the group below.
   */
  private static final float SEPARATOR_GAP = 6f;

  /** Vertical gap between the band and a menu opened under it. */
  private static final float DROPDOWN_GAP = 4f;

  private static final float DIVIDER_HEIGHT = 16f;
  private static final float DIVIDER_WIDTH = 1f;

  /**
   * Room between the last title's frame and the divider. With the title's own 12 px of padding, its
   * text stands 16 px from the divider.
   */
  private static final float DIVIDER_GAP_BEFORE = 4f;

  /**
   * Room between the divider and the breadcrumb's first frame. With that segment's own 8 px of
   * padding, the breadcrumb's text stands 16 px from the divider as well.
   */
  private static final float DIVIDER_GAP_AFTER = 8f;

  /** Extra component layer, holding an entry's check mark. */
  private static final String LAYER_TRAILING = "trailing";

  private static final ElementId TITLE_ID = new ElementId("menu.title.button");
  private static final ElementId MENU_ID = new ElementId("menu");
  private static final ElementId ITEM_ID = new ElementId("menu.item");

  private final Node parent;
  private final Map<String, MenuView> menus = new LinkedHashMap<>();
  private final Map<String, ItemView> itemsById = new LinkedHashMap<>();
  private final Panel divider;
  private final ModalBackdrop catcher;

  /** The menu on screen, or {@code null} while every menu is closed. */
  private MenuView open;

  private float rightEdge;
  private int screenWidth;
  private int screenHeight;

  private Consumer<String> onTitleClicked = id -> {};
  private Consumer<String> onTitleEntered = id -> {};
  private Consumer<String> onItemClicked = id -> {};
  private Runnable onDismiss = () -> {};

  /**
   * Builds the titles and their menus, and puts the titles on screen. Nothing is placed until
   * {@link #layout} is called.
   *
   * @param parent the node the titles, the divider and the open menu hang from
   * @param specs the menus, in the order their titles read from the left
   */
  public AppMenuBar(Node parent, List<AppMenuSpec> specs) {
    this.parent = Objects.requireNonNull(parent, "parent");
    Objects.requireNonNull(specs, "specs");
    for (AppMenuSpec spec : specs) {
      MenuView menu = new MenuView(spec);
      menus.put(spec.id(), menu);
      parent.attachChild(menu.title);
    }

    divider = new Panel();
    divider.setBackground(new QuadBackgroundComponent(FormStyles.BORDER));
    Vector3f dividerSize = new Vector3f(DIVIDER_WIDTH, DIVIDER_HEIGHT, 0f);
    divider.setPreferredSize(dividerSize);
    divider.setSize(dividerSize);
    parent.attachChild(divider);

    catcher = new ModalBackdrop(UiLayers.MENU_CATCHER, new ColorRGBA(0f, 0f, 0f, 0f));
    catcher.setOnClick(() -> onDismiss.run());
  }

  /** Invoked with the menu id when a title is clicked. */
  public void setOnTitleClicked(Consumer<String> action) {
    this.onTitleClicked = action != null ? action : id -> {};
  }

  /** Invoked with the menu id when the pointer enters a title. */
  public void setOnTitleEntered(Consumer<String> action) {
    this.onTitleEntered = action != null ? action : id -> {};
  }

  /** Invoked with the entry id when an entry is clicked, disabled entries included. */
  public void setOnItemClicked(Consumer<String> action) {
    this.onItemClicked = action != null ? action : id -> {};
  }

  /** Invoked when the user clicks anywhere outside the open menu and the titles. */
  public void setOnDismiss(Runnable action) {
    this.onDismiss = action != null ? action : () -> {};
  }

  /**
   * Lays the titles end to end from the HUD margin, centred in the band, the divider after them,
   * and each menu under its own title. Those of the right end are laid from the other margin, their
   * menus kept to the same edge: opened from the left of their title, they would leave the screen.
   *
   * @param screenWidth width of the render surface in pixels
   * @param screenHeight height of the render surface in pixels — the band's top edge, since Lemur's
   *     GUI convention puts the translation at the element's top-left corner
   */
  public void layout(int screenWidth, int screenHeight) {
    this.screenWidth = screenWidth;
    this.screenHeight = screenHeight;
    float band = AppStyles.BREADCRUMB_BAND_HEIGHT_PX;
    float titleTop = screenHeight - (band - TITLE_HEIGHT) * 0.5f;
    float menuTop = screenHeight - band - DROPDOWN_GAP;
    float x = AppStyles.HUD_MARGIN_PX;
    float right = screenWidth - AppStyles.HUD_MARGIN_PX;
    for (MenuView menu : menus.values()) {
      Vector3f size = menu.title.getPreferredSize();
      menu.title.setSize(size);
      float titleLeft = menu.atRightEnd ? right - size.x : x;
      // Whole pixels, for the text of the entries: the width of a menu is not a whole number.
      float menuLeft =
          menu.atRightEnd ? FastMath.floor(right - menu.dropdown.getPreferredSize().x) : titleLeft;
      menu.title.setLocalTranslation(titleLeft, titleTop, UiLayers.MENU_TITLE);
      menu.dropdown.setLocalTranslation(menuLeft, menuTop, UiLayers.MENU_DROPDOWN);
      if (menu.atRightEnd) {
        right = titleLeft;
      } else {
        x += size.x;
      }
    }
    x += DIVIDER_GAP_BEFORE;
    divider.setLocalTranslation(
        x, screenHeight - (band - DIVIDER_HEIGHT) * 0.5f, UiLayers.MENU_TITLE);
    rightEdge = x + DIVIDER_WIDTH + DIVIDER_GAP_AFTER;
  }

  /**
   * Shows one menu, and the outside-click catcher behind it, or none.
   *
   * @param menuId the menu to show, or {@code null} to close whichever is open
   * @throws IllegalArgumentException if {@code menuId} is not a menu of this bar
   */
  public void setOpenMenu(String menuId) {
    MenuView next = menuId == null ? null : requireMenu(menuId);
    if (next == open) {
      return;
    }
    MenuView previous = open;
    open = next;
    if (previous != null) {
      previous.dropdown.removeFromParent();
      previous.titleHover.repaint();
    }
    if (next == null) {
      catcher.getNode().removeFromParent();
      return;
    }
    if (previous == null) {
      parent.attachChild(catcher.getNode());
    }
    parent.attachChild(next.dropdown);
    next.titleHover.repaint();
  }

  /** Shows or hides the check mark of a toggle entry. Unknown or non-toggle ids are ignored. */
  public void setChecked(String itemId, boolean value) {
    ItemView view = itemsById.get(itemId);
    if (view != null) {
      view.setChecked(value);
    }
  }

  /** Greys out an entry, or restores it. Unknown ids are ignored. */
  public void setEnabled(String itemId, boolean value) {
    ItemView view = itemsById.get(itemId);
    if (view != null) {
      view.setEnabled(value);
    }
  }

  /** Keeps the titles at their ends of the screen and the catcher over it. Call once per frame. */
  public void update(Camera camera) {
    if (camera.getWidth() != screenWidth || camera.getHeight() != screenHeight) {
      layout(camera.getWidth(), camera.getHeight());
    }
    catcher.update(camera);
  }

  @Override
  public void close() {
    setOpenMenu(null);
    for (MenuView menu : menus.values()) {
      menu.title.removeFromParent();
    }
    divider.removeFromParent();
  }

  /** The title of a menu, for the tests that check where it stands. */
  Button title(String menuId) {
    return requireMenu(menuId).title;
  }

  /** The element a menu opens on, attached or not. */
  Container dropdown(String menuId) {
    return requireMenu(menuId).dropdown;
  }

  /** Where the titles of the left end, divider and the room after it included, once laid out. */
  float rightEdge() {
    return rightEdge;
  }

  private MenuView requireMenu(String menuId) {
    MenuView menu = menus.get(menuId);
    if (menu == null) {
      throw new IllegalArgumentException("Unknown menu: " + menuId);
    }
    return menu;
  }

  /**
   * Re-orders an element's component stack so the skin is drawn <i>before</i> the insets, then
   * appends the content layers.
   *
   * <p>Lemur's default is the reverse — insets first — which makes them an outer margin: the
   * background is painted inside them and the element's own bounds stay empty around it. The menus
   * want padding, not margin. An entry's hover frame has to cover its whole row, or two consecutive
   * frames stand 14 px apart with the insets showing between them; a title's fill has to cover the
   * whole title, its text included; and the shell has to reach its own edges rather than shrink
   * onto the list.
   *
   * @param panel the element whose stack is re-ordered
   * @param contentLayers the layers that sit inside the insets, in draw order
   */
  private static void orderMenuLayers(Panel panel, String... contentLayers) {
    String[] order = new String[3 + contentLayers.length];
    order[0] = Panel.LAYER_BORDER;
    order[1] = Panel.LAYER_BACKGROUND;
    order[2] = Panel.LAYER_INSETS;
    System.arraycopy(contentLayers, 0, order, 3, contentLayers.length);
    panel.getControl(GuiControl.class).setLayerOrder(order);
  }

  private static float dropdownHeight(List<AppMenuItem> items) {
    float height = 2 * DROPDOWN_PAD_Y;
    for (AppMenuItem item : items) {
      height += ITEM_HEIGHT;
      if (item.separatorBefore()) {
        height += SEPARATOR_HEIGHT + 2 * SEPARATOR_GAP;
      }
    }
    return height;
  }

  /**
   * A 1-pixel rule. The repository's only divider texture is vertical (1×20), so a tinted panel
   * does the job here, as {@code TimelineWidget} already does in the other direction. Its width is
   * left to the menu: a vertical {@code BoxLayout} stretches every child to its content width.
   */
  private static Container separator() {
    Container rule = new Container();
    rule.setInsets(new Insets3f(0, 10, 0, 10));
    rule.setPreferredSize(new Vector3f(1f, SEPARATOR_HEIGHT, 0));
    rule.setBackground(new QuadBackgroundComponent(FormStyles.BORDER));
    rule.setAlpha(0.3f);
    return rule;
  }

  /** One title and the menu it opens. */
  private final class MenuView {

    private final Button title;
    private final Hover titleHover;
    private final Container dropdown;
    private final boolean atRightEnd;

    private MenuView(AppMenuSpec spec) {
      atRightEnd = spec.atRightEnd();
      title = new Button(spec.title(), TITLE_ID, FormStyles.STYLE);
      title.setTextVAlignment(VAlignment.Center);
      if (spec.hasIcon()) {
        IconComponent icon = UiKit.tintedIcon(spec.iconName(), ICON_SIZE, ColorRGBA.White);
        icon.setHAlignment(HAlignment.Left);
        icon.setMargin(TITLE_ICON_HALF_GAP, 0f);
        icon.setOffset(new Vector3f(-TITLE_ICON_HALF_GAP, 0f, 0f));
        title.setIcon(icon);
      }
      orderMenuLayers(title, Label.LAYER_ICON, Label.LAYER_SHADOW_TEXT, Label.LAYER_TEXT);
      // Rounded up so that every title, and the breadcrumb after the last one, starts on a whole
      // pixel: a bitmap font drawn from a fractional x is resampled and blurs.
      float titleWidth = FastMath.ceil(title.getPreferredSize().x);
      title.setPreferredSize(new Vector3f(titleWidth, TITLE_HEIGHT, 0f));
      title.addClickCommands(source -> onTitleClicked.accept(spec.id()));
      MouseEventControl.addListenersToSpatial(
          title,
          new DefaultMouseListener() {
            @Override
            public void mouseEntered(MouseMotionEvent event, Spatial target, Spatial capture) {
              onTitleEntered.accept(spec.id());
            }

            /** Leaves the click to the button: the default implementation consumes it. */
            @Override
            public void mouseButtonEvent(MouseButtonEvent event, Spatial target, Spatial capture) {}
          });
      titleHover = Hover.on(title, this::paintTitle);

      dropdown = new Container(new BoxLayout(Axis.Y, FillMode.None), MENU_ID, FormStyles.STYLE);
      // Lemur hands a click on a part that does not listen to whatever is behind it: without this,
      // a click on the frame or on a rule would reach the outside-click catcher and close the menu.
      MouseEventControl.addListenersToSpatial(dropdown, new DefaultMouseListener());
      orderMenuLayers(dropdown);
      float labelWidth = 0f;
      boolean anyToggle = false;
      for (AppMenuItem item : spec.items()) {
        if (item.separatorBefore()) {
          dropdown.addChild(UiKit.vSpacer(SEPARATOR_GAP));
          dropdown.addChild(separator());
          dropdown.addChild(UiKit.vSpacer(SEPARATOR_GAP));
        }
        ItemView view = new ItemView(item);
        itemsById.put(item.id(), view);
        dropdown.addChild(view.button);
        labelWidth = Math.max(labelWidth, view.button.getPreferredSize().x);
        anyToggle |= item.isToggle();
      }
      float contentWidth =
          Math.max(
              labelWidth + (anyToggle ? CHECK_GAP + CHECK_SIZE : 0f),
              titleWidth - 2 * DROPDOWN_PAD_X);
      for (AppMenuItem item : spec.items()) {
        itemsById
            .get(item.id())
            .button
            .setPreferredSize(new Vector3f(contentWidth, ITEM_HEIGHT, 0));
      }
      dropdown.setPreferredSize(
          new Vector3f(contentWidth + 2 * DROPDOWN_PAD_X, dropdownHeight(spec.items()), 0));
    }

    /**
     * The open title keeps the fill of a chosen row and the accent; a title under the pointer takes
     * the hover fill, its text turned to the accent by the style's own {@code highlightColor}.
     */
    private void paintTitle(Hover.State state) {
      boolean isOpen = open == this;
      if (title.getBackground() instanceof TbtQuadBackgroundComponent skin) {
        skin.setColor(FormStyles.rowFill(state, isOpen));
      }
      title.setColor(isOpen ? FormStyles.ACCENT_BRIGHT : FormStyles.TEXT_PRIMARY);
    }
  }

  /** One rendered entry, plus the state transitions the style cannot express. */
  private final class ItemView {

    private final AppMenuItem item;
    private final Button button;
    private final IconComponent icon;
    private final Hover hover;

    private boolean checked;

    private ItemView(AppMenuItem item) {
      this.item = item;
      button = new Button(item.label(), ITEM_ID, FormStyles.STYLE);
      button.setTextVAlignment(VAlignment.Center);

      if (item.hasIcon()) {
        // The icon box is 6 px wider than the icon, then shifted back by half of that: the glyph
        // starts flush with the entry's left inset and leaves exactly 6 px before the label.
        icon = UiKit.tintedIcon(item.iconName(), ICON_SIZE, FormStyles.TEXT_SECONDARY);
        icon.setHAlignment(HAlignment.Left);
        icon.setMargin(ICON_HALF_GAP, 0f);
        icon.setOffset(new Vector3f(-ICON_HALF_GAP, 0f, 0f));
        button.setIcon(icon);
      } else {
        icon = null;
      }
      orderMenuLayers(
          button, Label.LAYER_ICON, LAYER_TRAILING, Label.LAYER_SHADOW_TEXT, Label.LAYER_TEXT);

      button.addClickCommands(source -> onItemClicked.accept(item.id()));
      hover = Hover.on(button, this::paint);
    }

    private void setChecked(boolean value) {
      if (!item.isToggle() || value == checked) return;
      checked = value;
      button.getControl(GuiControl.class).setComponent(LAYER_TRAILING, value ? checkIcon() : null);
      hover.repaint();
    }

    private void setEnabled(boolean value) {
      hover.setEnabled(value);
    }

    private void paint(Hover.State state) {
      // The skin comes from the style, and is this entry's own: Lemur clones it for each element.
      if (button.getBackground() instanceof TbtQuadBackgroundComponent skin) {
        skin.setColor(FormStyles.rowFill(state, false));
      }

      ColorRGBA text;
      ColorRGBA glyph;
      if (state == Hover.State.DISABLED) {
        text = FormStyles.TEXT_LO;
        glyph = FormStyles.TEXT_LO;
      } else if (checked) {
        text = FormStyles.TEXT_PRIMARY;
        glyph = FormStyles.ACCENT_BRIGHT;
      } else {
        text = FormStyles.TEXT_SECONDARY;
        glyph = FormStyles.TEXT_SECONDARY;
      }
      button.setColor(text);
      if (icon != null) {
        icon.setColor(glyph);
      }
    }

    private IconComponent checkIcon() {
      IconComponent check =
          UiKit.tintedIcon("wizard/icon-check-white", CHECK_SIZE, FormStyles.ACCENT_BRIGHT);
      check.setHAlignment(HAlignment.Right);
      return check;
    }
  }
}
