package com.smousseur.orbitlab.ui;

import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import com.jme3.font.BitmapFont;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.simsilica.lemur.*;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.IconComponent;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.MouseEventControl;
import com.simsilica.lemur.event.MouseListener;
import com.simsilica.lemur.focus.FocusNavigationFunctions;
import com.simsilica.lemur.input.InputMapper;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.HashMap;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Shared UI utilities: gradient backgrounds, font loaders, and layout helpers.
 *
 * <p>Call {@link #init(AssetManager)} once from {@link AppStyles#init(AssetManager)} before any
 * style class uses {@link #gradientBackground(ColorRGBA)}.
 */
public final class UiKit {

  private static final Logger logger = LogManager.getLogger(UiKit.class);

  private static final String GRADIENT_TEXTURE = "com/simsilica/lemur/icons/bordered-gradient.png";
  private static final String FONT_MONO = "fonts/share-tech-mono-%d.fnt";
  private static final String FONT_IBM_PLEX_MONO = "fonts/ibmplexmono-regular-%d.fnt";
  private static final String FONT_SORA = "fonts/sora-medium-%d.fnt";
  private static final String INTERFACE_DIR = "interface";
  private static final String WIZARD_DIR = "interface/wizard";
  private static final String MISSIONS_DIR = "interface/missions";
  private static final String ROSTER_DIR = MISSIONS_DIR + "/roster";
  private static final String COMMON_DIR = "interface/common";
  private static final String BRAND_DIR = "interface/brand";
  private static final String PNG_EXT = ".png";

  private static AssetManager assetManager;
  private static Texture gradientTex;
  private static final Map<String, Texture2D> textureCache = new HashMap<>();

  /**
   * The listener of {@link #shield}. It overrides {@code mouseButtonEvent} only to leave the event
   * alone: the default implementation consumes every button.
   */
  private static final MouseListener SHIELD_LISTENER =
      new DefaultMouseListener() {
        @Override
        public void mouseButtonEvent(MouseButtonEvent event, Spatial target, Spatial capture) {}
      };

  private UiKit() {}

  /**
   * Loads the shared gradient texture and stores the asset manager for later calls.
   *
   * @param am the JME3 asset manager
   */
  public static void init(AssetManager am) {
    assetManager = am;
    gradientTex = am.loadTexture(GRADIENT_TEXTURE);
  }

  /**
   * Keeps Space and both Enter keys from clicking the button that holds the keyboard focus.
   *
   * <p>A clicked button keeps the focus, so Space, which plays and pauses the clock, also clicked
   * it again. When Lemur's focus navigation starts, it puts Space and both Enter keys on {@link
   * FocusNavigationFunctions#F_ACTIVATE}, but only if nothing is mapped to that function yet:
   * mapping the gamepad button it also uses is enough to keep the keys off. To be called after
   * {@code GuiGlobals.initialize} and before the focus navigation state initializes.
   *
   * @param mapper the input mapper of the interface
   */
  public static void keepActivationOffTheKeyboard(InputMapper mapper) {
    mapper.map(
        FocusNavigationFunctions.F_ACTIVATE, com.simsilica.lemur.input.Button.JOYSTICK_BUTTON3);
  }

  /**
   * Creates a 9-slice gradient background tinted to {@code color}.
   *
   * <p>Uses the Lemur built-in {@code bordered-gradient.png} texture loaded once during {@link
   * #init(AssetManager)}.
   *
   * @param color the tint colour
   * @return a new background component
   */
  public static TbtQuadBackgroundComponent gradientBackground(ColorRGBA color) {
    TbtQuadBackgroundComponent bg =
        TbtQuadBackgroundComponent.create(gradientTex, 1, 1, 1, 126, 126, 1f, false);
    bg.setColor(color);
    return bg;
  }

  /**
   * Loads {@code share-tech-mono}, the font of the timeline and of the telemetry, at the given
   * pixel size. Bundled variants: <b>12, 14</b>.
   *
   * <p><b>An unbundled size does not fail, it falls back</b> to Lemur's default face — a silent
   * substitution that only shows up on screen, and only to someone who knows what the font should
   * look like.
   *
   * @param size pixel size (must match a bundled variant)
   * @return the bitmap font, never {@code null}
   */
  public static BitmapFont mono(int size) {
    return AppStyles.loadFontSafe(assetManager, String.format(FONT_MONO, size));
  }

  /**
   * Returns a fixed-size transparent container used for padding in layouts.
   *
   * @param width preferred width in pixels
   * @param height preferred height in pixels
   * @return a new spacer container with no background
   */
  public static Container spacer(float width, float height) {
    Container s = new Container();
    s.setPreferredSize(new Vector3f(width, height, 0));
    s.setBackground(null);
    return s;
  }

  /** Returns a vertical gap spacer with zero width. */
  public static Container vSpacer(float height) {
    return spacer(0, height);
  }

  /** Returns a horizontal gap spacer with zero height. */
  public static Container hSpacer(float width) {
    return spacer(width, 0);
  }

  /**
   * Loads an icon texture into a fixed-size container. Falls back to an empty container when the
   * asset is missing.
   *
   * @param iconPath asset path
   * @param width preferred width in pixels
   * @param height preferred height in pixels
   * @return container with the icon background, or an empty container on missing asset
   */
  public static Container iconPlaceholder(String iconPath, float width, float height) {
    Container icon = new Container();
    icon.setPreferredSize(new Vector3f(width, height, 0));
    try {
      Texture tex = assetManager.loadTexture(iconPath);
      icon.setBackground(new QuadBackgroundComponent(tex));
    } catch (AssetNotFoundException e) {
      logger.debug("Icon not found: {}, using empty placeholder", iconPath);
      icon.setBackground(null);
    }
    return icon;
  }

  /**
   * Loads a texture (bilinear, no mipmaps), caching it for reuse. Returns {@code null} on a missing
   * asset. The cache goes by the name alone: two directories never hold the same one.
   */
  private static Texture2D loadTexture(String directory, String name) {
    Texture2D cached = textureCache.get(name);
    if (cached != null) return cached;
    try {
      Texture2D tex = (Texture2D) assetManager.loadTexture(directory + "/" + name + PNG_EXT);
      tex.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
      tex.setMagFilter(Texture.MagFilter.Bilinear);
      textureCache.put(name, tex);
      return tex;
    } catch (AssetNotFoundException e) {
      logger.warn("Texture not found: {}", name);
      return null;
    }
  }

  /**
   * The skin of a row in a list: white, hidden until {@link FormStyles#rowFill} tints it. It is
   * laid at rest too, since a row without a skin can only be picked on the letters of its texts.
   */
  public static TbtQuadBackgroundComponent rowBg() {
    TbtQuadBackgroundComponent bg = commonBg9("button-fill", 8);
    bg.setMargin(0f, 0f);
    bg.setColor(FormStyles.NO_FILL);
    return bg;
  }

  /**
   * Builds a 9-slice background from a wizard v2 texture. The texture is assumed to be square and
   * uses {@code border} pixels from every edge as the non-stretched corner region.
   *
   * @param name texture name without extension or folder
   * @param border inset (pixels) on every side of the texture
   * @return a 9-slice background, or a flat gradient fallback when the texture is missing
   */
  public static TbtQuadBackgroundComponent wizardBg9(String name, int border) {
    return bg9(WIZARD_DIR, name, border);
  }

  /** Same as {@link #wizardBg9} for a texture that several windows share. */
  public static TbtQuadBackgroundComponent commonBg9(String name, int border) {
    return bg9(COMMON_DIR, name, border);
  }

  private static TbtQuadBackgroundComponent bg9(String directory, String name, int border) {
    Texture2D tex = loadTexture(directory, name);
    if (tex == null) return gradientBackground(ColorRGBA.DarkGray);
    int w = tex.getImage().getWidth();
    int h = tex.getImage().getHeight();
    return TbtQuadBackgroundComponent.create(
        tex, 1f, border, border, w - border, h - border, 1f, false);
  }

  /** Builds a flat (non 9-slice) background from a wizard v2 texture. */
  private static QuadBackgroundComponent flat(String directory, String name) {
    Texture2D tex = loadTexture(directory, name);
    if (tex == null) return new QuadBackgroundComponent(ColorRGBA.DarkGray);
    return new QuadBackgroundComponent(tex);
  }

  /** Builds a flat (non 9-slice) background from a wizard v2 texture. */
  public static QuadBackgroundComponent rosterFlat(String name) {
    return flat(ROSTER_DIR, name);
  }

  /**
   * Returns a roster texture for a caller that needs the texture itself rather than a background —
   * a geometry it will transform, which no {@code QuadBackgroundComponent} can be.
   *
   * @param name the texture name, without directory or extension
   * @return the cached texture, or {@code null} on a missing asset
   */
  public static Texture2D rosterTexture(String name) {
    return loadTexture(ROSTER_DIR, name);
  }

  /**
   * Builds a material drawing a monochrome icon as a coloured alpha mask.
   *
   * <p>Not {@code Unshaded}: that shader multiplies its colour by the texel, which cannot tint a
   * black icon. See {@code MatDefs/Ui/IconMask.frag}.
   *
   * @param textureName the roster texture whose alpha carries the shape
   * @param tint the colour to draw it in
   * @return the material, or {@code null} when the texture is missing
   */
  public static Material iconMaskMaterial(String textureName, ColorRGBA tint) {
    Texture2D tex = rosterTexture(textureName);
    if (tex == null) return null;
    Material mat = new Material(assetManager, "MatDefs/Ui/IconMask.j3md");
    mat.setTexture("MaskMap", tex);
    mat.setColor("Color", tint.clone());
    mat.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
    mat.getAdditionalRenderState().setDepthWrite(false);
    return mat;
  }

  /** Builds a flat (non 9-slice) background from a wizard v2 texture. */
  public static QuadBackgroundComponent wizardFlat(String name) {
    return flat(WIZARD_DIR, name);
  }

  /** Builds a flat (non 9-slice) background from a wizard v2 texture. */
  public static QuadBackgroundComponent missionsFlat(String name) {
    return flat(MISSIONS_DIR, name);
  }

  /** Builds a flat (non 9-slice) background from a wizard v2 texture. */
  public static QuadBackgroundComponent flat(String name) {
    return flat(COMMON_DIR, name);
  }

  /**
   * Returns a fixed-size container backed by a wizard v2 icon texture. Falls back to an empty
   * container on missing asset.
   */
  public static Container wizardIcon(String name, float width, float height) {
    return iconPlaceholder(WIZARD_DIR + "/" + name + PNG_EXT, width, height);
  }

  /**
   * Returns the icon of the application, in its own colours. It is drawn for each size, and the
   * smaller it is the fewer details it has, so it is never scaled.
   *
   * @param side side of the icon in pixels, one of those bundled: <b>16, 18, 24, 32, 48, 64,
   *     128</b>
   */
  public static Container brandIcon(int side) {
    return iconPlaceholder(BRAND_DIR + "/orbitlab-" + side + PNG_EXT, side, side);
  }

  /** Builds a Lemur {@link IconComponent} pointing at a wizard v2 texture. */
  public static IconComponent wizardIconComponent(String name) {
    return new IconComponent(WIZARD_DIR + "/" + name + PNG_EXT);
  }

  /**
   * Builds a square {@link IconComponent} of a fixed pixel size, tinted to a single colour.
   *
   * <p>The tint is what lets icons drawn in their own accent (the mission action glyphs are cyan,
   * magenta and amber) sit in one list without turning it into a Christmas tree.
   *
   * @param name texture path relative to {@code interface/}, without the {@code .png} extension
   * @param size side of the icon in pixels, independent of the texture's own resolution
   * @param tint colour multiplied into the texture
   */
  public static IconComponent tintedIcon(String name, float size, ColorRGBA tint) {
    return tintedIcon(name, size, size, tint);
  }

  /**
   * Same as {@link #tintedIcon(String, float, ColorRGBA)} for a glyph that is not square, such as
   * the caret.
   */
  public static IconComponent tintedIcon(String name, float width, float height, ColorRGBA tint) {
    IconComponent icon = new IconComponent(INTERFACE_DIR + "/" + name + PNG_EXT);
    icon.setIconSize(new Vector2f(width, height));
    icon.setColor(tint);
    return icon;
  }

  /**
   * Loads {@code ibmplexmono-regular}, the font of the values and labels of the windows, at the
   * given pixel size. Bundled variants: <b>10, 11, 13</b>; see {@link #mono(int)} for what an
   * unbundled one costs.
   *
   * @param size pixel size (must match a bundled variant)
   * @return the bitmap font, never {@code null}
   */
  public static BitmapFont ibmPlexMono(int size) {
    return AppStyles.loadFontSafe(assetManager, String.format(FONT_IBM_PLEX_MONO, size));
  }

  /**
   * Loads {@code sora-medium}, the font of the titles, names and buttons, at the given pixel size.
   * Bundled variants: <b>1, 12, 13</b> — the 1 px one is the invisible slider-thumb label, not a
   * mistake. See {@link #mono(int)} for what an unbundled size costs.
   *
   * @param size pixel size (must match a bundled variant)
   * @return the bitmap font, never {@code null}
   */
  public static BitmapFont sora(int size) {
    return AppStyles.loadFontSafe(assetManager, String.format(FONT_SORA, size));
  }

  public static Container fieldLabelRow(
      String text, String iconName, float iconSize, float labelGap) {
    Container row = new Container(new BoxLayout(Axis.X, FillMode.None));
    row.setBackground(null);
    row.addChild(UiKit.wizardIcon(iconName, iconSize, iconSize));
    row.addChild(UiKit.hSpacer(labelGap));
    Label label = row.addChild(new Label(text, FormStyles.STYLE));
    label.setFont(UiKit.ibmPlexMono(11));
    label.setColor(FormStyles.TEXT_SECONDARY);
    return row;
  }

  public static Container fieldLabelRow(String text, String iconName) {
    return fieldLabelRow(text, iconName, 14f, 6f);
  }

  /**
   * Makes a panel's root the hover target over its own background, so that a gap between its
   * children does not count as the scene behind it.
   *
   * <p>Lemur resolves the hover target by walking up from the geometry under the cursor to the
   * first node carrying an enabled listener control; a container without one is transparent to it,
   * and the scene sensor behind would be entered through the panel. The shield is such a control,
   * and it does nothing else: children with their own listener stay targets of their own, and no
   * button is consumed — a camera rotation started on the background of the timeline or of the
   * breadcrumb still turns, exactly as before the shield. On a free window it does not, but that is
   * the camera's decision, not the shield's.
   *
   * @param root the panel's root
   */
  public static void shield(Spatial root) {
    MouseEventControl.addListenersToSpatial(root, SHIELD_LISTENER);
  }
}
