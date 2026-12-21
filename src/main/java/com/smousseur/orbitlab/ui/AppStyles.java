package com.smousseur.orbitlab.ui;

import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import com.jme3.font.BitmapFont;
import com.simsilica.lemur.GuiGlobals;
import com.smousseur.orbitlab.ui.breadcrumb.BreadcrumbStyles;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.timeline.TimelineStyles;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The layout constants the HUD widgets share, and the initialization of OrbitLab's Lemur styles.
 *
 * <p>The colours are not here: the interface has one palette, in {@link FormStyles}.
 *
 * <p>Call {@link #init(AssetManager)} once from {@code OrbitLabApplication.simpleInitApp()} after
 * {@code GuiGlobals.initialize()} and {@code BaseStyles.loadGlassStyle()}.
 */
public final class AppStyles {

  private static final Logger logger = LogManager.getLogger(AppStyles.class);

  // -------------------------------------------------------------------------
  // HUD layout constants
  // -------------------------------------------------------------------------

  /** Margin in pixels between the screen edge and any HUD widget. */
  public static final float HUD_MARGIN_PX = 16f;

  /**
   * Height in pixels of the breadcrumb band running across the top of the screen. Fixed, and
   * deliberately independent of the depth of the hierarchy it displays: it is the origin of the
   * HUD's vertical anchoring chain, so a height that varied with the focus would move everything
   * below it every time the camera changed body.
   */
  public static final float BREADCRUMB_BAND_HEIGHT_PX = 36f;

  /**
   * Where the breadcrumb's first segment starts in the band: right of the menu bar, its divider and
   * the room after it. A constant rather than a value passed from the bar, so that the breadcrumb
   * never moves; {@code AppMenuBarTest} checks that the bar ends exactly here, and fails when a
   * title or a font change makes it wider or narrower.
   */
  public static final float BREADCRUMB_START_X_PX = 321f;

  /** Vertical gap in pixels between two HUD widgets stacked in the same corner. */
  public static final float HUD_STACK_GAP_PX = 8f;

  /**
   * Pixels between the top of the screen and the first HUD widget under the breadcrumb band. The
   * band is reserved permanently — no other widget may occupy that height — so nothing anchored to
   * the top edge measures from the edge itself.
   *
   * <p>What separates the two is the stacking gap, not the screen-edge margin: the band is a widget
   * above them, not an edge to keep clear of, and the row below reads as detached from it at 16 px.
   * Declared after the two constants it sums, which is what the language requires of a field
   * initialised from its own class.
   */
  public static final float HUD_TOP_OFFSET_PX = BREADCRUMB_BAND_HEIGHT_PX + HUD_STACK_GAP_PX;

  // -------------------------------------------------------------------------

  private AppStyles() {}

  /**
   * Loads a BitmapFont from the given classpath path, falling back to Lemur's default font when the
   * resource is missing.
   *
   * @param assetManager the JME3 asset manager
   * @param path the font resource path (e.g. {@code "fonts/share-tech-mono-14.fnt"})
   * @return the loaded font, or Lemur's default if the asset is not present
   */
  public static BitmapFont loadFontSafe(AssetManager assetManager, String path) {
    try {
      return assetManager.loadFont(path);
    } catch (AssetNotFoundException e) {
      logger.debug("Font not found: {}, using Lemur default", path);
      return GuiGlobals.getInstance().loadFont("Interface/Fonts/Default.fnt");
    }
  }

  /**
   * Initializes all widget styles in one pass.
   *
   * @param assetManager the JME3 asset manager forwarded to each style initializer
   */
  public static void init(AssetManager assetManager) {
    UiKit.init(assetManager);
    FormStyles.init(assetManager);
    TimelineStyles.init(assetManager);
    // No asset manager: the breadcrumb selectors state only what differs from the form style they
    // extend, and fonts are not part of it.
    BreadcrumbStyles.init();
  }
}
