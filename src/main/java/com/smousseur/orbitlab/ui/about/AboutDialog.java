package com.smousseur.orbitlab.ui.about;

import com.jme3.font.BitmapFont;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.form.ModalBackdrop;
import com.smousseur.orbitlab.ui.form.WindowHeader;
import java.util.List;
import java.util.Objects;

/**
 * The window that says what the application is: its icon, its name, its version, who wrote it,
 * under which licence, and whose pictures the Earth is drawn from.
 *
 * <p>A modal at the depth of the confirmations, centred on the screen, which no gesture moves. Its
 * cross and its button close it; a click beside it does nothing.
 *
 * <p>The dialog does not touch the simulation clock: opening one leaves time running exactly as it
 * was.
 */
public final class AboutDialog implements AutoCloseable {

  private static final float WIDTH = 400f;
  private static final float PAD_Y = 22f;
  private static final int ICON_SIDE = 64;
  private static final float LINE = 18f;
  private static final float ICON_GAP = 12f;
  private static final float NAME_GAP = 4f;
  private static final float CREDITS_GAP = 14f;
  private static final float BUTTON_GAP = 18f;

  /**
   * Whose pictures the Earth's textures are made from, which NASA asks for. The names are written
   * without their accents, which the interface's fonts do not hold; the README has them in full.
   */
  private static final List<String> EARTH_CREDITS =
      List.of(
          "Ground and clouds: Reto Stoeckli",
          "City lights: Joshua Stevens, Miguel Roman (Suomi NPP)",
          "Elevation: Jesse Allen, from GEBCO (BODC)");

  private static final float HEIGHT =
      WindowHeader.HEIGHT
          + PAD_Y
          + ICON_SIDE
          + ICON_GAP
          + LINE
          + NAME_GAP
          + 3 * LINE
          + CREDITS_GAP
          + (1 + EARTH_CREDITS.size()) * LINE
          + BUTTON_GAP
          + ActionButton.HEIGHT
          + PAD_Y;

  private static final float Z_CONTENT = 1f;

  private final ModalBackdrop backdrop;
  private final Container root;

  /**
   * @param version the version of the application, as its build names it
   * @param onClose run by the cross and by the button; the caller closes the dialog
   */
  public AboutDialog(String version, Runnable onClose) {
    Objects.requireNonNull(version, "version");
    Objects.requireNonNull(onClose, "onClose");

    // No click callback: the backdrop only shields, it never dismisses.
    backdrop = new ModalBackdrop(UiLayers.DIALOG_BACKDROP);

    root = new Container();
    TbtQuadBackgroundComponent shell = FormStyles.shellBg();
    FormStyles.clearMargin(shell);
    root.setBackground(shell);
    root.setPreferredSize(new Vector3f(WIDTH, HEIGHT, 0f));
    root.setSize(root.getPreferredSize());
    // Mouse on the dialog shell must not leak through to the backdrop.
    MouseEventControl.addListenersToSpatial(root, new DefaultMouseListener());

    WindowHeader header = new WindowHeader("ABOUT", WIDTH, onClose);
    put(header.getNode(), 0f);

    float y = -WindowHeader.HEIGHT - PAD_Y;
    put(UiKit.brandIcon(ICON_SIDE), y);
    y -= ICON_SIDE + ICON_GAP;
    line("OrbitLab", UiKit.sora(13), FormStyles.TEXT_PRIMARY, y);
    y -= LINE + NAME_GAP;
    line("Version " + version, UiKit.sora(12), FormStyles.TEXT_SECONDARY, y);
    y -= LINE;
    line("Author: Smousseur", UiKit.sora(12), FormStyles.TEXT_SECONDARY, y);
    y -= LINE;
    line("Apache License 2.0", UiKit.sora(12), FormStyles.TEXT_SECONDARY, y);
    y -= LINE + CREDITS_GAP;
    line("Earth imagery: NASA Earth Observatory", UiKit.sora(12), FormStyles.TEXT_PRIMARY, y);
    for (String credit : EARTH_CREDITS) {
      y -= LINE;
      line(credit, UiKit.sora(12), FormStyles.TEXT_SECONDARY, y);
    }
    y -= LINE + BUTTON_GAP;
    ActionButton ok = new ActionButton("OK", Look.PRIMARY);
    ok.addClickCommands(source -> onClose.run());
    put(ok, y);
  }

  private void line(String text, BitmapFont font, ColorRGBA color, float y) {
    Label label = new Label(text, FormStyles.STYLE);
    label.setFont(font);
    label.setColor(color);
    put(label, y);
  }

  /**
   * Puts an element in the middle of the window. No layout sizes what is attached: it is given its
   * own size, and a whole position, since a text laid between two pixels is drawn blurred.
   */
  private void put(Panel element, float y) {
    element.setSize(element.getPreferredSize());
    float x = Math.round((WIDTH - element.getSize().x) / 2f);
    element.setLocalTranslation(x, y, Z_CONTENT);
    root.attachChild(element);
  }

  /**
   * @param modalNode the node modals live in
   */
  public void attachTo(Node modalNode) {
    modalNode.attachChild(backdrop.getNode());
    modalNode.attachChild(root);
  }

  @Override
  public void close() {
    backdrop.getNode().removeFromParent();
    root.removeFromParent();
  }

  /** Keeps the window in the middle of the screen. Call once per frame. */
  public void update(Camera camera) {
    backdrop.update(camera);
    root.setLocalTranslation(
        Math.round((camera.getWidth() - WIDTH) / 2f),
        Math.round((camera.getHeight() + HEIGHT) / 2f),
        UiLayers.DIALOG);
  }
}
