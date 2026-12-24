package com.smousseur.orbitlab.ui.mission.wizard.step;

import com.jme3.input.event.MouseButtonEvent;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.*;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.PayloadModel;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ToggleSwitch;
import com.smousseur.orbitlab.ui.component.ValueField;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import com.smousseur.orbitlab.ui.mission.wizard.FormNumbers;
import com.smousseur.orbitlab.ui.mission.wizard.FormValues;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import com.smousseur.orbitlab.ui.mission.wizard.StepValues;
import com.smousseur.orbitlab.ui.mission.wizard.component.NumberRule;
import com.smousseur.orbitlab.ui.mission.wizard.component.PopupList;
import com.smousseur.orbitlab.ui.mission.wizard.component.SelectableCard;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Launcher & payload wizard step. Launcher cards and the payload list are driven by the {@link
 * Launchers} and {@link Payloads} catalogs; {@code PAYLOAD_TYPE} carries the catalog id (not the
 * display name) so the mission factory can resolve it.
 *
 * <p>The payload list is narrowed to the models the selected mission type can actually fly — a GEO
 * mission delegates its apogee circularization to the payload's kick motor, so offering an inert
 * payload there would only fail later, during propagation.
 *
 * <p>This is also where the deorbit toggle lives, under the payload row: the toggle is only ever
 * offered on {@link MissionProfile#offersDeorbit()}, and the one payload-dependent refusal it can
 * still hit — a payload with no nominal load of its own, such as {@code GEO_SAT} flown in LEO,
 * which never drops the upper stage — can only be known once the payload is picked, this step,
 * last.
 */
public class StepLauncher implements StepValues {

  private static final String SUBTITLE = "// vehicle configuration";
  private static final String SUBTITLE_PROPELLED =
      SUBTITLE + " - this mission requires a payload with an apogee kick motor";

  private static final String DEORBIT_LABEL = "Deorbit at end of mission";
  private static final String DEORBIT_HELPER =
      "after the mission duration, the payload burns its disposal reserve and reenters";

  private static final NumberRule MASS =
      new NumberRule(value -> value > 0d, "expected: more than 0 kg");

  private static final float CARD_W = 264;
  private static final float CARD_H = 112f;
  private static final float LAUNCHER_ICON = 40f;
  private static final float PAYLOAD_POPUP_W = 520f;
  private static final float MASS_FIELD_W = 100f;
  private static final float ROW_GAP = 12f;
  private static final float COL_GAP = 16f;
  private static final float LABEL_FIELD_GAP = 6f;

  /** Characters per line of the refusal message, sized on the step's width at 11 px monospace. */
  private static final int REFUSAL_WRAP_COLUMNS = 96;

  private final Container root;
  private final MissionContext missionContext;
  private final List<SelectableCard> launcherCards = new ArrayList<>();
  private final Label subtitle;
  private Label refusalLabel;
  private final PopupList payloadType;
  private final ValueField massField;

  /**
   * Holds the deorbit toggle group, added to {@link #root} once: {@code BoxLayout} cannot insert a
   * child at an index, so the group could not be added here once the refusal label already follows
   * it. {@link #setProfile(MissionProfile)} attaches or detaches {@link #deorbitGroup} instead of
   * touching {@link #root} directly.
   */
  private final Container deorbitHolder;

  /** The toggle, its helper line and the gaps around them — built once in the constructor. */
  private final Container deorbitGroup;

  private final ToggleSwitch deorbit;

  private String selectedLauncher;
  private MissionType shownMissionType;
  private MissionProfile profile;

  /** Whether {@link #deorbitGroup} is currently a child of {@link #deorbitHolder}. */
  private boolean deorbitShown;

  public StepLauncher(MissionContext missionContext) {
    this.missionContext = missionContext;
    root = new Container(new BoxLayout(Axis.Y, FillMode.None));
    root.setBackground(null);
    root.setPreferredSize(new Vector3f(FormStyles.CONTENT_WIDTH, FormStyles.CONTENT_HEIGHT, 0));

    Label title = root.addChild(new Label("LAUNCHER & PAYLOAD", FormStyles.STYLE));
    title.setFont(UiKit.sora(13));
    title.setColor(FormStyles.TEXT_PRIMARY);

    root.addChild(UiKit.vSpacer(ROW_GAP));

    subtitle = root.addChild(new Label(SUBTITLE, FormStyles.STYLE));
    subtitle.setFont(UiKit.ibmPlexMono(11));
    subtitle.setColor(FormStyles.TEXT_SECONDARY);

    root.addChild(UiKit.vSpacer(ROW_GAP));

    Container vRow = root.addChild(new Container(new BoxLayout(Axis.X, FillMode.None)));
    vRow.setBackground(null);

    List<LauncherModel> launchers = Launchers.all();
    selectedLauncher = launchers.getFirst().id();
    for (int i = 0; i < launchers.size(); i++) {
      LauncherModel launcher = launchers.get(i);
      SelectableCard card =
          new SelectableCard(
              CARD_W,
              CARD_H,
              launcher.displayName().toUpperCase(Locale.ROOT),
              String.format(
                  Locale.ROOT, "Lift-off thrust: %.1f MN", launcher.liftOffThrust() / 1e6),
              String.format(
                  Locale.ROOT, "Isp S2: %.0fs", launcher.stages().getLast().propulsion().isp()),
              null,
              i == 0 ? SelectableCard.State.SELECTED : SelectableCard.State.IDLE,
              iconFor(launcher.id()),
              LAUNCHER_ICON,
              SelectableCard.Variant.LAUNCHER);
      launcherCards.add(card);
      if (i > 0) {
        vRow.addChild(UiKit.hSpacer(COL_GAP));
      }
      vRow.addChild(card.getNode());

      // Mutual exclusion: clicking one card deselects the others.
      MouseEventControl.addListenersToSpatial(
          card.getNode(),
          new DefaultMouseListener() {
            @Override
            public void click(MouseButtonEvent e, Spatial t, Spatial c) {
              for (SelectableCard other : launcherCards) {
                if (other != card) {
                  other.applyState(SelectableCard.State.IDLE);
                }
              }
              selectedLauncher = launcher.id();
              // A refusal named this vehicle; picking another one is the user answering it.
              clearRefusal();
            }
          });
    }
    float vRowTrailing =
        FormStyles.CONTENT_WIDTH - launchers.size() * CARD_W - (launchers.size() - 1) * COL_GAP;
    if (vRowTrailing > 0) {
      vRow.addChild(UiKit.hSpacer(vRowTrailing));
    }

    root.addChild(UiKit.vSpacer(3 * ROW_GAP));

    Container payloadRow = new Container(new BoxLayout(Axis.X, FillMode.None));
    payloadRow.setBackground(null);

    root.addChild(UiKit.fieldLabelRow("PAYLOAD", "lbl-box"));
    root.addChild(UiKit.vSpacer(ROW_GAP));
    List<PayloadModel> payloads = eligiblePayloads(missionContext.getSelectedMissionType());
    payloadType =
        new PopupList(
            PAYLOAD_POPUP_W,
            payloads.stream().map(PayloadModel::displayName).toList(),
            payloads.getFirst().displayName());

    payloadRow.addChild(payloadType.getNode());

    payloadRow.addChild(UiKit.hSpacer(COL_GAP));
    massField = new ValueField(MASS_FIELD_W, "kg", "");
    massField.setText(defaultMassText(payloads.getFirst()));
    payloadRow.addChild(massField.getNode());
    payloadType.setOnSelect(
        selectedName -> {
          findByDisplayName(selectedName)
              .ifPresent(payload -> massField.setText(defaultMassText(payload)));
          // Same reasoning as the launcher cards: a kick motor is one of the two ways out.
          clearRefusal();
        });

    root.addChild(payloadRow);

    deorbitHolder = new Container(new BoxLayout(Axis.Y, FillMode.None));
    deorbitHolder.setBackground(null);
    root.addChild(deorbitHolder);

    // Either direction answers whatever refusal is showing, exactly as picking another launcher or
    // payload does.
    deorbit = new ToggleSwitch(DEORBIT_LABEL, ToggleSwitch.TRACK_HEIGHT, on -> clearRefusal());

    deorbitGroup = new Container(new BoxLayout(Axis.Y, FillMode.None));
    deorbitGroup.setBackground(null);
    deorbitGroup.addChild(UiKit.vSpacer(LABEL_FIELD_GAP));
    deorbitGroup.addChild(deorbit.getNode());
    deorbitGroup.addChild(UiKit.vSpacer(LABEL_FIELD_GAP));
    Label deorbitHelper = deorbitGroup.addChild(new Label(DEORBIT_HELPER, FormStyles.STYLE));
    deorbitHelper.setFont(UiKit.ibmPlexMono(11));
    deorbitHelper.setColor(FormStyles.TEXT_LO);

    root.addChild(UiKit.vSpacer(ROW_GAP));
    refusalLabel = root.addChild(new Label("", FormStyles.STYLE));
    refusalLabel.setFont(UiKit.ibmPlexMono(11));
    refusalLabel.setColor(FormStyles.DANGER);

    applyMissionType(missionContext.getSelectedMissionType());
  }

  /**
   * Shows why the mission cannot be composed, on the step where the answer is.
   *
   * <p>A target beyond the ascent's reach — a MEO — is only refutable once the vehicle is known,
   * and the vehicle is picked here, last. The message comes from {@code MissionComposer} unchanged:
   * it names the stage, the coast the transfer needs and the coast the stage declares, so the way
   * out ("fly Ariane 62, or a payload with a kick motor") is in the refusal itself. Left to a log
   * line, it would show the user a wizard that closes on no mission at all.
   *
   * @param message the refusal, as the model worded it
   */
  public void showRefusal(String message) {
    refusalLabel.setText(wrap(message, REFUSAL_WRAP_COLUMNS));
  }

  /** Clears any refusal on display; harmless when there is none. */
  public void clearRefusal() {
    if (!refusalLabel.getText().isEmpty()) {
      refusalLabel.setText("");
    }
  }

  /**
   * Breaks a message onto lines short enough for the step's width. Lemur's labels do not wrap, and
   * this one carries a full sentence rather than a field helper.
   */
  private static String wrap(String message, int columns) {
    StringBuilder wrapped = new StringBuilder();
    int lineLength = 0;
    for (String word : message.split(" ")) {
      if (lineLength > 0 && lineLength + 1 + word.length() > columns) {
        wrapped.append('\n');
        lineLength = 0;
      } else if (lineLength > 0) {
        wrapped.append(' ');
        lineLength++;
      }
      wrapped.append(word);
      lineLength += word.length();
    }
    return wrapped.toString();
  }

  public Container getNode() {
    return root;
  }

  /** Keeps the payload list in step with the mission type picked on the first wizard step. */
  public void update() {
    applyMissionType(missionContext.getSelectedMissionType());
  }

  /**
   * Sets the mission profile the first wizard step currently has selected, called once when the
   * wizard is built, then again on every profile change. Attaches or detaches the deorbit toggle
   * group — built once, in the constructor — to {@link #deorbitHolder}: shown only when {@link
   * MissionProfile#offersDeorbit()} allows it for this profile, hidden otherwise. The group itself,
   * and everything the user has clicked in it, is never rebuilt.
   *
   * <p>The {@link #deorbit} flag itself is untouched by a profile switch, so a LEO mission left
   * checked and switched to MEO and back is still checked — only {@link #getValues()} decides
   * whether that state is published, from the current profile.
   *
   * @param profile the profile selected on the first step, or {@code null} before one is known
   */
  public void setProfile(MissionProfile profile) {
    this.profile = profile;
    boolean shown = profile != null && profile.offersDeorbit();
    if (shown == deorbitShown) {
      return;
    }
    deorbitHolder.clearChildren();
    if (shown) {
      deorbitHolder.addChild(deorbitGroup);
    }
    deorbitShown = shown;
  }

  /**
   * Narrows the payload list to the models the given mission type can fly, keeping the current
   * selection when it survives the filter so a round trip through the stepper does not silently
   * discard the user's payload and the mass they typed.
   */
  private void applyMissionType(MissionType type) {
    if (type == shownMissionType) {
      return;
    }
    List<PayloadModel> eligible = eligiblePayloads(type);
    String current = payloadType.getSelectedValue();
    PayloadModel selection =
        eligible.stream()
            .filter(payload -> payload.displayName().equals(current))
            .findFirst()
            .orElse(null);
    if (selection == null) {
      // The selected payload cannot fly this mission type. The mass on screen belonged to it, so it
      // goes back to the default of the payload taking its place.
      selection = eligible.getFirst();
      massField.setText(defaultMassText(selection));
    }
    payloadType.setOptions(
        eligible.stream().map(PayloadModel::displayName).toList(), selection.displayName());
    subtitle.setText(type.requiresPayloadPropulsion() ? SUBTITLE_PROPELLED : SUBTITLE);
    shownMissionType = type;
  }

  private static List<PayloadModel> eligiblePayloads(MissionType type) {
    List<PayloadModel> eligible = Payloads.forMissionType(type);
    if (eligible.isEmpty()) {
      throw new OrbitlabException("No payload in the catalog can fly a " + type + " mission");
    }
    return eligible;
  }

  @Override
  public List<String> validate() {
    return MASS.check(massField).stream().toList();
  }

  @Override
  public List<String> getTexts() {
    return List.of(massField.getText());
  }

  @Override
  public Map<String, Object> getValues() {
    MissionType type = missionContext.getSelectedMissionType();
    String payloadId =
        findByDisplayName(payloadType.getSelectedValue())
            .map(PayloadModel::id)
            .orElseGet(() -> eligiblePayloads(type).getFirst().id());
    Map<String, Object> values = new HashMap<>();
    values.put(FormField.LAUNCHER_TYPE.key(), selectedLauncher);
    values.put(FormField.PAYLOAD_TYPE.key(), payloadId);
    values.put(FormField.PAYLOAD_MASS.key(), NumberRule.number(massField.getText()).orElse(0d));
    if (publishesDeorbit(profile, deorbit.isOn())) {
      values.put(FormField.DEORBIT.key(), Boolean.TRUE);
    }
    return values;
  }

  /**
   * Whether {@link #getValues()} should publish {@link FormField#DEORBIT}. Absence means no
   * deorbit, so this is {@code false} — never a published {@code FALSE} — whenever the toggle is
   * off, the profile does not offer it, or none is known yet: a LEO mission left unchecked, and one
   * switched away from a profile that offered the toggle, must look identical to an old workspace
   * that never had the key at all.
   *
   * <p>Package-private and static so it is verifiable without the Lemur widgets {@link
   * #getValues()} otherwise depends on.
   *
   * @param profile the profile currently selected, or {@code null} before one is known
   * @param on whether the toggle is currently checked
   * @return {@code true} when the key should be published as {@link Boolean#TRUE}
   */
  static boolean publishesDeorbit(MissionProfile profile, boolean on) {
    return on && profile != null && profile.offersDeorbit();
  }

  @Override
  public void applyValues(Map<String, Object> values) {
    String launcherId = FormValues.string(values, FormField.LAUNCHER_TYPE);
    if (launcherId != null) {
      selectLauncher(launcherId);
    }
    String payloadId = FormValues.string(values, FormField.PAYLOAD_TYPE);
    if (payloadId != null) {
      // Looked up in the narrowed list, not the whole catalog: a payload absent from it is one this
      // mission type cannot fly, and the eligible default already on screen is the better offer.
      eligiblePayloads(missionContext.getSelectedMissionType()).stream()
          .filter(payload -> payload.id().equals(payloadId))
          .findFirst()
          .ifPresent(payload -> payloadType.setSelectedValue(payload.displayName()));
    }
    double payloadMass = FormValues.number(values, FormField.PAYLOAD_MASS, 0d);
    if (payloadMass > 0) {
      massField.setText(FormNumbers.text(payloadMass));
    }
    deorbit.setOn(FormValues.flag(values, FormField.DEORBIT));
  }

  /** Moves the card selection to the given launcher, ignoring an id the catalog does not offer. */
  private void selectLauncher(String launcherId) {
    List<LauncherModel> launchers = Launchers.all();
    if (launchers.stream().noneMatch(launcher -> launcher.id().equals(launcherId))) {
      return;
    }
    selectedLauncher = launcherId;
    for (int i = 0; i < launchers.size() && i < launcherCards.size(); i++) {
      boolean selected = launchers.get(i).id().equals(launcherId);
      launcherCards
          .get(i)
          .applyState(selected ? SelectableCard.State.SELECTED : SelectableCard.State.IDLE);
    }
  }

  private static java.util.Optional<PayloadModel> findByDisplayName(String displayName) {
    return Payloads.all().stream()
        .filter(payload -> payload.displayName().equals(displayName))
        .findFirst();
  }

  private static String defaultMassText(PayloadModel payload) {
    return String.valueOf((long) payload.defaultDryMass());
  }

  private static String iconFor(String launcherId) {
    String icon = "interface/wizard/icon-launcher-falcon.png";
    if ("ARIANE_5_ECA".equals(launcherId)) {
      icon = "interface/wizard/icon-launcher-ariane.png";
    }
    return icon;
  }
}
