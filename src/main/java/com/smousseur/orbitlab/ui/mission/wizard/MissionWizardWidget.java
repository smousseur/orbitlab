package com.smousseur.orbitlab.ui.mission.wizard;

import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.simsilica.lemur.*;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.InsetsComponent;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.core.GuiComponent;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.operation.MissionComposer;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.form.ModalBackdrop;
import com.smousseur.orbitlab.ui.form.ModalPlacement;
import com.smousseur.orbitlab.ui.form.WindowHeader;
import com.smousseur.orbitlab.ui.mission.wizard.step.*;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class MissionWizardWidget implements AutoCloseable {
  private static final Logger logger = LogManager.getLogger(MissionWizardWidget.class);

  private static final float WINDOW_WIDTH = 880f;
  private static final float WINDOW_HEIGHT = 680f;

  /** Height of the band the steps stand in, under the header. */
  private static final float STEP_BAND_HEIGHT = 84f;

  private static final float STEP_BAND_PAD_X = 32f;
  private static final float STEP_BAND_PAD_Y = 18f;

  private final ModalBackdrop backdrop;
  private final Container root;
  private final ModalPlacement placement;
  private final WizardStepper stepper;
  private final WizardFooter footer;
  private final Container content;
  private final StepMissionType stepMissionType;
  private final StepParameters stepParameters;
  private final StepLaunchSite stepLaunchSite;
  private final StepLauncher stepLauncher;

  private final Map<MissionWizardStep, Container> stepPanels =
      new EnumMap<>(MissionWizardStep.class);
  private final Map<MissionWizardStep, StepValues> stepValues;
  private final boolean editMode;
  private MissionWizardStep currentStep = MissionWizardStep.MISSION;
  private boolean visible = false;

  /** What the form showed on its first frame, {@code null} until then. */
  private Shown openedWith;

  private Runnable onClose = () -> {};
  private Runnable onCancel = () -> {};
  private Runnable onHelp = () -> {};
  private Consumer<Map<String, Object>> onSubmit = values -> {};

  /**
   * Opens the wizard, prefilled on the values of an existing mission when {@code initialValues} is
   * non-null — the edit mode. Editing differs from creating on three points: the header says so,
   * the last step confirms with "Update" rather than "Create", and the mission type is locked,
   * since a mission's stages, propellant budget and eligible payloads all derive from it.
   *
   * <p>The type on display is the one {@code context.missionContext()} currently selects, so a
   * caller opening the wizard on a mission must select that mission's type first: every step reads
   * the type from the context, not from {@code initialValues}.
   *
   * @param context the application context
   * @param initialValues values to prefill the steps with, or {@code null} to open blank
   * @param windowSearch where the launch windows are searched, off the render thread; {@code
   *     Runnable::run} searches them on the caller's
   */
  public MissionWizardWidget(
      ApplicationContext context, Map<String, Object> initialValues, Executor windowSearch) {
    this.editMode = initialValues != null;
    backdrop = new ModalBackdrop();

    root = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    root.setPreferredSize(new Vector3f(WINDOW_WIDTH, WINDOW_HEIGHT, 0));
    root.setBackground(FormStyles.shellBg());
    root.getInsetsComponent().setInsets(new Insets3f(0, 0, 0, 0));
    root.setBorder(null);
    GuiComponent bg = root.getBackground();
    if (bg instanceof TbtQuadBackgroundComponent quad) {
      quad.setMargin(0f, 0f);
    } else if (bg instanceof QuadBackgroundComponent quad) {
      quad.setMargin(0f, 0f);
    }
    placement = new ModalPlacement(root, WindowHeader.HEIGHT);

    WindowHeader header =
        new WindowHeader(
            editMode ? "EDIT MISSION" : "NEW MISSION", WINDOW_WIDTH, () -> onClose.run());
    header.addHelp(() -> onHelp.run());
    root.addChild(header.getNode());

    Container stepBand = root.addChild(new Container(new BoxLayout(Axis.Y, FillMode.None)));
    stepBand.setBackground(null);
    stepBand.setPreferredSize(new Vector3f(WINDOW_WIDTH, STEP_BAND_HEIGHT, 0));
    stepBand.setInsetsComponent(
        new InsetsComponent(
            new Insets3f(STEP_BAND_PAD_Y, STEP_BAND_PAD_X, STEP_BAND_PAD_Y, STEP_BAND_PAD_X)));
    stepper = new WizardStepper(WINDOW_WIDTH - 2 * STEP_BAND_PAD_X);
    stepBand.addChild(stepper.getNode());

    // Content pane
    content = root.addChild(new Container(new BoxLayout(Axis.Y, FillMode.None)));
    content.setBackground(null);
    content.setPreferredSize(new Vector3f(WINDOW_WIDTH, FormStyles.CONTENT_HEIGHT, 0));
    content.setInsetsComponent(new InsetsComponent(new Insets3f(28, 32, 16, 32)));

    // Footer strip
    footer = new WizardFooter(WINDOW_WIDTH);
    root.addChild(footer.getNode());

    MissionContext missionContext = context.missionContext();
    stepLaunchSite = new StepLaunchSite();
    stepPanels.put(MissionWizardStep.SITE, stepLaunchSite.getNode());
    // The latitude and the pad are read live, not captured: the coordinate fields stay editable
    // after a cosmodrome is picked, and the inclination bounds as well as the launch window have to
    // follow them.
    stepParameters =
        new StepParameters(
            missionContext,
            stepLaunchSite::currentLatitude,
            stepLaunchSite::currentSite,
            windowSearch);
    stepPanels.put(MissionWizardStep.PARAMETERS, stepParameters.getNode());
    stepMissionType =
        new StepMissionType(
            missionContext, initialProfile(missionContext, initialValues), editMode);
    stepPanels.put(MissionWizardStep.MISSION, stepMissionType.getNode());
    stepLauncher = new StepLauncher(missionContext);
    stepPanels.put(MissionWizardStep.LAUNCHER, stepLauncher.getNode());
    stepValues =
        Map.of(
            MissionWizardStep.MISSION, stepMissionType,
            MissionWizardStep.SITE, stepLaunchSite,
            MissionWizardStep.PARAMETERS, stepParameters,
            MissionWizardStep.LAUNCHER, stepLauncher);
    stepParameters.setProfile(stepMissionType.selectedProfile());
    stepLauncher.setProfile(stepMissionType.selectedProfile());
    stepMissionType.setOnProfileSelected(
        profile -> {
          stepParameters.setProfile(profile);
          stepLauncher.setProfile(profile);
        });

    footer.setOnCancel(() -> onCancel.run());
    footer.setOnNext(this::goNext);
    footer.setOnPrevious(this::goPrevious);
    stepper.setOnStepClicked(this::goToStep);

    if (editMode) {
      footer.setSubmitLabel("Update");
      // The mission-type step is absent from this list on purpose: its value is fixed at
      // construction (locked card), there is nothing left to prefill. The site comes first: the
      // parameters read its latitude to show the plane of a mission left on the free one.
      for (StepValues step : List.of(stepLaunchSite, stepParameters, stepLauncher)) {
        step.applyValues(initialValues);
      }
    }

    showStep(currentStep);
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

  /**
   * @return the step on display
   */
  public MissionWizardStep currentStep() {
    return currentStep;
  }

  /**
   * @return the rectangle the window covers on the screen, its backdrop left out
   */
  public ScreenRect drawnArea() {
    return HudWindowRoot.drawnArea(root);
  }

  public void update(float tpf, Camera cam) {
    if (!visible) return;
    backdrop.update(cam);
    placement.update(cam.getWidth(), cam.getHeight());
    stepParameters.update(tpf);
    stepLauncher.update();
    if (openedWith == null) {
      // Not at construction: the parameters of the mission's card are only put up, and the values
      // derived from them written, by the two updates above.
      openedWith = shown();
    }
  }

  public final void showStep(MissionWizardStep step) {
    currentStep = step;
    content.clearChildren();
    Container panel = stepPanels.get(step);
    if (panel != null) content.addChild(panel);
    stepper.setActiveStep(step);
    footer.setStep(step);
    logger.debug("Wizard: showing step {}", step);
  }

  /**
   * Leaves the step on display for the next one, or submits the form from the last one — unless a
   * field the user would leave behind cannot be used.
   */
  public void goNext() {
    if (currentStep == MissionWizardStep.LAUNCHER) {
      submit();
    } else if (!isRefused(currentStep)) {
      MissionWizardStep next = currentStep.next();
      if (next != null) showStep(next);
    }
  }

  /**
   * Hands the form over, or shows what keeps it from being used. The form of an existing mission
   * that is still as it was opened is not handed over, nor checked: the wizard is left as by its
   * Cancel button, and nothing of the mission is composed, searched or erased again.
   *
   * <p>Every step is checked, and not only when it is left, because the stepper lets the user jump
   * over it; the first refused one is where the user is taken.
   */
  private void submit() {
    if (editMode && !isModified()) {
      onCancel.run();
      return;
    }
    List<MissionWizardStep> refused =
        Arrays.stream(MissionWizardStep.values()).filter(this::isRefused).toList();
    if (!refused.isEmpty()) {
      MissionWizardStep first = refused.getFirst();
      if (first != currentStep) {
        showStep(first);
      }
      return;
    }
    Map<String, Object> values = getAllValues();
    Optional<String> refusal = compositionRefused(values);
    if (refusal.isPresent()) {
      stepLauncher.showRefusal(refusal.get());
      return;
    }
    stepLauncher.clearRefusal();
    onSubmit.accept(values);
  }

  /** Whether a step holds a value the mission cannot use; every field holding one is marked. */
  private boolean isRefused(MissionWizardStep step) {
    List<String> reasons = stepValues.get(step).validate();
    for (String reason : reasons) {
      logger.info("Wizard: value refused at step {} ({})", step, reason);
    }
    return !reasons.isEmpty();
  }

  /**
   * Builds the mission the confirmation button would create, and reports why it cannot be built.
   *
   * <p><b>Why here and not at creation.</b> Some refusals depend on the whole form: a target beyond
   * the ascent's reach needs an upper stage that holds the coast to apogee, or a payload whose kick
   * motor takes the burn over — so the target chosen at step 3 is only refutable once the vehicle
   * is picked at step 4. Left to {@code MissionCreation}, the exception lands in a log line with
   * the wizard already closed and no mission created, which is indistinguishable from the
   * application ignoring the user.
   *
   * <p>Nothing is propagated: composing resolves the catalogs, sizes the propellant analytically
   * and assembles the stages. The mission built here is thrown away — the submit path rebuilds it,
   * from the same values.
   *
   * @param values the aggregated form values
   * @return the refusal, worded by the model, or empty when the mission composes
   */
  private Optional<String> compositionRefused(Map<String, Object> values) {
    try {
      MissionComposer.compose(
          MissionFactory.specFromWizardValues(
              values, stepMissionType.selectedProfile().missionType()),
          OptimizationType.FAST);
      return Optional.empty();
    } catch (RuntimeException e) {
      String reason = e.getMessage() == null ? e.toString() : e.getMessage();
      logger.info("Wizard: mission refused at the launcher step ({})", reason);
      return Optional.of(reason);
    }
  }

  /** Aggregates values from every step. Throws if two steps publish the same key. */
  public Map<String, Object> getAllValues() {
    Map<String, Object> all = new LinkedHashMap<>();
    List<StepValues> steps = List.of(stepMissionType, stepParameters, stepLaunchSite, stepLauncher);
    for (StepValues step : steps) {
      step.getValues()
          .forEach(
              (k, v) -> {
                if (all.putIfAbsent(k, v) != null) {
                  throw new IllegalStateException("Duplicate FormField key across steps: " + k);
                }
              });
    }
    return all;
  }

  public void goPrevious() {
    MissionWizardStep previous = currentStep.previous();
    if (previous != null) showStep(previous);
  }

  public void goToStep(MissionWizardStep step) {
    // A click on the stepper leaves the keyboard where it was, unlike one on a button, and an
    // altitude is only taken once its field has lost it.
    GuiGlobals.getInstance().requestFocus(null);
    showStep(step);
  }

  /**
   * The card the wizard opens on: the one the edited mission was built from, or the mission type
   * the context currently selects when creating.
   *
   * <p>Reopening reads the profile the prefill derived from the spec — no spec component carries it
   * — and falls back on the type alone if the values carry no profile, as those of an older
   * workspace do, or name one this build does not know.
   *
   * <p>The card also decides which tab the step opens on, so the fallback has to name a card of the
   * mission's own domain: {@link MissionProfile#defaultFor} answers for every type, the lunar ones
   * included.
   */
  private static MissionProfile initialProfile(
      MissionContext missionContext, Map<String, Object> initialValues) {
    if (initialValues != null) {
      Object raw = initialValues.get(FormField.MISSION_PROFILE.key());
      if (raw != null) {
        try {
          return MissionProfile.valueOf(raw.toString());
        } catch (IllegalArgumentException ignored) {
          // Falls through to the type-based reading below.
        }
      }
    }
    return MissionProfile.defaultFor(missionContext.getSelectedMissionType());
  }

  /**
   * Whether the form shows anything else than when the wizard opened. What is compared is what the
   * form shows, not the mission it was opened on: a value it rounds is not a change, nor is one
   * changed and put back.
   */
  public boolean isModified() {
    return openedWith != null && !openedWith.equals(shown());
  }

  private Shown shown() {
    List<String> texts =
        Arrays.stream(MissionWizardStep.values())
            .flatMap(step -> stepValues.get(step).getTexts().stream())
            .toList();
    return new Shown(getAllValues(), texts);
  }

  /**
   * What the form shows: the values hold its choices and its switches, and the texts what cannot be
   * read, or is still being typed.
   */
  private record Shown(Map<String, Object> values, List<String> texts) {}

  /**
   * Sets what leaving the wizard without a result does: the Cancel button, and the confirmation
   * button of a mission that was opened and left as it was.
   *
   * @param action the handler, or {@code null} to do nothing
   */
  public void setOnCancel(Runnable action) {
    this.onCancel = action != null ? action : () -> {};
  }

  /**
   * Sets what the header's cross does. It is not the Cancel button: a cross is easy to hit by
   * accident, so it is up to the caller to ask before the form is lost.
   *
   * @param action the close handler, or {@code null} to make the cross do nothing
   */
  public void setOnClose(Runnable action) {
    this.onClose = action != null ? action : () -> {};
  }

  /**
   * Sets what the header's "?" does.
   *
   * @param action the handler, or {@code null} to do nothing
   */
  public void setOnHelp(Runnable action) {
    this.onHelp = action != null ? action : () -> {};
  }

  /**
   * Sets what the last step's confirmation button does with the aggregated values — create a
   * mission or update the one the wizard was opened on.
   *
   * @param action the submit handler, or {@code null} to ignore submissions
   */
  public void setOnSubmit(Consumer<Map<String, Object>> action) {
    this.onSubmit = action != null ? action : values -> {};
  }
}
