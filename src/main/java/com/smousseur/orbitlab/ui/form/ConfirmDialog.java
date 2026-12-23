package com.smousseur.orbitlab.ui.form;

import com.jme3.font.BitmapFont;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.math.ColorRGBA;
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
 * does. {@link #forUnsaved} adds a line under the question and a third answer. It has no close
 * button — the ways out are its buttons and ESC, which is the keyboard equivalent of Cancel, so the
 * caller always learns the outcome.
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

  /** Three buttons and their gaps do not hold in the width of the other questions. */
  private static final float UNSAVED_WIDTH = 460f;

  private static final float PAD_X = 24f;
  private static final float PAD_Y = 22f;
  private static final float QUESTION_HEIGHT = 24f;
  private static final float DETAIL_HEIGHT = 20f;
  private static final float ABOVE_BUTTONS = 18f;
  private static final float BUTTON_GAP = 12f;

  private final ModalBackdrop backdrop;
  private final Container root;
  private final float width;
  private final float height;

  private Runnable onConfirm = () -> {};
  private Runnable onDiscard = () -> {};
  private Runnable onCancel = () -> {};
  private boolean visible = false;

  /**
   * @param question the single line shown above the buttons, short enough to fit on it
   * @param verb what the confirming button does, written on it
   * @param look {@link Look#DANGER} when confirming loses something, {@link Look#PRIMARY} otherwise
   */
  public ConfirmDialog(String question, String verb, Look look) {
    this(WIDTH, question, "", new ActionButton(verb, look));
  }

  /**
   * @param width the width of the window
   * @param question what is asked
   * @param detail what is said under the question, or an empty text
   * @param answers the buttons at the right of Cancel, the confirming one last
   */
  private ConfirmDialog(float width, String question, String detail, ActionButton... answers) {
    Objects.requireNonNull(question, "question");
    float innerWidth = innerWidth(width);
    this.width = width;
    this.height =
        2 * PAD_Y
            + QUESTION_HEIGHT
            + (detail.isEmpty() ? 0f : DETAIL_HEIGHT)
            + ABOVE_BUTTONS
            + ActionButton.HEIGHT;

    // No click callback: the backdrop only shields, it never dismisses.
    backdrop = new ModalBackdrop(UiLayers.DIALOG_BACKDROP);

    root = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    root.setPreferredSize(new Vector3f(width, height, 0));
    // The padding is the 9-slice's margin: the skin is drawn over the whole box and the children
    // inside the margin, whereas insets would shrink the skin itself.
    TbtQuadBackgroundComponent shell = FormStyles.shellBg();
    shell.setMargin(PAD_X, PAD_Y);
    root.setBackground(shell);
    root.setBorder(null);

    root.addChild(
        line(question, questionFont(), FormStyles.TEXT_PRIMARY, innerWidth, QUESTION_HEIGHT));
    if (!detail.isEmpty()) {
      root.addChild(
          line(detail, detailFont(), FormStyles.TEXT_SECONDARY, innerWidth, DETAIL_HEIGHT));
    }
    root.addChild(UiKit.vSpacer(ABOVE_BUTTONS));

    Container buttons = root.addChild(new Container(new BoxLayout(Axis.X, FillMode.None)));
    buttons.setBackground(null);
    buttons.setPreferredSize(new Vector3f(innerWidth, ActionButton.HEIGHT, 0));

    float clusterWidth = ActionButton.WIDTH + answers.length * (BUTTON_GAP + ActionButton.WIDTH);
    buttons.addChild(UiKit.hSpacer((innerWidth - clusterWidth) / 2f));

    Button cancelButton = buttons.addChild(new ActionButton("Cancel", Look.OUTLINE));
    cancelButton.addClickCommands(src -> onCancel.run());

    for (ActionButton answer : answers) {
      buttons.addChild(UiKit.hSpacer(BUTTON_GAP));
      buttons.addChild(answer);
    }
    answers[answers.length - 1].addClickCommands(src -> onConfirm.run());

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

  private static float innerWidth(float width) {
    return width - 2 * PAD_X;
  }

  private static Label line(
      String text, BitmapFont font, ColorRGBA color, float width, float height) {
    Label line = new Label(text, FormStyles.STYLE);
    line.setPreferredSize(new Vector3f(width, height, 0));
    line.setFont(font);
    line.setColor(color);
    line.setTextHAlignment(HAlignment.Center);
    line.setTextVAlignment(VAlignment.Center);
    return line;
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

  /**
   * Asks what becomes of the missions before they are left: confirming saves them, and {@link
   * #setOnDiscard} is told when they are given up instead.
   *
   * @param work what would be lost
   */
  public static ConfirmDialog forUnsaved(UnsavedWork work) {
    float room = innerWidth(UNSAVED_WIDTH);
    ActionButton discard = new ActionButton("Don't save", Look.DANGER);
    ConfirmDialog dialog =
        new ConfirmDialog(
            UNSAVED_WIDTH,
            work.question(room, questionFont()::getLineWidth),
            work.detail(room, detailFont()::getLineWidth),
            discard,
            new ActionButton("Save", Look.PRIMARY));
    discard.addClickCommands(src -> dialog.onDiscard.run());
    return dialog;
  }

  private static ConfirmDialog asking(String loss, String name, String verb) {
    String question = question(loss, name, innerWidth(WIDTH), questionFont()::getLineWidth);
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

  private static BitmapFont detailFont() {
    return UiKit.sora(12);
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

  /**
   * Action run when the user clicks the button that gives up what could be saved. The caller is
   * responsible for closing the dialog.
   */
  public void setOnDiscard(Runnable action) {
    this.onDiscard = action != null ? action : () -> {};
  }

  /** Action run when the user clicks Cancel. The caller is responsible for closing the dialog. */
  public void setOnCancel(Runnable action) {
    this.onCancel = action != null ? action : () -> {};
  }

  private void centerOnScreen(int screenWidth, int screenHeight) {
    float x = Math.round((screenWidth - width) / 2f);
    float y = Math.round((screenHeight + height) / 2f);
    root.setLocalTranslation(x, y, UiLayers.DIALOG);
  }
}
