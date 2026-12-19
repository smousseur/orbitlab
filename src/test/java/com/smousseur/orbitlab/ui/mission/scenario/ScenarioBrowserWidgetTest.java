package com.smousseur.orbitlab.ui.mission.scenario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.engine.events.ScenarioBrowserMode;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.component.ValueField;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Where the name of a scenario to save stands, and when it is told to have changed. */
class ScenarioBrowserWidgetTest {

  private static HeadlessInterface app;

  private final List<String> announced = new ArrayList<>();
  private final Node screen = new Node("screen");
  private ScenarioBrowserWidget browser;
  private TextField name;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void openToSave() {
    browser = new ScenarioBrowserWidget(ScenarioBrowserMode.SAVE);
    browser.setOnNameChanged(announced::add);
    browser.attachTo(screen);
    name = screen.descendantMatches(TextField.class).getFirst();
  }

  @Test
  void tellsANameThatWasTypedOnce() {
    name.setText("apollo");
    frame();
    frame();

    assertEquals(List.of("apollo"), announced);
  }

  @Test
  void doesNotTellANameItWasGiven() {
    browser.setName("apollo");
    frame();

    assertEquals("apollo", name.getText());
    assertEquals(List.of(), announced);
  }

  @Test
  void standsTheNameBetweenAFullListAndTheButtons() {
    browser.setRows(
        IntStream.range(0, 20)
            .mapToObj(i -> new ScenarioBrowserWidget.Row("scenario-" + i, null, 1))
            .toList(),
        null);
    frame();

    assertEquals(ValueField.HEIGHT, name.getSize().y);
    Button confirm =
        screen.descendantMatches(Button.class).stream()
            .filter(button -> "Save".equals(button.getText()))
            .findFirst()
            .orElseThrow();
    Panel lastRow =
        (Panel)
            screen.descendantMatches(Label.class).stream()
                .filter(label -> label.getText().startsWith("scenario-"))
                .reduce((first, second) -> second)
                .orElseThrow()
                .getParent();
    assertTrue(top(name) >= bottom(lastRow));
    assertTrue(bottom(name) <= top(confirm));
  }

  private void frame() {
    browser.update(0.016f, new Camera(1280, 800));
    screen.updateLogicalState(0.016f);
    screen.updateGeometricState();
  }

  private static float top(Panel element) {
    return -element.getWorldTranslation().y;
  }

  private static float bottom(Panel element) {
    return top(element) + element.getSize().y;
  }
}
