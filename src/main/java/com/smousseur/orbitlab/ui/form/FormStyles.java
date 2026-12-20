package com.smousseur.orbitlab.ui.form;

import com.jme3.asset.AssetManager;
import com.jme3.math.ColorRGBA;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.core.GuiComponent;
import com.simsilica.lemur.style.Attributes;
import com.simsilica.lemur.style.Styles;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.Hover;

/**
 * The colour palette of the whole interface, with the shared Lemur styles and background factories
 * of its form-style windows.
 */
public final class FormStyles {

  public static final String STYLE = "form";

  // =================================================================
  //  FORM LAYOUT CONSTANTS
  // =================================================================

  /** Inner content width: WINDOW_WIDTH (880) - 2 * content horizontal inset (32). */
  public static final float CONTENT_WIDTH = 816f;

  /**
   * Inner content height of the mission wizard: the window (680) minus the header (36), the step
   * band (84) and the footer (92).
   */
  public static final float CONTENT_HEIGHT = 468f;

  /**
   * Horizontal inset of a form button. Public because it is also where such a button's skin
   * <i>starts</i>: the {@code form} style draws backgrounds inside the insets, so the visible left
   * edge of the application menu's chip stands this far in from the element's own origin. The
   * breadcrumb reads it to line its segments up with that edge without measuring pixels.
   */
  public static final float BUTTON_INSET_X = 22f;

  /** Vertical inset of a form button. */
  public static final float BUTTON_INSET_Y = 10f;

  // =================================================================
  //  COLOUR PALETTE
  // =================================================================
  /** blue-bright (#38bdf8). */
  public static final ColorRGBA ACCENT_BRIGHT = new ColorRGBA(0.220f, 0.741f, 0.973f, 1.0f);

  /** cyan (#22d3ee). */
  public static final ColorRGBA CYAN = new ColorRGBA(0.133f, 0.827f, 0.933f, 1.0f);

  /** border (#1a3a5c). */
  public static final ColorRGBA BORDER = new ColorRGBA(0.102f, 0.227f, 0.361f, 0.70f);

  /** text-hi (#e2f0ff). */
  public static final ColorRGBA TEXT_PRIMARY = new ColorRGBA(0.886f, 0.941f, 1.0f, 1.0f);

  /** text-mid (#7eb5d6). */
  public static final ColorRGBA TEXT_SECONDARY = new ColorRGBA(0.494f, 0.710f, 0.839f, 1.0f);

  /** text-lo (#3d6585). */
  public static final ColorRGBA TEXT_LO = new ColorRGBA(0.239f, 0.396f, 0.522f, 1.0f);

  /** success (#10b981). */
  public static final ColorRGBA SUCCESS = new ColorRGBA(0.063f, 0.725f, 0.506f, 1.0f);

  /** warning (#f59e0b). */
  public static final ColorRGBA WARNING = new ColorRGBA(0.961f, 0.620f, 0.043f, 1.0f);

  /** danger (#ef4444). */
  public static final ColorRGBA DANGER = new ColorRGBA(0.937f, 0.267f, 0.267f, 1.0f);

  // Buttons. Unlike the colours above, whose components are handed to the renderer as they are and
  // come out lighter than their hexadecimal value, these are drawn exactly as written: they were
  // chosen on the contrast measured on screen.

  /** Inside of a button carrying a window's main action. */
  public static final ColorRGBA ACTION = srgb(0x0369a1);

  public static final ColorRGBA ACTION_HOVER = srgb(0x0374b2);

  /** Inside of a button that loses something. */
  public static final ColorRGBA DESTRUCTIVE = srgb(0xb91c1c);

  public static final ColorRGBA DESTRUCTIVE_HOVER = srgb(0xcf2222);

  /** Edge of a button carrying a secondary action, which has no inside until it is hovered. */
  public static final ColorRGBA EDGE = srgb(0x2b5680);

  public static final ColorRGBA EDGE_HOVER = srgb(0x3f76ab);

  /** Inside of what the pointer is on: a secondary button, or the row of a list. */
  public static final ColorRGBA HOVER_FILL = srgb(0x153259);

  /** Inside of the chosen row of a list, a little darker than a chosen card. */
  public static final ColorRGBA CHOSEN_FILL = srgb(0x0e3a5c);

  /**
   * The light of the time capsule while it shows real time. Greener than {@link #SUCCESS}, which
   * comes out turquoise and would pass for the cyan of the date next to it.
   */
  public static final ColorRGBA LIVE = srgb(0x4ade80);

  /** What lies on the bright blue of a switch that is on. */
  public static final ColorRGBA ON_ACCENT = srgb(0x0d1d30);

  /** Inside of a tooltip: dark, so that its card stands out from the window it is drawn over. */
  public static final ColorRGBA TOOLTIP_FILL = srgb(0x0d1d30);

  /** Hides the white skin it tints. */
  public static final ColorRGBA NO_FILL = new ColorRGBA(1f, 1f, 1f, 0f);

  public static final ColorRGBA DISABLED_FILL = srgb(0x14263f);
  public static final ColorRGBA DISABLED_EDGE = srgb(0x203955);
  public static final ColorRGBA DISABLED_TEXT = srgb(0x7390ab);

  /**
   * An icon that cannot be used. Fainter than {@link #TEXT_LO}, the grey of a switch that is off,
   * which a click turns on.
   */
  public static final ColorRGBA DISABLED_ICON = withAlpha(TEXT_LO, 0.6f);

  /** Modal backdrop tint (black @ 60% alpha). */
  public static final ColorRGBA BACKDROP = new ColorRGBA(0f, 0f, 0f, 0.60f);

  private static final String BACKGROUND_ATTR = "background";
  private static final String INSETS_ATTR = "insets";
  private static final String COLOR_ATTR = "color";
  private static final String HIGHLIGHT_ATTR = "highlightColor";
  private static final String FOCUS_ATTR = "focusColor";
  private static final String FONT_ATTR = "font";

  private FormStyles() {}

  /** An opaque colour that reads on screen as its hexadecimal value. */
  private static ColorRGBA srgb(int hex) {
    return new ColorRGBA()
        .setAsSrgb((hex >> 16 & 0xff) / 255f, (hex >> 8 & 0xff) / 255f, (hex & 0xff) / 255f, 1f);
  }

  /**
   * A colour of the palette with another opacity.
   *
   * @param color the colour, left as it is
   * @param alpha the opacity, from 0 to 1
   * @return a new colour
   */
  public static ColorRGBA withAlpha(ColorRGBA color, float alpha) {
    return new ColorRGBA(color.r, color.g, color.b, alpha);
  }

  /**
   * The colour a row of a list gives its skin, {@link UiKit#rowBg()}: the only place that decides
   * it, for the menu, the lists and the two mission windows.
   *
   * @param state how the row stands to the pointer
   * @param chosen whether it is the chosen row of its list, which the pointer does not change
   */
  public static ColorRGBA rowFill(Hover.State state, boolean chosen) {
    if (chosen) {
      return CHOSEN_FILL;
    }
    return state == Hover.State.HOVERED ? HOVER_FILL : NO_FILL;
  }

  // =================================================================
  //  BACKGROUND FACTORIES (wizard texture atlas)
  // =================================================================

  /** 9-slice shell background (34x34 texture, 16-pixel corners). */
  public static TbtQuadBackgroundComponent shellBg() {
    return UiKit.wizardBg9("wizard-shell", 16);
  }

  /**
   * The header of a window: the 9-slice of {@link #shellBg()} as far as its two upper corners go,
   * so the header follows the rounded edge of the window it covers, over a line at its foot.
   */
  public static TbtQuadBackgroundComponent windowHeaderBg() {
    TbtQuadBackgroundComponent header = UiKit.wizardBg9("window-header", 16);
    header.setMargin(0f, 0f);
    return header;
  }

  /** Flat header strip. */
  public static QuadBackgroundComponent headerBg() {
    return UiKit.wizardFlat("header-bg");
  }

  /** Flat footer strip. */
  public static QuadBackgroundComponent footerBg() {
    return UiKit.wizardFlat("footer-bg");
  }

  /** 9-slice input / textfield background (18x18 texture, 8-pixel corners). */
  public static TbtQuadBackgroundComponent inputBg() {
    return UiKit.wizardBg9("input", 8);
  }

  /**
   * Drops the default margin of a modal shell background so the window's own insets are the only
   * padding. No-op on background types that carry no margin.
   */
  public static void clearMargin(GuiComponent background) {
    if (background instanceof TbtQuadBackgroundComponent quad) {
      quad.setMargin(0f, 0f);
    } else if (background instanceof QuadBackgroundComponent quad) {
      quad.setMargin(0f, 0f);
    }
  }

  // =================================================================
  //  STYLE REGISTRATION
  // =================================================================

  public static void init(AssetManager assetManager) {
    Styles styles = GuiGlobals.getInstance().getStyles();

    Attributes c = styles.getSelector("container", STYLE);
    c.set(BACKGROUND_ATTR, null);
    c.set(INSETS_ATTR, new Insets3f(0, 0, 0, 0));

    Attributes l = styles.getSelector("label", STYLE);
    l.set(COLOR_ATTR, TEXT_PRIMARY);
    l.set(FONT_ATTR, UiKit.sora(13));

    Attributes b = styles.getSelector("button", STYLE);
    b.set(BACKGROUND_ATTR, UiKit.wizardBg9("btn-ghost", 8));
    b.set(COLOR_ATTR, TEXT_PRIMARY);
    // Left out, Lemur draws a hovered button in yellow and the last one clicked in green.
    b.set(HIGHLIGHT_ATTR, TEXT_PRIMARY);
    b.set(FOCUS_ATTR, TEXT_PRIMARY);
    b.set(FONT_ATTR, UiKit.sora(13));
    b.set(
        INSETS_ATTR, new Insets3f(BUTTON_INSET_Y, BUTTON_INSET_X, BUTTON_INSET_Y, BUTTON_INSET_X));

    // Top-left application menu. The title button needs nothing of its own: it is a plain
    // Button(FormStyles.STYLE) and takes btn-ghost, Sora 13 and TEXT_PRIMARY from the selector
    // above. Only the dropdown and its entries are a look the form style did not already carry —
    // "s'il lui faut une autre allure, c'est un sélecteur de plus", never an override at
    // construction.
    // Title chip: the shape of any form button — same insets, same font, same text colour, all
    // inherited from the "button" selector above — except that the HUD's one permanently visible
    // entry point is never a ghost. It wears the hover skin at rest, and answers the mouse with its
    // label alone: a chip that appeared and disappeared under the cursor would read as a widget
    // that comes and goes.
    Attributes menuTitle = styles.getSelector("menu.title.button", STYLE);
    menuTitle.set(BACKGROUND_ATTR, UiKit.wizardBg9("btn-ghost-hover", 8));
    menuTitle.set(HIGHLIGHT_ATTR, ACCENT_BRIGHT);

    Attributes menu = styles.getSelector("menu", STYLE);
    // The shell's 9-slice carries a 16-pixel margin of its own, which would push the entries that
    // far in from both edges and leave a selection floating in the middle of the dropdown. The
    // padding around the list is the selector's insets, and nothing else.
    TbtQuadBackgroundComponent menuBg = shellBg();
    clearMargin(menuBg);
    menu.set(BACKGROUND_ATTR, menuBg);
    menu.set(INSETS_ATTR, new Insets3f(8, 6, 8, 6));

    Attributes menuItem = styles.getSelector("menu.item", STYLE);
    menuItem.set(BACKGROUND_ATTR, UiKit.rowBg());
    menuItem.set(COLOR_ATTR, TEXT_SECONDARY);
    menuItem.set(FONT_ATTR, UiKit.sora(12));
    menuItem.set(INSETS_ATTR, new Insets3f(7, 12, 7, 12));

    Attributes tf = styles.getSelector("textField", STYLE);
    tf.set(BACKGROUND_ATTR, inputBg());
    tf.set(COLOR_ATTR, TEXT_PRIMARY);
    tf.set(FONT_ATTR, UiKit.ibmPlexMono(11));
    tf.set(INSETS_ATTR, new Insets3f(8, 12, 8, 12));

    Attributes s = styles.getSelector("slider", STYLE);
    s.set(BACKGROUND_ATTR, UiKit.wizardFlat("slider-track"));

    Attributes sThumb = styles.getSelector("slider.thumb.button", STYLE);
    sThumb.set("text", "");
    sThumb.set(BACKGROUND_ATTR, UiKit.wizardFlat("slider-thumb"));
    sThumb.set(COLOR_ATTR, TEXT_PRIMARY);
    sThumb.set(FONT_ATTR, UiKit.sora(1));
    sThumb.set(INSETS_ATTR, new Insets3f(0, 0, 0, 0));
  }
}
