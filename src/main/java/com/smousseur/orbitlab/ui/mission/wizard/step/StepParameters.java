package com.smousseur.orbitlab.ui.mission.wizard.step;

import static com.smousseur.orbitlab.ui.UiKit.fieldLabelRow;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.*;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.event.*;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.mission.MissionHorizon;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.window.LaunchWindow;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.Tooltip;
import com.smousseur.orbitlab.ui.component.ValueField;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import com.smousseur.orbitlab.ui.mission.wizard.FormNumbers;
import com.smousseur.orbitlab.ui.mission.wizard.FormValues;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import com.smousseur.orbitlab.ui.mission.wizard.SiteCoordinates;
import com.smousseur.orbitlab.ui.mission.wizard.StepValues;
import com.smousseur.orbitlab.ui.mission.wizard.component.AutoField;
import com.smousseur.orbitlab.ui.mission.wizard.component.NumberRule;
import com.smousseur.orbitlab.ui.mission.wizard.component.PopupList;
import com.smousseur.orbitlab.ui.mission.wizard.step.params.DynamicParameters;
import com.smousseur.orbitlab.ui.mission.wizard.step.params.EarthOrbitDynamicParameters;
import com.smousseur.orbitlab.ui.mission.wizard.step.params.GEODynamicParameters;
import com.smousseur.orbitlab.ui.mission.wizard.step.params.LunarDynamicParameters;
import com.smousseur.orbitlab.ui.mission.wizard.step.params.LunarOrbitDynamicParameters;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningInputs;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningModel;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningState;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

public class StepParameters implements StepValues {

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

  /**
   * The launch window list, box and choices alike: a line {@code (o) 19 Dec 11:40 UTC} is 140 px of
   * IBM Plex Mono 11, plus 8 px of inside on either side. Box and date field stand in the 380 px of
   * the date column.
   */
  private static final float WINDOW_LIST_W = 160f;

  private static final String WINDOW_LIST_LABEL = "Later";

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

  private static final PlanningState NO_WINDOW_WAITED_FOR = new PlanningState.Idle();

  private final Container root;

  private final MissionContext missionContext;

  /** The pad the window is planned from, read live for the same reason the latitude is. */
  private final Supplier<Optional<SiteCoordinates>> launchSite;

  private final Label titleLabel;

  private final ValueField missionNameField;
  private final ValueField launchDateField;

  /** Holds {@link #windowList} while there are windows to choose from, and nothing otherwise. */
  private final Container windowSlot;

  /**
   * The windows after the launch date. Choosing one writes its date into the field, and the search
   * starts again from there, which brings the chosen window back at the head of the list.
   */
  private final PopupList windowList;

  /** The windows {@link #windowList} offers, {@code null} while it is not on screen. */
  private PlanningState.Windows listedWindows;

  private final PlanningModel planning;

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
   * @param applicationContext the application context
   * @param launchLatitudeDeg the live launch latitude, for the inclination field's bounds
   * @param launchSite the live pad coordinates, for the launch window — empty while any of the
   *     three fields is unreadable, which is what keeps a window from being computed on a
   *     substituted zero
   * @param windowSearch where the launch windows are searched, off the render thread; {@code
   *     Runnable::run} searches them on the caller's
   */
  public StepParameters(
      ApplicationContext applicationContext,
      DoubleSupplier launchLatitudeDeg,
      Supplier<Optional<SiteCoordinates>> launchSite,
      Executor windowSearch) {
    this.missionContext = applicationContext.missionContext();
    this.launchSite = launchSite;
    this.planning = new PlanningModel(windowSearch);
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
    dynamicParametersMap.put(
        MissionProfile.GEO, new GEODynamicParameters(MissionProfile.GEO.altitudes()));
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
    launchDateField.setText(TimeConverter.formatDate(applicationContext.clock().now()));

    windowList = new PopupList(WINDOW_LIST_W, List.of(), WINDOW_LIST_LABEL);
    windowList.fixLabel(WINDOW_LIST_LABEL);
    windowList.setOnSelect(this::chooseWindow);
    windowSlot = new Container(new BoxLayout(Axis.X, FillMode.None));
    windowSlot.setBackground(null);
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
    updateDynamicParameters(0);
    updateHorizon();
    updateLaunchWindow();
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
    return root;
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
    raanField.setText(raan == null ? "" : written(raan));
    raanField.accept();
  }

  /** A value of the form as its field shows it: a number in full, a text as it was typed. */
  private static String written(Object raw) {
    return raw instanceof Number number
        ? FormNumbers.text(number.doubleValue())
        : raw.toString().trim();
  }

  /**
   * Restores the duration field from previously published values. The key's absence is meaningful —
   * it means the mission was left on the derived default — so it puts the field back on auto rather
   * than leaving whatever the previous edit had shown.
   */
  private void applyHorizon(Map<String, Object> values) {
    Object raw = values.get(FormField.MISSION_HORIZON_DAYS.key());
    boolean derived = raw == null || raw.toString().isBlank();
    autoHorizon.restore(derived ? null : written(raw));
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
    // After the panel swap, so the derived duration and the window are read off the parameters now
    // on screen.
    updateHorizon();
    updateLaunchWindow();
  }

  /**
   * Writes below the launch date when the mission leaves, and offers the windows after it beside
   * the date — or, while no window can be offered, says why below the date and offers nothing.
   */
  private void updateLaunchWindow() {
    PlanningState state = windowState();
    launchDateField.setHelp(LaunchDateHelp.sentence(state, !hasTargetNode()));
    updateWindowList(state instanceof PlanningState.Windows windows ? windows : null);
  }

  /**
   * What the search says about the date on display.
   *
   * <p><b>No search for a mission that waits for no window</b>: a GEO mission never waits, its date
   * being free at every instant, and an Earth orbit without a readable node has no plane to meet —
   * an unreadable node is refused red on its own field. <b>Nor for a date the field would
   * refuse</b>: the line below it gives the field's own reason, the one Next paints red, rather
   * than a search's.
   */
  private PlanningState windowState() {
    if (!waitsForWindow()) {
      return NO_WINDOW_WAITED_FOR;
    }
    String date = launchDateField.getText();
    Optional<String> refusal = LaunchDateHelp.refusal(date);
    if (refusal.isPresent()) {
      return new PlanningState.Unavailable(refusal.get());
    }
    planning.refresh(currentWindowInputs(), TimeConverter.parseUtcDate(date).orElseThrow());
    return planning.state();
  }

  /**
   * Puts the list up with the windows found, or takes it down. Rebuilt only when the windows
   * change: the model hands the same answer back on every frame until a new one is found.
   */
  private void updateWindowList(PlanningState.Windows windows) {
    if (windows == listedWindows) {
      return;
    }
    if (windows == null) {
      windowSlot.clearChildren();
    } else {
      List<String> entries = new ArrayList<>();
      for (LaunchWindow window : windows.windows()) {
        entries.add(LaunchDateHelp.listEntry(window, entries.isEmpty()));
      }
      windowList.setOptions(entries, entries.getFirst());
      if (listedWindows == null) {
        windowSlot.addChild(windowList.getNode());
      }
    }
    listedWindows = windows;
  }

  /**
   * Takes the window chosen in the list as the mission's launch date.
   *
   * <p>Written into the very field the user types into, and nowhere else, at its best instant to
   * the second. The field is read as a floor when the mission is created — {@code MissionCreation}
   * hands it to the scheduler, which takes the next window from it — and a date sitting on an
   * optimum resolves to itself, measured rather than assumed by {@code
   * EarthLaunchWindowPlannerTest.anOptimumTakenAsAFloorReturnsItself}. So the choice introduces no
   * meaning the field did not already have; it only puts the floor where it belongs, and the next
   * search starts from it with the chosen window first.
   *
   * @param entry the line chosen
   */
  private void chooseWindow(String entry) {
    if (listedWindows == null) {
      return;
    }
    List<LaunchWindow> windows = listedWindows.windows();
    for (int index = 0; index < windows.size(); index++) {
      if (LaunchDateHelp.listEntry(windows.get(index), index == 0).equals(entry)) {
        launchDateField.setText(TimeConverter.formatDate(windows.get(index).date()));
        launchDateField.accept();
        return;
      }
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
   * what made the wizard blame the wrong control, which is a false statement on screen.
   *
   * <p><b>The node outranks whatever else is missing.</b> Blank is the quiet common case and must
   * stay quiet even when the pad is mid-keystroke, and unreadable is refused on its own field. The
   * step only searches once the node reads, see {@link #windowState()}; the node's two gaps are
   * still told apart here, because {@link #parsedRaanDeg()} declines a blank entry and an
   * unreadable one alike and the inputs would otherwise be wrong about which one they got.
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
      planning.forget();
    }
    dynamicParameters.update(tpf);
  }
}
