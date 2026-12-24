package com.smousseur.orbitlab.ui.mission.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import com.smousseur.orbitlab.ui.CutName;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.component.ValueField;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Where the name of a workspace to save stands, and when it is told to have changed. */
class WorkspaceBrowserWidgetTest {

  private static HeadlessInterface app;

  private final List<String> announced = new ArrayList<>();
  private final Node screen = new Node("screen");
  private WorkspaceBrowserWidget browser;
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
    browser = new WorkspaceBrowserWidget(WorkspaceBrowserMode.SAVE);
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
            .mapToObj(i -> new WorkspaceBrowserWidget.Row("workspace-" + i, null, 1))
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
                .filter(label -> label.getText().startsWith("workspace-"))
                .reduce((first, second) -> second)
                .orElseThrow()
                .getParent();
    assertTrue(top(name) >= bottom(lastRow));
    assertTrue(bottom(name) <= top(confirm));
  }

  /** An empty list says why when the folder could not be read, and stays within three lines. */
  @Test
  void saysTheFolderCannotBeReadAndWhy() {
    String reason =
        "Cannot list workspaces in C:/Users/someone/.orbitlab/workspaces: access denied, "
            + "and this reason goes on long enough to need more than three lines of the list to"
            + " be told in full, which it will not get, since a list has room for three lines of"
            + " reason and no more, however long the reason the file system gave turns out to be";
    browser.setFolderError(reason);
    browser.setRows(List.of(), null);
    frame();

    List<String> texts =
        screen.descendantMatches(Label.class).stream().map(Label::getText).toList();
    assertFalse(texts.contains("No saved workspace"));
    int title = texts.indexOf("Cannot read the workspace folder");
    assertTrue(title >= 0, texts::toString);
    List<String> told = texts.subList(title + 1, Math.min(texts.size(), title + 4));
    assertTrue(told.getFirst().startsWith("Cannot list workspaces in"), told::toString);
    assertTrue(told.getLast().endsWith("..."), told::toString);
  }

  @Test
  void aLongNameIsCutToItsColumn() {
    browser.setRows(
        List.of(new WorkspaceBrowserWidget.Row(CutName.LONG, "2026-12-24 10:00", 1)), null);
    frame();

    Label shown = CutName.in(screen, CutName.LONG);

    float gap = labelled("2026-12-24 10:00").getWorldTranslation().x - CutName.rightOf(shown);
    assertTrue(gap >= 10f, () -> "between the name and the date: " + gap);
  }

  /** A click on the row hands the full name: the cut one names no file. */
  @Test
  void aCutNameIsToldInFullUnderThePointerAndByAClick() {
    List<String> clicked = new ArrayList<>();
    browser.setOnRowClicked(clicked::add);
    browser.setRows(List.of(new WorkspaceBrowserWidget.Row(CutName.LONG, null, 1)), null);
    frame();
    Panel row = (Panel) CutName.in(screen, CutName.LONG).getParent();

    assertEquals(List.of(CutName.LONG), ShownTooltips.saidBy(row));
    SimulatedPointer.click(row);

    assertEquals(List.of(CutName.LONG), clicked);
  }

  @Test
  void aNameThatFitsHasNoTooltip() {
    browser.setRows(List.of(new WorkspaceBrowserWidget.Row("apollo", null, 1)), null);
    frame();

    assertEquals(List.of(), ShownTooltips.saidBy(labelled("apollo").getParent()));
  }

  private Label labelled(String text) {
    return screen.descendantMatches(Label.class).stream()
        .filter(label -> text.equals(label.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("nothing reads " + text));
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
