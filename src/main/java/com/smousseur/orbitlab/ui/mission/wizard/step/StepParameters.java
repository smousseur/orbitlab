package com.smousseur.orbitlab.ui.mission.wizard.step;

import static com.smousseur.orbitlab.ui.UiKit.fieldLabelRow;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.*;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.event.*;
import com.smousseur.orbitlab.app.OrekitTime;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.mission.MissionHorizon;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.component.Tooltip;
import com.smousseur.orbitlab.ui.component.ValueField;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import com.smousseur.orbitlab.ui.mission.wizard.FormValues;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import com.smousseur.orbitlab.ui.mission.wizard.SiteCoordinates;
import com.smousseur.orbitlab.ui.mission.wizard.StepValues;
import com.smousseur.orbitlab.ui.mission.wizard.component.AutoField;
import com.smousseur.orbitlab.ui.mission.wizard.component.NumberRule;
import com.smousseur.orbitlab.ui.mission.wizard.step.params.DynamicParameters;
import com.smousseur.orbitlab.ui.mission.wizard.step.params.EarthOrbitDynamicParameters;
import com.smousseur.orbitlab.ui.mission.wizard.step.params.GEODynamicParameters;
import com.smousseur.orbitlab.ui.mission.wizard.step.params.LunarDynamicParameters;
import com.smousseur.orbitlab.ui.mission.wizard.step.params.LunarOrbitDynamicParameters;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningInputs;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningPage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import org.orekit.time.AbsoluteDate;

public class StepParameters implements StepValues {

  /**
   * Width of a slider row, its field included. Public because the planning page's timeline sets its
   * track to it: the axis lines up with the sliders of the main page, so widening the one cannot
   * silently unalign the other.
   */
  public static final float FIELD_W = 752f;

  public static final float ROW_GAP = 16f;
  public static final float LABEL_FIELD_GAP = 6f;
  public static final float LABEL_ICON_SIZE = 14f;

  private static final float HORIZON_FIELD_W = 80f;

  /** Room for the 19 characters of {@code yyyy-MM-dd HH:mm:ss}, and air. */
  private static final float DATE_FIELD_W = 160f;

  /**
   * Width of the launch-date column, wider than anything that stands in it. Left to its widest
   * child, the duration beside it would move each time the line below the date changes.
   *
   * <p>Public because an Earth panel gives its inclination column the same width, which is what
   * stands the target plane under the mission duration.
   */
  public static final float DATE_COLUMN_W = 380f;

  /** Gap between the launch-date and mission-duration columns, and between their Earth twins. */
  public static final float COLUMN_GAP = 24f;

  private static final float WINDOW_BTN_W = 140f;

  private static final float RAAN_FIELD_W = 80f;

  private static final String RAAN_LABEL = "TARGET PLANE (RAAN)";
  private static final String RAAN_HELP = "optional - empty: leaves at the launch date";
  private static final String RAAN_REFUSAL = "expected: a number of degrees";
  private static final String RAAN_TOOLTIP = "Right ascension of the ascending node";
  private static final String RAAN_TOOLTIP_DETAIL =
      "fill it to launch into the plane of a satellite or a station";

  /** Shortest mission the horizon field accepts: one minute, expressed in days. */
  private static final double HORIZON_MIN_DAYS = 1.0 / 1440.0;

  /** Longest mission the horizon field accepts — the cap the model enforces anyway. */
  private static final double HORIZON_MAX_DAYS =
      MissionHorizon.MAX_COAST_SECONDS / MissionHorizon.SECONDS_PER_DAY;

  private static final NumberRule HORIZON_RULE =
      new NumberRule(
          days -> days >= HORIZON_MIN_DAYS && days <= HORIZON_MAX_DAYS,
          "expected: 1 minute to " + (long) HORIZON_MAX_DAYS + " days");

  private static final String HORIZON_MANUAL_HELP = "total duration since takeoff";

  /** Which of the step's two pages is mounted. */
  private enum Page {
    FIELDS,
    PLANNING
  }

  private final Container root;
  private final Container pageHost;
  private Page page = Page.FIELDS;

  private final MissionContext missionContext;

  /** The pad the window is planned from, read live for the same reason the latitude is. */
  private final Supplier<Optional<SiteCoordinates>> launchSite;

  private final Label titleLabel;

  private final ValueField missionNameField;
  private final ValueField launchDateField;

  /** Holds {@link #windowButton} on the cards that have a launch window, and nothing on GEO. */
  private final Container windowSlot;

  private final ActionButton windowButton;

  /**
   * The target node, one field for the four Earth cards. Owned here rather than by a panel so a
   * node typed on one card is still there on the next; {@link #raanColumn} is lent to the panel on
   * screen.
   */
  private final ValueField raanField;

  /** The node's label and field, standing in the target-node slot of the Earth panel on screen. */
  private final Container raanColumn;

  private final ValueField horizonField;

  /**
   * Whether the duration is the derived one. While it is, {@link #getValues()} omits the key
   * entirely, which is what makes the wizard's auto mode survive a round-trip through the raw value
   * map without a flag of its own.
   */
  private final AutoField autoHorizon;

  /**
   * What the window of the date on display was searched for, when that date is an opportunity the
   * user picked, and {@code null} otherwise. Once the form asks for something else, the date is no
   * longer the best instant of anything.
   */
  private PlanningInputs chosenWindowInputs;

  private final PlanningPage planningPage = new PlanningPage();

  private DynamicParameters dynamicParameters;
  private final Map<MissionProfile, DynamicParameters> dynamicParametersMap =
      new EnumMap<>(MissionProfile.class);
  private final Container dynamicParametersContainer;
  private MissionProfile shownProfile;

  /**
   * The card the user picked. Held here rather than in {@code MissionContext}: the profile is a
   * wizard concept, and the mission context belongs to the simulation layer. The mission
   * <em>type</em> still goes through the context — it is what narrows the launcher step's payload
   * list and what {@code MissionFactory} composes from — but the launcher step also receives the
   * profile itself directly, for its deorbit toggle.
   */
  private MissionProfile selectedProfile = MissionProfile.LEO;

  /**
   * The text this step last wrote into the name field, or {@code null} once the field holds
   * something the step did not write. A default is only ever replaced by another default: switching
   * cards renames {@code LEO-001} into {@code SSO-001}, but leaves a name the user typed — or the
   * one a reopened mission was prefilled with — exactly as it is.
   */
  private String generatedName;

  /**
   * Builds the parameters step.
   *
   * @param missionContext the context carrying the selected mission type
   * @param launchLatitudeDeg the live launch latitude, for the inclination field's bounds
   * @param launchSite the live pad coordinates, for the launch window — empty while any of the
   *     three fields is unreadable, which is what keeps a window from being computed on a
   *     substituted zero
   */
  public StepParameters(
      MissionContext missionContext,
      DoubleSupplier launchLatitudeDeg,
      Supplier<Optional<SiteCoordinates>> launchSite) {
    this.missionContext = missionContext;
    this.launchSite = launchSite;
    root = new Container(new BoxLayout(Axis.Y, FillMode.None));
    root.setBackground(new QuadBackgroundComponent(new ColorRGBA(0, 0, 0, 0)));
    root.setPreferredSize(new Vector3f(FormStyles.CONTENT_WIDTH, FormStyles.CONTENT_HEIGHT, 0));

    titleLabel = new Label("PARAMETERS " + selectedProfile.title(), FormStyles.STYLE);
    Label title = root.addChild(titleLabel);
    title.setFont(UiKit.sora(13));
    title.setColor(FormStyles.TEXT_PRIMARY);

    root.addChild(UiKit.vSpacer(6));

    Label subtitle = root.addChild(new Label("// target orbit configuration", FormStyles.STYLE));
    subtitle.setFont(UiKit.ibmPlexMono(11));
    subtitle.setColor(FormStyles.TEXT_SECONDARY);

    root.addChild(UiKit.vSpacer(ROW_GAP));

    // --- Mission Name ---
    root.addChild(fieldLabelRow("MISSION NAME", "lbl-edit", LABEL_ICON_SIZE, LABEL_FIELD_GAP));
    root.addChild(UiKit.vSpacer(LABEL_FIELD_GAP));
    generatedName = defaultMissionName(selectedProfile);
    missionNameField = new ValueField(FormStyles.CONTENT_WIDTH, null, null);
    missionNameField.setText(generatedName);
    root.addChild(missionNameField.getNode());

    root.addChild(UiKit.vSpacer(ROW_GAP));

    // --- Dynamic parameters, one panel per card ---
    for (MissionProfile profile : MissionProfile.earthOrbitProfiles()) {
      dynamicParametersMap.put(
          profile, new EarthOrbitDynamicParameters(profile, launchLatitudeDeg));
    }
    dynamicParametersMap.put(MissionProfile.GEO, new GEODynamicParameters(200, 2000));
    dynamicParametersMap.put(
        MissionProfile.LUNAR, new LunarDynamicParameters(MissionProfile.LUNAR.altitudes()));
    dynamicParametersMap.put(
        MissionProfile.LUNAR_ORBIT,
        new LunarOrbitDynamicParameters(MissionProfile.LUNAR_ORBIT.altitudes()));
    dynamicParameters = dynamicParametersMap.get(selectedProfile);
    dynamicParametersContainer = new Container(new BoxLayout(Axis.Y, FillMode.None));
    dynamicParametersContainer.setBackground(null);
    root.addChild(dynamicParametersContainer);

    raanField = new ValueField(RAAN_FIELD_W, "deg", RAAN_HELP);
    raanColumn = new Container(new BoxLayout(Axis.Y, FillMode.None));
    raanColumn.setBackground(null);
    Container raanLabel = fieldLabelRow(RAAN_LABEL, "lbl-globe", LABEL_ICON_SIZE, LABEL_FIELD_GAP);
    Tooltip.on(raanLabel, raanLabel, RAAN_TOOLTIP, RAAN_TOOLTIP_DETAIL);
    raanColumn.addChild(raanLabel);
    raanColumn.addChild(UiKit.vSpacer(LABEL_FIELD_GAP));
    raanColumn.addChild(raanField.getNode());

    // Two columns rather than two stacked blocks: the root is pinned to FormStyles.CONTENT_HEIGHT
    // and nothing clips, so what overflows lands on the footer.
    launchDateField = new ValueField(DATE_FIELD_W, "UTC", "");
    launchDateField.setText(TimeConverter.formatDate(OrekitTime.utcNow()));

    windowButton =
        new ActionButton(
            "Launch window >", Look.OUTLINE, WINDOW_BTN_W, ActionButton.COMPACT_HEIGHT);
    windowButton.setFont(UiKit.sora(12));
    windowButton.addClickCommands(source -> showPage(Page.PLANNING));
    windowSlot = new Container(new BoxLayout(Axis.X, FillMode.None));
    windowSlot.setBackground(null);
    windowSlot.addChild(windowButton);
    launchDateField.addBeside(windowSlot);

    horizonField = new ValueField(HORIZON_FIELD_W, "days", "");
    autoHorizon =
        new AutoField(horizonField, () -> formatDays(dynamicParameters.defaultHorizonDays()));

    Container columns = new Container(new BoxLayout(Axis.X, FillMode.None));
    columns.setBackground(null);
    Container dateColumn = fieldColumn("LAUNCH DATE", launchDateField);
    dateColumn.setPreferredSize(new Vector3f(DATE_COLUMN_W, dateColumn.getPreferredSize().y, 0));
    columns.addChild(dateColumn);
    columns.addChild(UiKit.hSpacer(COLUMN_GAP));
    columns.addChild(fieldColumn("MISSION DURATION", horizonField));
    root.addChild(columns);

    for (DynamicParameters params : dynamicParametersMap.values()) {
      CursorEventControl.addListenersToSpatial(
          params.getContainer(),
          new DefaultCursorListener() {
            @Override
            public void cursorButtonEvent(
                CursorButtonEvent event, Spatial target, Spatial capture) {
              if (event.getButtonIndex() == 0 && event.isPressed()) {
                Spatial currentFocus = GuiGlobals.getInstance().getFocusManagerState().getFocus();
                if (currentFocus != null && !target.equals(currentFocus)) {
                  if (!(target instanceof TextField)) {
                    GuiGlobals.getInstance().requestFocus(null);
                  }
                }
              }
            }
          });
    }
    pageHost = new Container(new BoxLayout(Axis.Y, FillMode.None));
    pageHost.setBackground(null);
    pageHost.setPreferredSize(new Vector3f(FormStyles.CONTENT_WIDTH, FormStyles.CONTENT_HEIGHT, 0));
    pageHost.addChild(root);
    planningPage.setOnBack(() -> showPage(Page.FIELDS));
    planningPage.setOnDateChosen(this::applyPlannedDate);

    updateDynamicParameters(0);
    updateHorizon();
    updateLaunchDateHelp();
  }

  private static Container fieldColumn(String label, ValueField field) {
    Container column = new Container(new BoxLayout(Axis.Y, FillMode.None));
    column.setBackground(null);
    column.addChild(fieldLabelRow(label, "lbl-clock", LABEL_ICON_SIZE, LABEL_FIELD_GAP));
    column.addChild(UiKit.vSpacer(LABEL_FIELD_GAP));
    column.addChild(field.getNode());
    return column;
  }

  /**
   * Shows the way to the launch windows only when the mission waits for one. Absent rather than
   * greyed: a GEO mission never waits, its date being free at every instant, and an Earth orbit
   * without a node has no plane to meet, so the page would have nothing to show either.
   */
  private void updateWindowButton() {
    boolean shown = windowButton.getParent() != null;
    boolean wanted = waitsForWindow();
    if (wanted && !shown) {
      windowSlot.addChild(windowButton);
    } else if (!wanted && shown) {
      windowSlot.clearChildren();
    }
  }

  /**
   * Whether the card on screen has a launch window at all.
   *
   * <p>A lunar mission has a window without having a node: what it waits for is a direction its
   * parking plane must contain, not a plane whose ascending node it must meet.
   *
   * @return whether the selected profile has a window to plan
   */
  private boolean hasLaunchWindow() {
    return selectedProfile != MissionProfile.GEO;
  }

  /**
   * Whether the card on screen carries a <b>target node</b>, which the target-plane field stands
   * beside the inclination for. Narrower than {@link #hasLaunchWindow()}: only the Earth-orbit
   * cards have one.
   *
   * @return whether the selected profile carries a target node
   */
  private boolean hasTargetNode() {
    return selectedProfile.missionType() == MissionType.LEO;
  }

  /**
   * Whether the mission leaves at a launch window rather than at its date. A lunar mission always
   * does; an Earth orbit does once a target node has been given.
   */
  private boolean waitsForWindow() {
    return hasLaunchWindow() && (!hasTargetNode() || parsedRaanDeg().isPresent());
  }

  /**
   * @return the node the field holds, or empty when it is blank or unreadable — {@link
   *     #validateTargetNode()} is what refuses the unreadable case, this only declines to read it
   */
  private Optional<Double> parsedRaanDeg() {
    return RaanEntry.parse(raanField.getText());
  }

  /** Keeps the duration in step with the target orbit, and says below it where it comes from. */
  private void updateHorizon() {
    autoHorizon.update();
    horizonField.setHelp(
        autoHorizon.isAuto()
            ? derivedHelp(MissionHorizon.defaultFor(missionContext.getSelectedMissionType()))
            : HORIZON_MANUAL_HELP);
  }

  /**
   * Where a derived duration comes from, in the words of the interface rather than in those of
   * {@code MissionHorizon.describe()}, which are the log's.
   */
  private static String derivedHelp(MissionHorizon horizon) {
    return switch (horizon) {
      case MissionHorizon.Revolutions r ->
          r.count() + (r.count() > 1 ? " revolutions" : " revolution") + " of the target orbit";
      case MissionHorizon.FixedDuration ignored -> HORIZON_MANUAL_HELP;
      case MissionHorizon.TrailingCoast ignored -> HORIZON_MANUAL_HELP;
    };
  }

  private static String formatDays(double days) {
    return String.format(Locale.ROOT, "%.2f", days);
  }

  public Container getNode() {
    return pageHost;
  }

  /**
   * Mounts one of the step's two pages. The planning page is only ever mounted by a click on the
   * launch window button: a step is entered by its fields, see {@link #onStepEntered()}, and every
   * field that can be refused stands there.
   */
  private void showPage(Page target) {
    if (page == target) {
      return;
    }
    pageHost.clearChildren();
    pageHost.addChild(target == Page.FIELDS ? root : planningPage.getNode());
    page = target;
  }

  /** Called by the wizard whenever this step is shown: a step opens on its fields. */
  public void onStepEntered() {
    showPage(Page.FIELDS);
  }

  @Override
  public Map<String, Object> getValues() {
    Map<String, Object> values = new HashMap<>();
    values.put(FormField.MISSION_NAME.key(), missionNameField.getText());
    values.putAll(dynamicParameters.getDynamicValues());
    // Absent when blank, and that absence is the mission saying it waits for no plane: a default
    // here would make every mission sit through a launch window it never asked for. Published on
    // the Earth cards only, where MissionSpec.EarthOrbit has a node to carry it.
    if (hasTargetNode()) {
      parsedRaanDeg().ifPresent(raan -> values.put(FormField.TARGET_RAAN.key(), raan));
    }
    values.put(FormField.LAUNCH_DATE.key(), launchDateField.getText());
    // Published only when overridden: an absent key IS the auto state, which is what lets a mission
    // reopened in the wizard come back on auto without a second key to carry it.
    if (!autoHorizon.isAuto()) {
      values.put(FormField.MISSION_HORIZON_DAYS.key(), horizonField.getText());
    }
    return values;
  }

  @Override
  public List<String> getTexts() {
    List<String> texts =
        new ArrayList<>(
            List.of(
                missionNameField.getText(),
                launchDateField.getText(),
                horizonField.getText(),
                raanField.getText()));
    texts.addAll(dynamicParameters.getTexts());
    return texts;
  }

  @Override
  public void applyValues(Map<String, Object> values) {
    String name = FormValues.string(values, FormField.MISSION_NAME);
    if (name != null) {
      missionNameField.setText(name);
      // A prefilled name is the mission's, not a proposal: it must survive a card switch untouched.
      generatedName = null;
    }
    String launchDate = FormValues.string(values, FormField.LAUNCH_DATE);
    if (launchDate != null) {
      launchDateField.setText(launchDate);
      launchDateField.accept();
      chosenWindowInputs = null;
    }
    // Applied to the parameters of the profile carried by the values, not to the ones currently on
    // screen: the panel is swapped by update(), which has not necessarily run yet.
    DynamicParameters target = dynamicParametersMap.get(profileOf(values));
    if (target != null) {
      target.applyValues(values);
    }
    applyNode(values);
    applyHorizon(values);
  }

  /**
   * Restores the node. The key's absence means the mission waits for no plane, so the field goes
   * back to blank rather than keeping whatever the previous edit showed.
   */
  private void applyNode(Map<String, Object> values) {
    Object raan = values.get(FormField.TARGET_RAAN.key());
    raanField.setText(raan == null ? "" : raan.toString().trim());
    raanField.accept();
  }

  /**
   * Restores the duration field from previously published values. The key's absence is meaningful —
   * it means the mission was left on the derived default — so it puts the field back on auto rather
   * than leaving whatever the previous edit had shown.
   */
  private void applyHorizon(Map<String, Object> values) {
    Object raw = values.get(FormField.MISSION_HORIZON_DAYS.key());
    boolean derived = raw == null || raw.toString().isBlank();
    autoHorizon.restore(derived ? null : raw.toString().trim());
  }

  /**
   * Switches the step to the card the user picked, and tells the mission context about the type
   * behind it. Called by the wizard rather than polled, because the profile lives here and not in
   * {@code MissionContext}.
   *
   * @param profile the selected profile
   */
  public void setProfile(MissionProfile profile) {
    this.selectedProfile = profile;
    if (generatedName != null && generatedName.equals(missionNameField.getText())) {
      generatedName = defaultMissionName(profile);
      missionNameField.setText(generatedName);
    }
  }

  /**
   * The name a new mission of this profile is proposed under: {@code <PROFILE>-<NNN>}, {@code NNN}
   * being the smallest index no existing mission already answers to.
   *
   * <p>Names are only display labels — {@code MissionEntry} keys on its own id and tolerates
   * duplicates — so this scans for a free one rather than enforcing uniqueness. Filling the gap
   * left by a deleted mission is the point: proposing {@code LEO-004} after {@code LEO-002} was
   * removed would read as a mission that went missing.
   *
   * @param profile the card currently selected
   * @return the proposed name
   */
  private String defaultMissionName(MissionProfile profile) {
    Set<String> taken = new HashSet<>();
    for (MissionEntry entry : missionContext.getMissions()) {
      taken.add(entry.mission().getName());
    }
    for (int index = 1; ; index++) {
      // %03d widens past 999 on its own, and the loop ends because the roster is finite.
      String candidate = String.format("%s-%03d", profile.name(), index);
      if (!taken.contains(candidate)) {
        return candidate;
      }
    }
  }

  /**
   * Reads the profile out of the raw values, falling back on the one on screen. An old value map
   * carries no profile at all, only a type; it then resolves to GEO or to the currently selected
   * Earth-orbit card, which is the historical behaviour.
   */
  private MissionProfile profileOf(Map<String, Object> values) {
    String raw = FormValues.string(values, FormField.MISSION_PROFILE);
    if (raw != null) {
      try {
        return MissionProfile.valueOf(raw);
      } catch (IllegalArgumentException ignored) {
        // Falls through to the type-based reading below.
      }
    }
    String type = FormValues.string(values, FormField.MISSION_TYPE);
    if (MissionType.GEO.name().equals(type)) {
      return MissionProfile.GEO;
    }
    if (MissionType.LUNAR_FLYBY.name().equals(type)) {
      return MissionProfile.LUNAR;
    }
    return selectedProfile;
  }

  public void update(float tpf) {
    titleLabel.setText("PARAMETERS " + selectedProfile.title());
    updateDynamicParameters(tpf);
    updateWindowButton();
    // After the panel swap, so the derived duration is read off the parameters now on screen.
    updateHorizon();
    updateLaunchDateHelp();
    // Only while the planning page is mounted. The request carries the target semi-major axis, so
    // dragging an altitude slider on the fields page changes it every frame and would force a full
    // solve — some 250 evaluations, each an ITRF to GCRF transform — on the render thread, for a
    // page nobody is looking at. Nothing is lost by waiting: showPage(PLANNING) runs from a click
    // command, so the next update() refreshes before the page is ever drawn.
    if (page == Page.PLANNING) {
      planningPage.refresh(
          currentWindowInputs(),
          TimeConverter.parseUtcDate(launchDateField.getText()).orElse(null),
          launchDateSentence());
    }
  }

  /**
   * The window inputs, assembled from the three places that hold them: the site step, the panel on
   * screen, and this step's own target-plane field.
   *
   * <p><b>Absent as soon as one of them cannot supply its part.</b> An unreadable pad is not worth
   * a wrong answer: a window computed at latitude 0 because the user was mid-keystroke would be a
   * false answer presented as a true one.
   *
   * <p><b>And it says which part.</b> The pad and the node are the inputs this step alone knows, so
   * they are the ones it keeps: reporting an unreadable inclination as an unreadable launch site is
   * what made the planning page blame the wrong control, which is a false statement on screen.
   *
   * <p><b>The node outranks whatever else is missing.</b> Blank is the quiet common case and must
   * stay quiet even when the pad is mid-keystroke; unreadable is refused on the field in the same
   * breath, so the axis has to say so rather than announce that no plane is being waited for under
   * a field painted red. The node's two gaps are told apart here because {@link #parsedRaanDeg()}
   * declines a blank entry and an unreadable one alike.
   *
   * <p><b>The rest belongs to the panel</b>. Only the card on screen knows what its profile aims
   * at, and the two profiles that have a window aim at things with no component in common — a plane
   * with a node to meet, and a direction to contain.
   *
   * @return the request, or the reason the form cannot describe one
   */
  private PlanningInputs currentWindowInputs() {
    if (hasTargetNode()) {
      if (RaanEntry.refusal(raanField.getText()).isPresent()) {
        return PlanningInputs.missing(PlanningInputs.Gap.UNREADABLE_NODE);
      }
      if (parsedRaanDeg().isEmpty()) {
        return PlanningInputs.missing(PlanningInputs.Gap.NO_NODE);
      }
    }
    Optional<SiteCoordinates> site = launchSite.get();
    if (site.isEmpty()) {
      return PlanningInputs.missing(PlanningInputs.Gap.NO_SITE);
    }
    return dynamicParameters.windowInputs(site.get(), parsedRaanDeg().orElse(null));
  }

  /**
   * Checks the launch date and marks the field when it cannot be used, so a bad entry is caught
   * while the wizard is still open rather than swallowed at mission creation. Accepts the same
   * entries as the timeline date field.
   *
   * @return the reason the date was refused, or empty when it is usable
   */
  private Optional<String> validateLaunchDate() {
    Optional<String> refusal = LaunchDateHelp.refusal(launchDateField.getText());
    refusal.ifPresentOrElse(launchDateField::refuse, launchDateField::accept);
    return refusal;
  }

  /**
   * Takes the instant a clicked opportunity carries as the mission's launch date.
   *
   * <p>Written into the very field the user types into, and nowhere else. The field is read as a
   * floor when the mission is created — {@code MissionCreation} hands it to {@code
   * EarthLaunchWindowPlanner}, which schedules the mission at the next opening — and a date sitting
   * on an optimum resolves to itself, which is measured rather than assumed by {@code
   * EarthLaunchWindowPlannerTest.anOptimumTakenAsAFloorReturnsItself}. So the click introduces no
   * meaning the field did not already have; it only puts the floor where it belongs.
   *
   * @param date the chosen opportunity's optimal instant
   */
  private void applyPlannedDate(AbsoluteDate date) {
    launchDateField.setText(TimeConverter.formatDate(date));
    launchDateField.accept();
    chosenWindowInputs = currentWindowInputs();
  }

  private void updateLaunchDateHelp() {
    launchDateField.setHelp(launchDateSentence());
  }

  private String launchDateSentence() {
    boolean chosen =
        chosenWindowInputs != null
            && !launchDateField.isEdited()
            && chosenWindowInputs.equals(currentWindowInputs());
    return LaunchDateHelp.sentence(chosen, waitsForWindow());
  }

  /**
   * Checks the mission duration and marks the field when it cannot be used, on the same contract as
   * {@link #validateLaunchDate()}: caught while the wizard is still open rather than degraded
   * silently to the derived default at mission creation.
   *
   * <p>Always accepts an untouched field: the derived default is by construction within bounds.
   *
   * @return the reason the duration was refused, or empty when it is usable
   */
  private Optional<String> validateHorizon() {
    if (autoHorizon.isAuto()) {
      horizonField.accept();
      return Optional.empty();
    }
    return HORIZON_RULE.check(horizonField);
  }

  /**
   * Refuses a node that is not a number, on the Earth cards that carry one. Blank passes: it is how
   * the field says "no plane to wait for".
   *
   * <p>Refused rather than ignored, unlike the inclination's unreadable case, because there is no
   * value to fall back on: an inclination has a derived default, a node does not, so degrading
   * would silently turn "meet this plane" into "launch whenever".
   *
   * <p>GEO and the lunar cards have no node: their specs carry no node component, and the field is
   * not on screen there. Without this gate a node typed on another card would still be read and
   * could refuse a mission over a field that is not shown. The standing refusal is cleared rather
   * than left, on the same reasoning: a mark must not outlive the field able to show it.
   *
   * @return the reason the node was refused, or empty when it is usable or has no meaning here
   */
  private Optional<String> validateTargetNode() {
    Optional<String> refusal =
        hasTargetNode() ? RaanEntry.refusal(raanField.getText()) : Optional.empty();
    if (refusal.isPresent()) {
      raanField.refuse(RAAN_REFUSAL);
    } else {
      raanField.accept();
    }
    return refusal;
  }

  @Override
  public List<String> validate() {
    List<String> reasons = new ArrayList<>();
    validateLaunchDate().ifPresent(reasons::add);
    validateHorizon().ifPresent(reasons::add);
    dynamicParameters.validateTargetPlane().ifPresent(reasons::add);
    validateTargetNode().ifPresent(reasons::add);
    return reasons;
  }

  /**
   * Brings the fields page back after a refusal: every field that can be refused stands there. The
   * one way a refusal meets the planning page is Next pressed while that page is up, and leaving a
   * red field off screen would make the button look dead.
   */
  public void revealRefusal() {
    showPage(Page.FIELDS);
  }

  private void updateDynamicParameters(float tpf) {
    if (selectedProfile != shownProfile) {
      DynamicParameters next =
          Optional.ofNullable(dynamicParametersMap.get(selectedProfile))
              .orElseThrow(
                  () ->
                      new OrbitlabException(
                          "No dynamic parameters for mission profile " + selectedProfile));
      dynamicParameters.targetNodeSlot().ifPresent(Container::clearChildren);
      next.targetNodeSlot().ifPresent(slot -> slot.addChild(raanColumn));
      dynamicParametersContainer.clearChildren();
      dynamicParametersContainer.addChild(next.getContainer());
      dynamicParameters = next;
      shownProfile = selectedProfile;
    }
    dynamicParameters.update(tpf);
  }
}
