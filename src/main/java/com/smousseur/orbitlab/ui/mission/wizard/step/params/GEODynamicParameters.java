package com.smousseur.orbitlab.ui.mission.wizard.step.params;

import static com.smousseur.orbitlab.ui.UiKit.fieldLabelRow;
import static com.smousseur.orbitlab.ui.mission.wizard.step.StepParameters.*;

import com.simsilica.lemur.*;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.core.VersionedReference;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.MissionHorizon;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ValueField;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import com.smousseur.orbitlab.ui.mission.wizard.FormValues;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import java.util.List;
import java.util.Map;

public class GEODynamicParameters extends DynamicParameters {
  public static final int GEO_ALTITUDE = 35_786;
  private static final float GEO_FIELD_W = 80f;

  private final double altitudeMin;
  private final double altitudeMax;

  private final Slider parkingSlider;
  private final ValueField parkingField;
  private final VersionedReference<Double> parkingSliderRef;
  private boolean parkingFieldWasTyped;

  /**
   * Builds the panel on the profile's own band.
   *
   * @param band the parking orbit band, in kilometres
   */
  public GEODynamicParameters(MissionProfile.AltitudeRange band) {
    this.altitudeMin = band.minKm();
    this.altitudeMax = band.maxKm();
    parkingField = altitudeField(band.defaultKm());
    parkingSlider = buildSlider(altitudeMin, altitudeMax, band.defaultKm());
    parkingSliderRef = parkingSlider.getModel().createReference();
    this.container = createContainer();
  }

  @Override
  protected final Container createContainer() {
    Container parameters = new Container(new BoxLayout(Axis.Y, FillMode.Even));
    parameters.addChild(
        getSliderContainer(
            "PARKING ALTITUDE", parkingSlider, parkingField, altitudeMin, altitudeMax));

    parameters.addChild(
        fieldLabelRow("GEO ALTITUDE", "lbl-globe", LABEL_ICON_SIZE, LABEL_FIELD_GAP));
    parameters.addChild(UiKit.vSpacer(LABEL_FIELD_GAP));
    ValueField geoAltitude = ValueField.readOnly(GEO_FIELD_W, "km", null);
    geoAltitude.setText(Integer.toString(GEO_ALTITUDE));
    parameters.addChild(geoAltitude.getNode());
    parameters.addChild(UiKit.vSpacer(ROW_GAP));

    return parameters;
  }

  @Override
  public void update(float tpf) {
    parkingFieldWasTyped =
        updateSlider(
            parkingSlider,
            parkingSliderRef,
            parkingField,
            parkingFieldWasTyped,
            altitudeMin,
            altitudeMax);
  }

  @Override
  public double defaultHorizonDays() {
    // The geostationary altitude is the mission's definition, not a parameter: the derived horizon
    // is the same for every GEO mission, three sidereal days.
    return revolutionDays(
        MissionHorizon.DEFAULT_GEO_REVOLUTIONS,
        GEO_ALTITUDE * 1000.0,
        GravitationalContext.earth());
  }

  @Override
  public Map<String, Object> getDynamicValues() {
    return Map.of(FormField.GTO_PARKING_ALT.key(), Math.round(parkingSlider.getModel().getValue()));
  }

  @Override
  public List<String> getTexts() {
    return List.of(parkingField.getText());
  }

  @Override
  public void applyValues(Map<String, Object> values) {
    // The GEO altitude is read-only: it is the mission's definition, not a parameter.
    setSliderValue(
        parkingSlider,
        parkingSliderRef,
        parkingField,
        FormValues.number(values, FormField.GTO_PARKING_ALT, parkingSlider.getModel().getValue()),
        altitudeMin,
        altitudeMax);
  }
}
