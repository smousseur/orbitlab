package com.smousseur.orbitlab.ui.mission.wizard;

import com.jme3.math.Vector3f;
import com.simsilica.lemur.*;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.InsetsComponent;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.wizard.component.ProgressBar;

public class WizardFooter {

  private static final float FOOTER_HEIGHT = 92f;
  private static final float BUTTON_GAP = 12f;
  private static final float PAD_X = 32f;
  private static final float PAD_Y = 18f;

  /** Air between the edge of the strip and what stands on it: what centres the buttons in it. */
  private static final float STRIP_PAD = (FOOTER_HEIGHT - 2 * PAD_Y - ActionButton.HEIGHT) / 2f;

  /** Air above the progress label, which centres the label and its bar on the buttons. */
  private static final float PROGRESS_TOP = 7f;

  private static final float PROGRESS_W = 120f;
  private static final float PROGRESS_H = 4f;

  private final Container root;
  private final Button cancelButton;
  private final Button previousButton;
  private final Button nextButton;
  private final ProgressBar progressBar;
  private final Label progressLabel;

  private static final String DEFAULT_SUBMIT_LABEL = "Create";

  private String submitLabel = DEFAULT_SUBMIT_LABEL;

  /** Usable width of the strip, between its paddings. */
  private final float innerWidth;

  private Runnable onCancel = () -> {};
  private Runnable onPrevious = () -> {};
  private Runnable onNext = () -> {};

  public WizardFooter() {
    this(0f);
  }

  public WizardFooter(float preferredWidth) {
    this.innerWidth = Math.max(0f, preferredWidth - 2 * (PAD_X + STRIP_PAD));
    root = new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE);
    root.setPreferredSize(new Vector3f(preferredWidth, FOOTER_HEIGHT, 0));
    root.setInsetsComponent(new InsetsComponent(new Insets3f(PAD_Y, PAD_X, PAD_Y, PAD_X)));
    QuadBackgroundComponent strip = FormStyles.footerBg();
    strip.setMargin(STRIP_PAD, STRIP_PAD);
    root.setBackground(strip);

    cancelButton = new ActionButton("Cancel", Look.OUTLINE);
    cancelButton.addClickCommands(src -> onCancel.run());

    previousButton = new ActionButton("Previous", Look.OUTLINE);
    previousButton.addClickCommands(src -> onPrevious.run());

    nextButton = new ActionButton("Next", Look.PRIMARY);
    nextButton.addClickCommands(src -> onNext.run());

    progressBar = new ProgressBar(PROGRESS_W, PROGRESS_H);
    progressLabel = new Label("PROGRESS", FormStyles.STYLE);
    progressLabel.setFont(UiKit.ibmPlexMono(11));
    progressLabel.setColor(FormStyles.TEXT_LO);
  }

  public Container getNode() {
    return root;
  }

  public void setOnCancel(Runnable action) {
    this.onCancel = action != null ? action : () -> {};
  }

  public void setOnPrevious(Runnable action) {
    this.onPrevious = action != null ? action : () -> {};
  }

  public void setOnNext(Runnable action) {
    this.onNext = action != null ? action : () -> {};
  }

  /**
   * Sets the wording of the last step's confirmation button — "Create" for a new mission, "Update"
   * when the wizard reopened on an existing one. Takes effect the next time the footer renders the
   * last step.
   *
   * @param label the button label, or {@code null} to restore the default
   */
  public void setSubmitLabel(String label) {
    this.submitLabel = label != null ? label : DEFAULT_SUBMIT_LABEL;
  }

  public void setStep(MissionWizardStep step) {
    root.clearChildren();

    Container progressCol = new Container(new BoxLayout(Axis.Y, FillMode.None));
    progressCol.setBackground(null);
    progressCol.setPreferredSize(new Vector3f(PROGRESS_W, ActionButton.HEIGHT, 0));
    progressCol.addChild(UiKit.vSpacer(PROGRESS_TOP));
    progressCol.addChild(progressLabel);
    progressCol.addChild(progressBar.getNode());
    root.addChild(progressCol);

    float clusterW = ActionButton.WIDTH + BUTTON_GAP + ActionButton.WIDTH;
    if (step.index() > 0) {
      clusterW += ActionButton.WIDTH + BUTTON_GAP;
    }
    float leadingW = Math.max(0f, innerWidth - PROGRESS_W - clusterW);
    root.addChild(UiKit.hSpacer(leadingW));

    Container cluster = root.addChild(new Container(new BoxLayout(Axis.X, FillMode.None)));
    cluster.setBackground(null);
    cluster.setPreferredSize(new Vector3f(clusterW, ActionButton.HEIGHT, 0));
    cluster.addChild(cancelButton);
    cluster.addChild(UiKit.hSpacer(BUTTON_GAP));
    if (step.index() > 0) {
      cluster.addChild(previousButton);
      cluster.addChild(UiKit.hSpacer(BUTTON_GAP));
    }
    cluster.addChild(nextButton);

    nextButton.setText(step == MissionWizardStep.LAUNCHER ? submitLabel : "Next");

    progressBar.setProgress((step.index() + 1f) / (float) MissionWizardStep.COUNT);
  }
}
