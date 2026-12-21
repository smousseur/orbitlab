package com.smousseur.orbitlab.ui.mission.wizard.component;

import com.jme3.math.Vector3f;
import com.simsilica.lemur.*;
import com.simsilica.lemur.component.BorderLayout;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.InsetsComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.Hover;
import com.smousseur.orbitlab.ui.component.ValueField;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A box that shows the chosen value of a list, and the choices right under it once it is clicked.
 *
 * <p>It stands in the windows beside {@link ValueField}s and looks like one: same height, same
 * inside, same edge under the pointer, and the edge of a field being typed in while its choices are
 * shown.
 */
public class PopupList {

  private static final float TRIGGER_HEIGHT = ValueField.HEIGHT;
  private static final float OPTION_HEIGHT = 30f;
  private static final float PAD_X = 8f;

  private final Container root;
  private final Container trigger;
  private final TbtQuadBackgroundComponent edge = UiKit.commonBg9("button-edge", 8);
  private final Label valueLabel;
  private final Container popup;
  private final Hover hover;
  private final float width;
  private boolean open = false;
  private String selectedValue;
  private Consumer<String> onSelectListener;

  /** What the box always reads, {@code null} while it reads the chosen value. */
  private String fixedLabel;

  /**
   * @param width the width of the box, and of the choices under it, in pixels
   * @param options the choices, in display order
   * @param defaultValue the choice the box opens on
   */
  public PopupList(float width, List<String> options, String defaultValue) {
    this.selectedValue = defaultValue;
    this.width = width;
    root = new Container(new BoxLayout(Axis.Y, FillMode.None), (String) null);
    root.setBackground(null);

    trigger = root.addChild(new Container(FormStyles.STYLE));
    trigger.setLayout(new BorderLayout());
    trigger.setPreferredSize(new Vector3f(width, TRIGGER_HEIGHT, 0));
    // Lemur lays the background layer over the border layer: the edge is drawn over the inside.
    TbtQuadBackgroundComponent inside = FormStyles.inputBg();
    inside.setMargin(0f, 0f);
    trigger.setBorder(inside);
    edge.setMargin(0f, 0f);
    trigger.setBackground(edge);

    valueLabel = new Label(defaultValue, FormStyles.STYLE);
    valueLabel.setInsets(new Insets3f(0, PAD_X, 0, 0));
    valueLabel.setFont(UiKit.ibmPlexMono(11));
    valueLabel.setColor(FormStyles.TEXT_PRIMARY);
    valueLabel.setTextHAlignment(HAlignment.Left);
    valueLabel.setTextVAlignment(VAlignment.Center);
    trigger.addChild(valueLabel, BorderLayout.Position.Center);

    Container rightSide = new Container(new BoxLayout(Axis.X, FillMode.None), (String) null);
    rightSide.setBackground(null);
    rightSide.addChild(UiKit.hSpacer(8f));

    Container chevronWrap = new Container(new BoxLayout(Axis.Y, FillMode.None), (String) null);
    chevronWrap.setBackground(null);
    float vPad = (TRIGGER_HEIGHT - 8f) * 0.5f;
    chevronWrap.addChild(UiKit.vSpacer(vPad));

    Container chevronIcon = UiKit.wizardIcon("icon-caret-down", 12f, 8f);
    chevronIcon.setBorder(null);
    chevronIcon.setInsetsComponent(new InsetsComponent(new Insets3f(0, 0, 0, 5)));
    chevronWrap.addChild(chevronIcon);
    chevronWrap.addChild(UiKit.vSpacer(vPad));
    rightSide.addChild(chevronWrap);
    trigger.addChild(rightSide, BorderLayout.Position.East);

    popup = new Container(FormStyles.STYLE);
    popup.setLayout(new BoxLayout(Axis.Y, FillMode.None));
    TbtQuadBackgroundComponent popupBg = UiKit.wizardBg9("input", 8);
    popupBg.setMargin(0, 0);
    popup.setBackground(popupBg);
    popup.setInsetsComponent(new InsetsComponent(new Insets3f(0, 0, 0, 0)));

    buildOptions(options);

    hover = Hover.on(trigger, this::paintTrigger, this::togglePopup);
  }

  /** Lit under the pointer, and bright as long as the choices are shown. */
  private void paintTrigger(Hover.State state) {
    if (open) {
      edge.setColor(FormStyles.ACCENT_BRIGHT);
    } else {
      edge.setColor(state == Hover.State.HOVERED ? FormStyles.EDGE_HOVER : FormStyles.NO_FILL);
    }
  }

  /**
   * Replaces the options and the current selection. Does not fire the select listener: the caller
   * stays in charge of the side effects tied to a selection change.
   *
   * @param options the new options, in display order
   * @param selectedValue the value to show on the trigger
   */
  public void setOptions(List<String> options, String selectedValue) {
    closePopup();
    buildOptions(options);
    this.selectedValue = selectedValue;
    showOnTrigger(selectedValue);
  }

  /**
   * Makes the box read a fixed text rather than the chosen value: for a list whose choice is
   * written elsewhere, as the launch windows are into the launch date. Off by default.
   *
   * @param label what the box reads from now on, whatever is chosen
   */
  public void fixLabel(String label) {
    fixedLabel = Objects.requireNonNull(label, "label");
    valueLabel.setText(label);
  }

  private void showOnTrigger(String value) {
    valueLabel.setText(fixedLabel != null ? fixedLabel : value);
  }

  /**
   * Moves the selection to one of the current options, leaving the option list untouched. Like
   * {@link #setOptions(List, String)} it does not fire the select listener: it is meant for
   * prefilling, where the caller already knows the state the selection implies.
   *
   * @param value the value to show on the trigger; expected to be one of the current options
   */
  public void setSelectedValue(String value) {
    this.selectedValue = value;
    showOnTrigger(value);
  }

  private void buildOptions(List<String> options) {
    popup.clearChildren();
    for (String option : options) {
      Container row = popup.addChild(new Container(new BorderLayout(), (String) null));
      row.setPreferredSize(new Vector3f(width, OPTION_HEIGHT, 0));
      row.setInsetsComponent(new InsetsComponent(new Insets3f(0, 0, 0, 0)));

      TbtQuadBackgroundComponent rowBg = UiKit.rowBg();
      row.setBackground(rowBg);
      Label optLabel = new Label(option, FormStyles.STYLE);
      optLabel.setInsetsComponent(new InsetsComponent(new Insets3f(0, PAD_X, 0, PAD_X)));
      optLabel.setFont(UiKit.ibmPlexMono(11));
      optLabel.setColor(FormStyles.TEXT_PRIMARY);
      optLabel.setTextHAlignment(HAlignment.Left);
      optLabel.setTextVAlignment(VAlignment.Center);
      row.addChild(optLabel, BorderLayout.Position.Center);

      Hover.on(
          row, state -> rowBg.setColor(FormStyles.rowFill(state, false)), () -> choose(option));
    }
  }

  private void choose(String option) {
    selectedValue = option;
    showOnTrigger(option);

    if (onSelectListener != null) {
      onSelectListener.accept(option);
    }

    closePopup();
  }

  public Container getNode() {
    return root;
  }

  public String getSelectedValue() {
    return selectedValue;
  }

  public void setOnSelect(Consumer<String> listener) {
    this.onSelectListener = listener;
  }

  private void togglePopup() {
    if (open) closePopup();
    else openPopup();
  }

  private void openPopup() {
    if (!open) {
      root.attachChild(popup);
      popup.setSize(popup.getPreferredSize());
      popup.setLocalTranslation(
          trigger.getLocalTranslation().x, trigger.getLocalTranslation().y - TRIGGER_HEIGHT, 100f);
      open = true;
      hover.repaint();
    }
  }

  private void closePopup() {
    if (open) {
      popup.removeFromParent();
      open = false;
      hover.repaint();
    }
  }
}
