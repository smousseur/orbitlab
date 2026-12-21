package com.smousseur.orbitlab.ui.mission.wizard.step.params;

import static com.smousseur.orbitlab.ui.mission.wizard.step.StepParameters.*;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.*;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.core.VersionedReference;
import com.simsilica.lemur.event.CursorButtonEvent;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.CursorMotionEvent;
import com.simsilica.lemur.event.DefaultCursorListener;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.MissionHorizon;
import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ValueField;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.wizard.SiteCoordinates;
import com.smousseur.orbitlab.ui.mission.wizard.component.NumberRule;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningInputs;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public abstract class DynamicParameters {
  protected static final float FIELD_W = 752f;
  protected static final float SLIDER_TRACK_H = 2f;
  protected static final float THUMB_SIZE = 16f;
  protected static final float VALUE_FIELD_W = 64f;
  protected static final float KM_LABEL_W = 22f;
  protected static final float SLIDER_TEXT_GAP = 8f;
  protected static final float SLIDER_W =
      FIELD_W - VALUE_FIELD_W - KM_LABEL_W - 2 * SLIDER_TEXT_GAP;

  protected Container container;

  protected abstract Container createContainer();

  public Container getContainer() {
    return container;
  }

  public abstract void update(float tpf);

  public abstract Map<String, Object> getDynamicValues();

  /**
   * @return what is written in the fields of this panel, whether or not it can be read. An altitude
   *     being typed is in there, where {@link #getDynamicValues()} reads the slider, which follows
   *     only once the field has lost the keyboard
   */
  public abstract List<String> getTexts();

  /**
   * Prefills these parameters from values previously produced by {@link #getDynamicValues()}, as
   * the wizard's edit mode does. Keys these parameters do not own are ignored.
   *
   * @param values the raw wizard values
   */
  public abstract void applyValues(Map<String, Object> values);

  /**
   * The derived mission duration these parameters imply, in days — what the wizard's duration field
   * shows while the user leaves it on auto.
   *
   * <p>It lives here, and not in {@code StepParameters}, because the number is a function of the
   * target orbit: only the type's own panel knows which of its fields carry the semi-major axis.
   * The step asks, the panel answers.
   *
   * <p>A display estimate, computed on the orbit being <em>aimed at</em>. The horizon that is
   * actually flown resolves against the orbit <em>achieved</em>, which the wizard cannot know; the
   * two differ by well under a percent.
   *
   * @return the derived horizon in days
   */
  public abstract double defaultHorizonDays();

  /**
   * Checks the target plane against the launch site: it marks the offending field and returns the
   * reason, so the wizard stays open on a parameter the application cannot use.
   *
   * <p>Empty by default: a panel whose target has no inclination to choose — the geostationary belt
   * is equatorial by definition — has nothing to check.
   *
   * @return the reason the inclination was refused, or empty when it is usable
   */
  public Optional<String> validateTargetPlane() {
    return Optional.empty();
  }

  /**
   * The target plane and semi-major axis this panel describes, for the launch window.
   *
   * <p>Empty on a profile that has no target node to wait for — GEO, whose spec carries neither a
   * RAAN nor a node branch — and empty when the entries on screen do not describe a reachable
   * plane, which is a transient state while the user types.
   *
   * @param latitudeDeg the live launch latitude, which a due-east plane is derived from
   * @return the plane and the semi-major axis in meters, or empty
   */
  public Optional<TargetOrbit> targetOrbit(double latitudeDeg) {
    return Optional.empty();
  }

  /**
   * A target orbit reduced to what a launch window needs of it.
   *
   * @param plane the plane the ascent flies to
   * @param semiMajorAxis meters
   */
  public record TargetOrbit(LaunchPlane plane, double semiMajorAxis) {}

  /**
   * The window inputs this panel describes, or the reason it cannot describe any.
   *
   * <p><b>It lives here, and not in {@code StepParameters}, for the reason {@link
   * #defaultHorizonDays()} does</b>: only the panel on screen knows what its own profile is aiming
   * at, and the two profiles that have a window aim at things with no component in common — a plane
   * with a node to meet, and a direction to contain. The step keeps the one gap it alone can see,
   * an unreadable pad, and delegates the rest.
   *
   * <p>The default is {@link PlanningInputs.Gap#NO_NODE}: a profile with nothing to wait for says
   * so quietly, which is the state the geostationary card is in.
   *
   * @param site the launch pad, already read
   * @param raanDeg the target node in degrees, or {@code null} when the field is blank or
   *     unreadable — a panel whose profile has no node ignores it
   * @return the request, or the reason there is none
   */
  public PlanningInputs windowInputs(SiteCoordinates site, Double raanDeg) {
    return PlanningInputs.missing(PlanningInputs.Gap.NO_NODE);
  }

  /**
   * Where this panel stands the step's target-plane field, beside its inclination.
   *
   * <p>The step owns that field and lends it to the panel on screen, so a node typed on one Earth
   * card is still there on the next. The slot is part of the panel from its construction: Lemur's
   * box layout only appends, so a column added to the row later would land after whatever follows
   * it.
   *
   * <p>Empty by default: a panel whose profile has no node to wait for has no room for one.
   *
   * @return the container the step fills with its node column, or empty
   */
  public Optional<Container> targetNodeSlot() {
    return Optional.empty();
  }

  /**
   * Days spanned by {@code revolutions} turns of a circular-equivalent orbit at {@code
   * altitudeMeters} above {@code body}, via the Keplerian period {@code 2π√(a³/µ)}.
   *
   * <p><b>An altitude and not a semi-major axis</b>: the body radius used to be added by each call
   * site, so making the µ contextual without moving the radius in here would have left the panel of
   * every new body writing its own {@code radius +}. The pair (µ, R) belongs to one body, and
   * {@code GravitationalContext} is that pair.
   *
   * @param revolutions the number of revolutions
   * @param altitudeMeters the orbit altitude in meters above the body's equatorial radius
   * @param body the body the orbit is flown around
   * @return the duration in days
   */
  protected static double revolutionDays(
      int revolutions, double altitudeMeters, GravitationalContext body) {
    double a = body.equatorialRadius() + altitudeMeters;
    double period = 2.0 * Math.PI * Math.sqrt(a * a * a / body.mu());
    return revolutions * period / MissionHorizon.SECONDS_PER_DAY;
  }

  protected final Container getSliderContainer(
      String label, Slider slider, ValueField field, double altitudeMin, double altitudeMax) {
    Container sliderContainer = new Container();
    sliderContainer.addChild(
        UiKit.fieldLabelRow(label, "lbl-ruler", LABEL_ICON_SIZE, LABEL_FIELD_GAP));
    sliderContainer.addChild(UiKit.vSpacer(LABEL_FIELD_GAP));
    sliderContainer.addChild(buildSliderRow(slider, field));
    sliderContainer.addChild(UiKit.vSpacer(LABEL_FIELD_GAP));
    sliderContainer.addChild(rangeBoundsRow(altitudeMin, altitudeMax));
    sliderContainer.addChild(UiKit.vSpacer(ROW_GAP));
    return sliderContainer;
  }

  private Container rangeBoundsRow(double altitudeMin, double altitudeMax) {
    Container row = new Container(new BoxLayout(Axis.X, FillMode.None));
    row.setBackground(null);
    Label min = row.addChild(new Label(Math.round(altitudeMin) + " km", FormStyles.STYLE));
    min.setFont(UiKit.ibmPlexMono(11));
    min.setColor(FormStyles.TEXT_LO);

    Label max = new Label(Math.round(altitudeMax) + " km", FormStyles.STYLE);
    max.setFont(UiKit.ibmPlexMono(11));
    max.setColor(FormStyles.TEXT_LO);

    float used = min.getPreferredSize().x + max.getPreferredSize().x;
    float trailing = Math.max(0f, SLIDER_W - used);
    row.addChild(UiKit.hSpacer(trailing));
    row.addChild(max);
    return row;
  }

  private Container buildSliderRow(Slider slider, ValueField field) {
    Container row = new Container(new BoxLayout(Axis.X, FillMode.None));
    row.setBackground(null);
    row.setPreferredSize(new Vector3f(FIELD_W, ValueField.HEIGHT, 0));

    float vPad = (ValueField.HEIGHT - SLIDER_TRACK_H) * 0.5f;
    Container sliderWrap = new Container(new BoxLayout(Axis.Y, FillMode.None));
    sliderWrap.setBackground(null);
    sliderWrap.setPreferredSize(new Vector3f(SLIDER_W, ValueField.HEIGHT, 0));
    sliderWrap.addChild(UiKit.vSpacer(vPad));
    sliderWrap.addChild(slider);
    sliderWrap.addChild(UiKit.vSpacer(vPad));
    row.addChild(sliderWrap);

    row.addChild(UiKit.hSpacer(SLIDER_TEXT_GAP));
    row.addChild(field.getNode());

    return row;
  }

  /** The field that stands at the right of an altitude slider. */
  protected static ValueField altitudeField(double km) {
    ValueField field = new ValueField(VALUE_FIELD_W, "km", null);
    field.setText(Long.toString(Math.round(km)));
    return field;
  }

  protected final Slider buildSlider(double valueMin, double valueMax, double valueDefault) {
    Slider slider =
        new Slider(
            new DefaultRangedValueModel(valueMin, valueMax, valueDefault),
            Axis.X,
            FormStyles.STYLE);
    slider.setBackground(null);
    slider.setInsets(new Insets3f(0, 0, 0, 0));
    slider.setPreferredSize(new Vector3f(SLIDER_W, SLIDER_TRACK_H, 0));

    Panel range = slider.getRangePanel();
    range.setBackground(new QuadBackgroundComponent(new ColorRGBA(FormStyles.BORDER)));
    range.setPreferredSize(new Vector3f(SLIDER_W, SLIDER_TRACK_H, 0));
    range.setInsets(new Insets3f(0, 0, 0, 0));

    Button thumb = slider.getThumbButton();
    thumb.setText("");
    thumb.setBackground(UiKit.wizardFlat("btn-primary"));
    // In front of the track, which would otherwise take the pointer over the middle of the thumb.
    thumb.setInsets(new Insets3f(new Vector3f(0f, 0f, 1f), new Vector3f()));
    Vector3f thumbSize = new Vector3f(THUMB_SIZE, THUMB_SIZE, 0);
    thumb.setPreferredSize(thumbSize);
    thumb.getControl(GuiControl.class).setSize(thumbSize);

    hideButton(slider.getDecrementButton());
    hideButton(slider.getIncrementButton());

    // Replace mouse control with custom drag handler
    CursorEventControl cec = thumb.getControl(CursorEventControl.class);
    if (cec != null) {
      thumb.removeControl(cec); // Destroys the private ButtonDragger and the hover effects
    }

    CursorEventControl.addListenersToSpatial(
        thumb,
        new DefaultCursorListener() {
          private float lastX;
          private boolean dragging = false;

          @Override
          public void cursorButtonEvent(CursorButtonEvent event, Spatial target, Spatial capture) {
            if (event.getButtonIndex() == 0) {
              if (event.isPressed()) {
                GuiGlobals.getInstance().requestFocus(null);
                lastX = event.getX();
                dragging = true;
                event.setConsumed();
              } else {
                dragging = false;
              }
            }
          }

          @Override
          public void cursorMoved(CursorMotionEvent event, Spatial target, Spatial capture) {
            if (!dragging) return;
            float currentX = event.getX();
            float deltaX = currentX - lastX;
            lastX = currentX;

            float scaleX = slider.getWorldScale().x;
            double localDelta = deltaX / scaleX;

            double draggableWidth = slider.getRangePanel().getSize().x - thumb.getSize().x;
            if (draggableWidth <= 0) return;

            double percentDelta = localDelta / draggableWidth;
            double valueRange = valueMax - valueMin;

            double newValue = slider.getModel().getValue() + (percentDelta * valueRange);

            slider.getModel().setValue(Math.max(valueMin, Math.min(valueMax, newValue)));

            event.setConsumed();
          }
        });

    return slider;
  }

  protected boolean updateSlider(
      Slider slider,
      VersionedReference<Double> sliderRef,
      ValueField field,
      boolean wasTyping,
      double valueMin,
      double valueMax) {
    if (slider == null || field == null) return false;

    if (sliderRef.update()) {
      field.setText(Long.toString(Math.round(slider.getModel().getValue())));
    }

    boolean typing = field.isTyping();
    if (wasTyping && !typing && field.isEdited()) {
      commitAltitudeFieldToSlider(slider, sliderRef, field, valueMin, valueMax);
    }

    return typing;
  }

  protected void commitAltitudeFieldToSlider(
      Slider slider,
      VersionedReference<Double> sliderRef,
      ValueField field,
      double valueMin,
      double valueMax) {
    NumberRule.number(field.getText())
        .ifPresentOrElse(
            value -> setSliderValue(slider, sliderRef, field, value, valueMin, valueMax),
            () -> field.setText(Long.toString(Math.round(slider.getModel().getValue()))));
  }

  /**
   * Drives a slider and its text field to {@code value}, clamped to the slider range. The versioned
   * reference is consumed here so the next {@link #update(float)} does not treat the move as a user
   * drag and rewrite the field a frame later.
   */
  protected void setSliderValue(
      Slider slider,
      VersionedReference<Double> sliderRef,
      ValueField field,
      double value,
      double valueMin,
      double valueMax) {
    double clamped = Math.max(valueMin, Math.min(valueMax, value));
    slider.getModel().setValue(clamped);
    sliderRef.update();
    field.setText(Long.toString(Math.round(clamped)));
  }

  private static void hideButton(Button btn) {
    btn.setText("");
    btn.setBackground(null);
    btn.setInsets(new Insets3f(0, 0, 0, 0));
    btn.setPreferredSize(new Vector3f(0, 0, 0));
  }
}
