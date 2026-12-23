package com.smousseur.orbitlab.ui.form;

import com.jme3.font.BitmapFont;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.mission.MissionResultText;
import java.util.Objects;
import java.util.function.ToDoubleFunction;

/**
 * Minimal confirmation modal: a single question, a Cancel button and a button that says what it
 * does. It has no close button — the ways out are the two buttons and ESC, which is the keyboard
 * equivalent of Cancel, so the caller always learns the outcome.
 *
 * <p>Its own {@link ModalBackdrop} sits above whatever modal opened it (see {@link
 * UiLayers#DIALOG_BACKDROP}) and swallows every mouse event, which is what makes the dialog modal
 * against an already-modal panel: the widget underneath keeps rendering but cannot be clicked.
 * Clicking the backdrop still does nothing — dismissing with the mouse has to be an explicit
 * Cancel.
 *
 * <p>The dialog does not touch the simulation clock: opening one leaves time running exactly as it
 * was.
 */
public class ConfirmDialog implements AutoCloseable {

  private static final float WIDTH = 380f;
  private static final float HEIGHT = 120f;
  private static final float PAD_X = 24f;
  private static final float PAD_Y = 22f;
  private static final float INNER_WIDTH = WIDTH - 2 * PAD_X;
  private static final float QUESTION_HEIGHT = 24f;
  private static final float BUTTON_GAP = 12f;

  private final ModalBackdrop backdrop;
  private final Container root;

  private Runnable onConfirm = () -> {};
  private Runnable onCancel = () -> {};
  private boolean visible = false;

  /**
   * @param question the single line shown above the buttons, short enough to fit on it
   * @param verb what the confirming button does, written on it
   * @param look {@link Look#DANGER} when confirming loses something, {@link Look#PRIMARY} otherwise
   */
  public ConfirmDialog(String question, String verb, Look look) {
    Objects.requireNonNull(question, "question");
    Objects.requireNonNull(verb, "verb");

    // No click callback: the backdrop only shields, it never dismisses.
    backdrop = new ModalBackdrop(UiLayers.DIALOG_BACKDROP);

    root = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    root.setPreferredSize(new Vector3f(WIDTH, HEIGHT, 0));
    // The padding is the 9-slice's margin: the skin is drawn over the whole box and the children
    // inside the margin, whereas insets would shrink the skin itself.
    TbtQuadBackgroundComponent shell = FormStyles.shellBg();
    shell.setMargin(PAD_X, PAD_Y);
    root.setBackground(shell);
    root.setBorder(null);

    Label questionLabel = root.addChild(new Label(question, FormStyles.STYLE));
    questionLabel.setPreferredSize(new Vector3f(INNER_WIDTH, QUESTION_HEIGHT, 0));
    questionLabel.setFont(questionFont());
    questionLabel.setColor(FormStyles.TEXT_PRIMARY);
    questionLabel.setTextHAlignment(HAlignment.Center);
    questionLabel.setTextVAlignment(VAlignment.Center);

    root.addChild(UiKit.vSpacer(HEIGHT - 2 * PAD_Y - QUESTION_HEIGHT - ActionButton.HEIGHT));

    Container buttons = root.addChild(new Container(new BoxLayout(Axis.X, FillMode.None)));
    buttons.setBackground(null);
    buttons.setPreferredSize(new Vector3f(INNER_WIDTH, ActionButton.HEIGHT, 0));

    float clusterWidth = 2 * ActionButton.WIDTH + BUTTON_GAP;
    buttons.addChild(UiKit.hSpacer((INNER_WIDTH - clusterWidth) / 2f));

    Button cancelButton = buttons.addChild(new ActionButton("Cancel", Look.OUTLINE));
    cancelButton.addClickCommands(src -> onCancel.run());

    buttons.addChild(UiKit.hSpacer(BUTTON_GAP));

    Button confirmButton = buttons.addChild(new ActionButton(verb, look));
    confirmButton.addClickCommands(src -> onConfirm.run());

    // Mouse on the dialog shell must not leak through to the backdrop.
    MouseEventControl.addListenersToSpatial(
        root,
        new DefaultMouseListener() {
          @Override
          public void click(MouseButtonEvent event, Spatial target, Spatial capture) {
            event.setConsumed();
          }
        });
  }

  /**
   * Asks before something that has a name of its own is lost. A name too long for the dialog is
   * cut, never the question: nothing limits how long a user's name can be.
   *
   * @param verb what confirming does to it, as in {@code Delete}
   * @param name the name of what is lost
   */
  public static ConfirmDialog forLossOf(String verb, String name) {
    return asking(verb, name, verb);
  }

  /**
   * The same before the trajectory computed for a mission is erased, and the mission kept.
   *
   * @param mission the name of the mission
   */
  public static ConfirmDialog forLossOfTrajectory(String mission) {
    return asking("Discard the trajectory of", mission, "Discard");
  }

  /**
   * The same before the computation of a mission is stopped, and what it has found so far lost.
   *
   * @param mission the name of the mission
   */
  public static ConfirmDialog forStopOf(String mission) {
    return asking("Stop computing", mission, "Stop");
  }

  private static ConfirmDialog asking(String loss, String name, String verb) {
    String question = question(loss, name, INNER_WIDTH, questionFont()::getLineWidth);
    return new ConfirmDialog(question, verb, Look.DANGER);
  }

  static String question(String loss, String name, float room, ToDoubleFunction<String> width) {
    String shown =
        MissionResultText.fit(name, room, cut -> width.applyAsDouble(question(loss, cut)));
    return question(loss, shown);
  }

  private static String question(String loss, String name) {
    return loss + " \"" + name + "\"?";
  }

  private static BitmapFont questionFont() {
    return UiKit.sora(13);
  }

  public void attachTo(Node modalNode) {
    modalNode.attachChild(backdrop.getNode());
    modalNode.attachChild(root);
    visible = true;
  }

  @Override
  public void close() {
    backdrop.getNode().removeFromParent();
    root.removeFromParent();
    visible = false;
  }

  public boolean isVisible() {
    return visible;
  }

  public void update(Camera cam) {
    if (!visible) return;
    backdrop.update(cam);
    centerOnScreen(cam.getWidth(), cam.getHeight());
  }

  /**
   * Action run when the user clicks the confirming button. The caller is responsible for closing
   * the dialog.
   */
  public void setOnConfirm(Runnable action) {
    this.onConfirm = action != null ? action : () -> {};
  }

  /** Action run when the user clicks Cancel. The caller is responsible for closing the dialog. */
  public void setOnCancel(Runnable action) {
    this.onCancel = action != null ? action : () -> {};
  }

  private void centerOnScreen(int screenWidth, int screenHeight) {
    float x = Math.round((screenWidth - WIDTH) / 2f);
    float y = Math.round((screenHeight + HEIGHT) / 2f);
    root.setLocalTranslation(x, y, UiLayers.DIALOG);
  }
}
