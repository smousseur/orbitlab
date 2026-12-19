package com.smousseur.orbitlab.ui.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.component.BoxLayout;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What a click does to a switch, and what it tells whoever listens. */
class ToggleSwitchTest {

  private static HeadlessInterface app;

  private final List<Boolean> announced = new ArrayList<>();
  private ToggleSwitch toggle;
  private Spatial target;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void buildASwitch() {
    toggle = new ToggleSwitch("Auto", ToggleSwitch.TRACK_HEIGHT, announced::add);
    List<Spatial> targets = SimulatedPointer.targets(toggle.getNode());
    assertEquals(1, targets.size(), "the track and the label are one target");
    target = targets.getFirst();
  }

  @Test
  void isOffUntilTold() {
    assertFalse(toggle.isOn());
    assertTrue(announced.isEmpty());
  }

  @Test
  void eachClickTurnsItAndSaysSoOnce() {
    SimulatedPointer.click(target);
    assertTrue(toggle.isOn());
    assertEquals(List.of(true), announced);

    SimulatedPointer.click(target);
    assertFalse(toggle.isOn());
    assertEquals(List.of(true, false), announced);
  }

  @Test
  void reactsNoFurtherThanItsLabelInAWiderColumn() {
    Container column = new Container(new BoxLayout(Axis.Y, FillMode.None));
    column.setPreferredSize(new Vector3f(800f, 100f, 0f));
    column.addChild(toggle.getNode());

    column.updateLogicalState(0.016f);

    Panel zone = (Panel) target;
    assertEquals(zone.getPreferredSize().x, zone.getSize().x);
    assertTrue(zone.getSize().x < 100f, "reacts over " + zone.getSize().x + " px");
  }

  @Test
  void turnedByTheProgramItSaysNothing() {
    toggle.setOn(true);

    assertTrue(toggle.isOn());
    assertTrue(announced.isEmpty());
  }

  @Test
  void aClickEndsTheTypingInProgressBeforeSayingSo() {
    TextField field = new TextField("550", FormStyles.STYLE);
    GuiGlobals.getInstance().requestFocus(field);
    assertSame(field, GuiGlobals.getInstance().getCurrentFocus());
    List<Spatial> focusWhenTold = new ArrayList<>();
    ToggleSwitch listening =
        new ToggleSwitch(
            "Auto",
            ToggleSwitch.TRACK_HEIGHT,
            on -> focusWhenTold.add(GuiGlobals.getInstance().getCurrentFocus()));

    SimulatedPointer.click(SimulatedPointer.targets(listening.getNode()).getFirst());

    assertNull(GuiGlobals.getInstance().getCurrentFocus());
    assertEquals(1, focusWhenTold.size());
    assertNull(focusWhenTold.getFirst());
  }

  @Test
  void itsLabelIsLitUnderThePointerAndWhileOn() {
    assertEquals(FormStyles.TEXT_SECONDARY, labelColor());

    SimulatedPointer.enter(target);
    assertEquals(FormStyles.TEXT_PRIMARY, labelColor());
    SimulatedPointer.leave(target);
    assertEquals(FormStyles.TEXT_SECONDARY, labelColor());

    toggle.setOn(true);
    assertEquals(FormStyles.TEXT_PRIMARY, labelColor());
  }

  private ColorRGBA labelColor() {
    List<Label> labels = new ArrayList<>();
    toggle
        .getNode()
        .depthFirstTraversal(
            spatial -> {
              if (spatial instanceof Label label) {
                labels.add(label);
              }
            });
    assertEquals(1, labels.size());
    return labels.getFirst().getColor();
  }
}
