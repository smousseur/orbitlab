package com.smousseur.orbitlab.ui.mission.wizard.step.params;

import static com.smousseur.orbitlab.ui.UiKit.fieldLabelRow;
import static com.smousseur.orbitlab.ui.mission.wizard.step.StepParameters.*;

import com.simsilica.lemur.*;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.core.VersionedReference;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.MissionHorizon;
import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import com.smousseur.orbitlab.simulation.mission.window.problem.EarthLaunchWindowRequest;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ValueField;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import com.smousseur.orbitlab.ui.mission.wizard.FormNumbers;
import com.smousseur.orbitlab.ui.mission.wizard.FormValues;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import com.smousseur.orbitlab.ui.mission.wizard.SiteCoordinates;
import com.smousseur.orbitlab.ui.mission.wizard.component.AutoField;
import com.smousseur.orbitlab.ui.mission.wizard.component.NumberRule;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningInputs;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.DoubleSupplier;
import org.hipparchus.util.FastMath;
import org.orekit.utils.Constants;

/**
 * The parameters of any {@code MissionSpec.EarthOrbit} target — LEO, polar, sun-synchronous or MEO
 *
 * <p>One class rather than four, because the four differ only in data: the altitude band they
 * offer, whether the target is circular, and where the inclination comes from. All three are
 * carried by {@link MissionProfile}, which is what makes the profiles presets instead of types.
 *
 * <p>Replaces {@code LEODynamicParameters}, whose two altitude sliders it keeps.
 */
public class EarthOrbitDynamicParameters extends DynamicParameters {

  private static final float INCLINATION_FIELD_W = 80f;

  /** What stands below the inclination while it is derived from the launch site. */
  private static final String AUTO_HELP = "free plane of the launch site - due east";

  /** And while it is derived from the altitude. */
  private static final String DERIVED_HELP = "sun-synchronous - derived from the altitude";

  private static final String EXPECTED_DEGREES = "expected: a number of degrees";

  /** What an inclination is shown with, and more when the mission has more. */
  private static final int INCLINATION_DECIMALS = 3;

  /** The step of the last decimal a proposed inclination is written with. */
  private static final double THOUSANDTH = 0.001;

  private final MissionProfile profile;
  private final DoubleSupplier launchLatitudeDeg;

  private final double altitudeMin;
  private final double altitudeMax;

  /** The perigee slider; on a circular profile it is the one and only altitude. */
  private final Slider perigeeSlider;

  private final ValueField perigeeField;
  private final VersionedReference<Double> perigeeSliderRef;
  private boolean perigeeFieldWasTyped;

  /** Null on a circular profile, where perigee and apogee are the same value by construction. */
  private final Slider apogeeSlider;

  private final ValueField apogeeField;
  private final VersionedReference<Double> apogeeSliderRef;
  private boolean apogeeFieldWasTyped;

  private final ValueField inclinationField;

  /**
   * Whether the inclination is the one this panel proposes, on the profile that proposes one, and
   * {@code null} on the others: choosing the POLAR or MEO card <em>is</em> the intent.
   *
   * <p>While it is, {@link #getDynamicValues()} omits the key, and an absent key is what makes
   * {@code MissionFactory} rebuild the site's free plane from the latitude in double.
   */
  private final AutoField autoInclination;

  /** The second column of the inclination row, which the step fills with its target-plane field. */
  private final Container nodeSlot;

  /** The launch latitude of the last frame, which a refused inclination was refused for. */
  private double lastLatitudeDeg = Double.NaN;

  /**
   * Builds the panel of a profile.
   *
   * @param profile the target family whose bounds and inclination behaviour this panel offers
   * @param launchLatitudeDeg the <b>live</b> launch site latitude — read on every frame, not
   *     captured, because the coordinates stay editable after the cosmodrome is picked
   */
  public EarthOrbitDynamicParameters(MissionProfile profile, DoubleSupplier launchLatitudeDeg) {
    this.profile = profile;
    this.launchLatitudeDeg = launchLatitudeDeg;
    this.altitudeMin = profile.altitudes().minKm();
    this.altitudeMax = profile.altitudes().maxKm();

    double defaultKm = profile.altitudes().defaultKm();
    perigeeField = altitudeField(defaultKm);
    perigeeSlider = buildSlider(altitudeMin, altitudeMax, defaultKm);
    perigeeSliderRef = perigeeSlider.getModel().createReference();

    if (profile.isCircular()) {
      apogeeField = null;
      apogeeSlider = null;
      apogeeSliderRef = null;
    } else {
      apogeeField = altitudeField(defaultKm);
      apogeeSlider = buildSlider(altitudeMin, altitudeMax, defaultKm);
      apogeeSliderRef = apogeeSlider.getModel().createReference();
    }

    inclinationField =
        profile.inclinationMode() == MissionProfile.InclinationMode.DERIVED
            ? ValueField.readOnly(INCLINATION_FIELD_W, "deg", DERIVED_HELP)
            : new ValueField(INCLINATION_FIELD_W, "deg", "");
    autoInclination =
        profile.inclinationMode() == MissionProfile.InclinationMode.AUTO
            ? new AutoField(
                inclinationField, () -> proposedInclination(launchLatitudeDeg.getAsDouble()))
            : null;

    nodeSlot = new Container(new BoxLayout(Axis.Y, FillMode.None));
    nodeSlot.setBackground(null);
    this.container = createContainer();
    initialiseInclination();
    updateInclination();
  }

  /** Fills the inclination field with the value a profile that asks for one starts on. */
  private void initialiseInclination() {
    if (profile.inclinationMode() == MissionProfile.InclinationMode.EXPLICIT) {
      inclinationField.setText(
          FormNumbers.proposedDegrees(
              profile.initialInclinationDeg(launchLatitudeDeg.getAsDouble(), targetAltitude())));
    }
  }

  @Override
  protected final Container createContainer() {
    Container parameters = new Container(new BoxLayout(Axis.Y, FillMode.Even));
    if (profile.isCircular()) {
      parameters.addChild(
          getSliderContainer(
              "ORBIT ALTITUDE", perigeeSlider, perigeeField, altitudeMin, altitudeMax));
    } else {
      parameters.addChild(
          getSliderContainer(
              "PERIGEE ALTITUDE", perigeeSlider, perigeeField, altitudeMin, altitudeMax));
      parameters.addChild(
          getSliderContainer(
              "APOGEE ALTITUDE", apogeeSlider, apogeeField, altitudeMin, altitudeMax));
    }
    parameters.addChild(buildInclinationBlock());
    return parameters;
  }

  /**
   * The inclination and, in a second column, the slot of the target plane.
   *
   * <p>The inclination column is as wide as the launch-date column, so the target plane stands
   * under the mission duration. Its width is held by a spacer of no height rather than a preferred
   * size, which would freeze the column's height before the help below the field is first written.
   * The widest help, a refusal at Cape Canaveral, takes 53 glyphs of 7 px: 371 of the 380.
   */
  private Container buildInclinationBlock() {
    Container column = new Container(new BoxLayout(Axis.Y, FillMode.None));
    column.setBackground(null);
    column.addChild(
        fieldLabelRow("TARGET INCLINATION", "lbl-globe", LABEL_ICON_SIZE, LABEL_FIELD_GAP));
    column.addChild(UiKit.vSpacer(LABEL_FIELD_GAP));
    column.addChild(inclinationField.getNode());
    column.addChild(UiKit.hSpacer(DATE_COLUMN_W));

    Container row = new Container(new BoxLayout(Axis.X, FillMode.None));
    row.setBackground(null);
    row.addChild(column);
    row.addChild(UiKit.hSpacer(COLUMN_GAP));
    row.addChild(nodeSlot);

    Container block = new Container(new BoxLayout(Axis.Y, FillMode.None));
    block.setBackground(null);
    block.addChild(row);
    block.addChild(UiKit.vSpacer(ROW_GAP));
    return block;
  }

  @Override
  public void update(float tpf) {
    perigeeFieldWasTyped =
        updateSlider(
            perigeeSlider,
            perigeeSliderRef,
            perigeeField,
            perigeeFieldWasTyped,
            altitudeMin,
            altitudeMax);
    if (apogeeSlider != null) {
      apogeeFieldWasTyped =
          updateSlider(
              apogeeSlider,
              apogeeSliderRef,
              apogeeField,
              apogeeFieldWasTyped,
              altitudeMin,
              altitudeMax);
    }
    updateInclination();
  }

  /**
   * Keeps the inclination in step with what derives it, says below it where it comes from, and
   * marks it as soon as the launch site leaves it out of reach.
   */
  private void updateInclination() {
    double latitudeDeg = launchLatitudeDeg.getAsDouble();
    boolean siteChanged = latitudeDeg != lastLatitudeDeg;
    if (siteChanged) {
      lastLatitudeDeg = latitudeDeg;
      inclinationField.accept();
    }
    switch (profile.inclinationMode()) {
      case NONE -> {}
      case DERIVED -> refreshDerivedInclination();
      case AUTO -> {
        autoInclination.update();
        inclinationField.setHelp(autoInclination.isAuto() ? AUTO_HELP : reachableHelp());
      }
      case EXPLICIT -> inclinationField.setHelp(reachableHelp());
    }
    if (siteChanged) {
      refuseOutOfReach(latitudeDeg);
    }
  }

  /**
   * Marks an inclination the new site cannot reach, without waiting for Next: a value that was
   * reachable from the old site would otherwise turn unusable in silence.
   *
   * <p>Run after the proposal has followed the site, so an inclination still on Auto is checked at
   * its new value, which the site reaches by construction. An unreadable entry is left to Next:
   * changing the site does not change whether it reads.
   *
   * @param latitudeDeg the new launch latitude
   */
  private void refuseOutOfReach(double latitudeDeg) {
    MissionProfile.InclinationMode mode = profile.inclinationMode();
    if (mode != MissionProfile.InclinationMode.AUTO
        && mode != MissionProfile.InclinationMode.EXPLICIT) {
      return;
    }
    NumberRule.number(inclinationField.getText())
        .filter(inclination -> !reaches(latitudeDeg, inclination))
        .ifPresent(inclination -> inclinationField.refuse(unreachable(latitudeDeg)));
  }

  private static String unreachable(double latitudeDeg) {
    return "unreachable - this site reaches " + reachableBand(latitudeDeg);
  }

  /** Writes the inclination the altitude decides. */
  private void refreshDerivedInclination() {
    try {
      inclinationField.setText(
          FormNumbers.proposedDegrees(
              profile.initialInclinationDeg(launchLatitudeDeg.getAsDouble(), targetAltitude())));
    } catch (OrbitlabException e) {
      inclinationField.refuse(e.getMessage());
    }
  }

  /**
   * The inclination proposed for a launch site: the smallest one it reaches, written the way the
   * field shows it. The latitude itself would not do, since rounded down it names a plane the site
   * cannot reach, and the proposal would be refused as soon as the user made it theirs.
   *
   * @param latitudeDeg the launch site latitude in degrees
   * @return the inclination in degrees, with three decimals
   */
  static String proposedInclination(double latitudeDeg) {
    String nearest = FormNumbers.proposedDegrees(FastMath.abs(latitudeDeg));
    double inclination = Double.parseDouble(nearest);
    return reaches(latitudeDeg, inclination)
        ? nearest
        : FormNumbers.proposedDegrees(inclination + THOUSANDTH);
  }

  private static boolean reaches(double latitudeDeg, double inclinationDeg) {
    try {
      LaunchPlane.ofDegrees(inclinationDeg).requireReachableFrom(latitudeDeg);
      return true;
    } catch (OrbitlabException unreachable) {
      return false;
    }
  }

  private String reachableHelp() {
    return "reachable from this site: " + reachableBand(launchLatitudeDeg.getAsDouble());
  }

  /** The band a site reaches, each bound being a value the field accepts. */
  static String reachableBand(double latitudeDeg) {
    String lowest = proposedInclination(latitudeDeg);
    String mirrored = FormNumbers.proposedDegrees(180.0 - Double.parseDouble(lowest));
    double highest = Double.parseDouble(mirrored);
    return lowest
        + " to "
        + (reaches(latitudeDeg, highest)
            ? mirrored
            : FormNumbers.proposedDegrees(highest - THOUSANDTH))
        + " deg";
  }

  /**
   * Checks the inclination against the site: caught while the wizard is still open rather than
   * thrown at mission creation, on a background thread, with the wizard already closed.
   *
   * <p><b>The rule is not reimplemented here.</b> The check <em>is</em> {@code
   * LaunchPlane.requireReachableFrom}, so the band the user is held to is by construction the band
   * the model enforces.
   *
   * <p>The wording, on the other hand, is the wizard's. The model's message is a full sentence
   * naming the value, the latitude, the band and why the minimum is the latitude — right for a log
   * or a stack trace, and three times too wide for the line below the field. So the field shows the
   * short form and the returned reason carries the model's, which is what reaches the log.
   *
   * @return the reason the inclination was refused, or empty when it is usable
   */
  @Override
  public Optional<String> validateTargetPlane() {
    if (profile.inclinationMode() == MissionProfile.InclinationMode.NONE) {
      return Optional.empty();
    }
    double latitude = launchLatitudeDeg.getAsDouble();
    Optional<Double> inclination = NumberRule.number(inclinationField.getText());
    if (inclination.isEmpty()) {
      inclinationField.refuse(EXPECTED_DEGREES);
      return Optional.of("Target inclination is not a number: " + inclinationField.getText());
    }
    try {
      LaunchPlane.ofDegrees(inclination.get()).requireReachableFrom(latitude);
    } catch (OrbitlabException e) {
      inclinationField.refuse(unreachable(latitude));
      return Optional.of(e.getMessage());
    }
    inclinationField.accept();
    return Optional.empty();
  }

  /**
   * The target this panel describes: the plane of its inclination field, and the semi-major axis of
   * its two altitude sliders.
   *
   * <p>Empty on every state {@link #validateTargetPlane()} refuses — an unreadable entry or a plane
   * out of the site's reach — because a window planned on either would be an answer to a question
   * the user has not finished asking.
   */
  @Override
  public Optional<TargetOrbit> targetOrbit(double latitudeDeg) {
    Optional<Double> inclination = NumberRule.number(inclinationField.getText());
    if (inclination.isEmpty()) {
      return Optional.empty();
    }
    try {
      return Optional.of(
          new TargetOrbit(
              LaunchPlane.ofDegrees(inclination.get()).requireReachableFrom(latitudeDeg),
              // The sliders are in kilometres: a = R + 1000 × (perigee + apogee) / 2.
              Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 500.0 * (perigeeKm() + apogeeKm())));
    } catch (OrbitlabException unreachable) {
      return Optional.empty();
    }
  }

  /**
   * The plane of the inclination field and the semi-major axis of the two sliders, waiting for the
   * node the step's target-plane field holds.
   */
  @Override
  public PlanningInputs windowInputs(SiteCoordinates site, Double raanDeg) {
    Optional<TargetOrbit> orbit = targetOrbit(site.latitude());
    if (orbit.isEmpty()) {
      return PlanningInputs.missing(PlanningInputs.Gap.NO_TARGET);
    }
    if (raanDeg == null) {
      return PlanningInputs.missing(PlanningInputs.Gap.NO_NODE);
    }
    return PlanningInputs.of(
        new EarthLaunchWindowRequest(
            site.latitude(),
            site.longitude(),
            site.altitude(),
            orbit.get().plane(),
            raanDeg,
            orbit.get().semiMajorAxis()));
  }

  @Override
  public Optional<Container> targetNodeSlot() {
    return Optional.of(nodeSlot);
  }

  /** The altitude the sun-synchronous inclination is derived from, in meters. */
  private double targetAltitude() {
    return perigeeSlider.getModel().getValue() * 1000.0;
  }

  @Override
  public double defaultHorizonDays() {
    // The circular-equivalent altitude of the target ellipse, which its semi-major axis is read at.
    double meanAltitudeKm = 0.5 * (perigeeKm() + apogeeKm());
    return revolutionDays(
        MissionHorizon.DEFAULT_LEO_REVOLUTIONS,
        meanAltitudeKm * 1000.0,
        GravitationalContext.earth());
  }

  private double perigeeKm() {
    return perigeeSlider.getModel().getValue();
  }

  /** On a circular profile the apogee is the perigee — there is only one slider to read. */
  private double apogeeKm() {
    return apogeeSlider == null ? perigeeKm() : apogeeSlider.getModel().getValue();
  }

  @Override
  public Map<String, Object> getDynamicValues() {
    Map<String, Object> values = new HashMap<>();
    values.put(FormField.LEO_PERIGEE_ALT.key(), Math.round(perigeeKm()));
    values.put(FormField.LEO_APOGEE_ALT.key(), Math.round(apogeeKm()));
    // Published only when the inclination is an intention. Its absence is what makes a due-east
    // mission rebuild the plane from the latitude rather than from this field.
    if (publishesInclination()) {
      values.put(FormField.TARGET_INCLINATION.key(), parsedInclinationDeg());
    }
    return values;
  }

  @Override
  public List<String> getTexts() {
    return apogeeField == null
        ? List.of(perigeeField.getText(), inclinationField.getText())
        : List.of(perigeeField.getText(), apogeeField.getText(), inclinationField.getText());
  }

  private boolean publishesInclination() {
    return switch (profile.inclinationMode()) {
      case NONE -> false;
      case AUTO -> !autoInclination.isAuto();
      case EXPLICIT, DERIVED -> true;
    };
  }

  /**
   * The field's value, or the derived one when it cannot be read. An unreadable entry never reaches
   * here in practice — {@code validateTargetPlane()} holds the step — but degrading to the derived
   * value keeps a programmatic caller from building a spec out of {@code NaN}.
   */
  private double parsedInclinationDeg() {
    return NumberRule.number(inclinationField.getText())
        .orElseGet(
            () -> profile.initialInclinationDeg(launchLatitudeDeg.getAsDouble(), targetAltitude()));
  }

  @Override
  public void applyValues(Map<String, Object> values) {
    setSliderValue(
        perigeeSlider,
        perigeeSliderRef,
        perigeeField,
        FormValues.number(values, FormField.LEO_PERIGEE_ALT, perigeeKm()),
        altitudeMin,
        altitudeMax);
    if (apogeeSlider != null) {
      setSliderValue(
          apogeeSlider,
          apogeeSliderRef,
          apogeeField,
          FormValues.number(values, FormField.LEO_APOGEE_ALT, apogeeKm()),
          altitudeMin,
          altitudeMax);
    }
    applyInclination(values);
  }

  /**
   * Restores the inclination from previously published values, with all its decimals. The key's
   * absence is meaningful — it means the mission was left on its site's free plane — so it puts the
   * field back on auto rather than freezing the number the previous edit happened to show. A card
   * without an auto state shows the free plane itself: its own default is where a new mission
   * starts, not where this one flies.
   */
  private void applyInclination(Map<String, Object> values) {
    Object raw = values.get(FormField.TARGET_INCLINATION.key());
    Optional<String> inclination =
        raw == null
            ? Optional.empty()
            : NumberRule.number(raw.toString())
                .map(degrees -> FormNumbers.text(degrees, INCLINATION_DECIMALS));
    if (autoInclination != null) {
      autoInclination.restore(inclination.orElse(null));
    } else if (profile.inclinationMode() == MissionProfile.InclinationMode.EXPLICIT) {
      inclinationField.setText(
          inclination.orElseGet(() -> proposedInclination(launchLatitudeDeg.getAsDouble())));
      inclinationField.accept();
    }
    updateInclination();
  }
}
