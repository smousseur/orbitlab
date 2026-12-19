package com.smousseur.orbitlab.ui.mission.wizard.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Spatial;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.component.ValueField;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Whose value a field with an "Auto" switch holds: the computed one, or the user's. */
class AutoFieldTest {

  private static HeadlessInterface app;

  private String computed = "3.19";
  private ValueField field;
  private AutoField auto;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void buildAField() {
    field = new ValueField(80f, "days", "");
    auto = new AutoField(field, () -> computed);
  }

  @Test
  void opensOnTheComputedValueAndFollowsIt() {
    assertTrue(auto.isAuto());
    assertEquals("3.19", field.getText());

    computed = "4.2";
    auto.update();

    assertTrue(auto.isAuto());
    assertEquals("4.2", field.getText());
  }

  @Test
  void typingTurnsItOffAndTheTypedValueStays() {
    type("5");

    computed = "4.2";
    auto.update();

    assertFalse(auto.isAuto());
    assertEquals("5", field.getText());
  }

  @Test
  void aValueTypedSinceTheLastFrameIsAlreadyTheUsers() {
    write("5");

    assertFalse(auto.isAuto());
  }

  @Test
  void turningItOffKeepsTheValueShown() {
    click();

    computed = "4.2";
    auto.update();

    assertFalse(auto.isAuto());
    assertEquals("3.19", field.getText());
  }

  @Test
  void turningItOnBringsTheComputedValueBackAndClearsARefusal() {
    type("abc");
    field.refuse("expected: 1 minute to 30 days");

    click();

    assertTrue(auto.isAuto());
    assertEquals("3.19", field.getText());
    assertFalse(field.isRefused());
  }

  @Test
  void turningItOnClearsARefusalOfTheVeryValueItBringsBack() {
    click();
    field.refuse("unreachable");

    click();

    assertFalse(field.isRefused());
  }

  @Test
  void reopensAsItWasSaved() {
    auto.restore("12");
    auto.update();
    assertFalse(auto.isAuto());
    assertEquals("12", field.getText());

    auto.restore(null);
    auto.update();
    assertTrue(auto.isAuto());
    assertEquals("3.19", field.getText());
  }

  private void type(String text) {
    write(text);
    auto.update();
  }

  private void write(String text) {
    field
        .getNode()
        .depthFirstTraversal(
            spatial -> {
              if (spatial instanceof TextField input) {
                input.setText(text);
              }
            });
  }

  private void click() {
    Spatial toggle =
        SimulatedPointer.targets(field.getNode()).stream()
            .filter(Container.class::isInstance)
            .findFirst()
            .orElseThrow();
    SimulatedPointer.click(toggle);
    auto.update();
  }
}
