package com.smousseur.orbitlab.ui.mission.wizard.component;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.font.BitmapText;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.component.ValueField;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What the edge of a list says: lit under the pointer, bright as long as its choices are shown. And
 * where they are shown: under its box, as wide as it.
 */
class PopupListTest {

  private static final float WIDTH = 200f;

  private static HeadlessInterface app;

  private PopupList list;
  private Panel box;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void buildAListOfTwo() {
    list = new PopupList(WIDTH, List.of("Kourou", "Canaveral"), "Kourou");
    box = (Panel) SimulatedPointer.targets(list.getNode()).getFirst();
  }

  @Test
  void lightsUpUnderThePointerAndGoesBackWhenItLeaves() {
    assertEquals(FormStyles.NO_FILL, edge());

    SimulatedPointer.enter(box);
    assertEquals(FormStyles.EDGE_HOVER, edge());

    SimulatedPointer.leave(box);
    assertEquals(FormStyles.NO_FILL, edge());
  }

  @Test
  void staysBrightWhileItsChoicesAreShown() {
    open();
    assertEquals(FormStyles.ACCENT_BRIGHT, edge());

    SimulatedPointer.leave(box);

    assertEquals(FormStyles.ACCENT_BRIGHT, edge());
  }

  @Test
  void goesBackOnceAChoiceHasClosedIt() {
    open();
    SimulatedPointer.leave(box);

    Spatial choice = SimulatedPointer.targets(list.getNode()).getLast();
    SimulatedPointer.enter(choice);
    SimulatedPointer.click(choice);

    assertEquals("Canaveral", list.getSelectedValue());
    assertEquals(FormStyles.NO_FILL, edge());
  }

  @Test
  void showsItsChoicesRightUnderItsBoxAndAsWide() {
    open();
    layOut();

    Panel popup = (Panel) SimulatedPointer.targets(list.getNode()).getLast().getParent();

    assertEquals(new Vector3f(WIDTH, ValueField.HEIGHT, 0f), box.getSize());
    assertEquals(0f, box.getLocalTranslation().x);
    assertEquals(WIDTH, popup.getSize().x);
    assertEquals(0f, popup.getLocalTranslation().x);
    assertEquals(-ValueField.HEIGHT, popup.getLocalTranslation().y);
  }

  @Test
  void writesItsChoicesUnderTheValueOfItsBox() {
    open();
    layOut();

    Spatial choice = SimulatedPointer.targets(list.getNode()).getLast();

    assertEquals(textLeft(box), textLeft(choice));
  }

  @Test
  void aFixedLabelStaysOnTheBoxWhateverIsChosenOrSet() {
    list.fixLabel("Later");
    assertEquals(List.of("Later"), boxTexts());

    list.setOptions(List.of("Toulouse", "Kiruna"), "Kiruna");
    assertEquals(List.of("Later"), boxTexts());

    list.setSelectedValue("Toulouse");
    assertEquals(List.of("Later"), boxTexts());

    open();
    Spatial choice = SimulatedPointer.targets(list.getNode()).getLast();
    SimulatedPointer.click(choice);

    assertEquals("Kiruna", list.getSelectedValue());
    assertEquals(List.of("Later"), boxTexts());
  }

  @Test
  void withoutAFixedLabelTheBoxReadsTheChoice() {
    open();
    SimulatedPointer.click(SimulatedPointer.targets(list.getNode()).getLast());

    assertEquals(List.of("Canaveral"), boxTexts());
  }

  private List<String> boxTexts() {
    List<String> texts = new ArrayList<>();
    box.depthFirstTraversal(
        child -> {
          if (child instanceof BitmapText text && !text.getText().isBlank()) {
            texts.add(text.getText());
          }
        });
    return texts;
  }

  private static float textLeft(Spatial element) {
    float[] left = new float[1];
    element.depthFirstTraversal(
        child -> {
          if (child instanceof BitmapText text && !text.getText().isBlank()) {
            left[0] = text.getWorldTranslation().x;
          }
        });
    return left[0];
  }

  private void open() {
    layOut();
    SimulatedPointer.enter(box);
    SimulatedPointer.click(box);
    assertEquals(3, SimulatedPointer.targets(list.getNode()).size());
  }

  private void layOut() {
    list.getNode().updateLogicalState(0.016f);
  }

  private ColorRGBA edge() {
    return ((TbtQuadBackgroundComponent) box.getBackground()).getColor();
  }
}
