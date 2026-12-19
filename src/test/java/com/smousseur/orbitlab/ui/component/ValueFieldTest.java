package com.smousseur.orbitlab.ui.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.ColorRGBA;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What a field shows of its state, and how long a refusal stands. */
class ValueFieldTest {

  private static final String HELP = "free plane of the launch site";
  private static final String REFUSAL = "expected: a number of degrees";

  private static HeadlessInterface app;

  private ValueField field;
  private TextField input;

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
    field = new ValueField(80f, "deg", HELP);
    field.setText("5.236");
    input = input(field);
  }

  @AfterEach
  void leaveTheField() {
    GuiGlobals.getInstance().requestFocus(null);
  }

  @Test
  void hasItsEdgeFollowThePointerThenTheTyping() {
    assertEquals(FormStyles.NO_FILL, edge());

    SimulatedPointer.enter(input);
    assertEquals(FormStyles.EDGE_HOVER, edge());

    GuiGlobals.getInstance().requestFocus(input);
    assertTrue(field.isTyping());
    assertEquals(FormStyles.ACCENT_BRIGHT, edge());

    GuiGlobals.getInstance().requestFocus(null);
    assertFalse(field.isTyping());
    assertEquals(FormStyles.EDGE_HOVER, edge());

    SimulatedPointer.leave(input);
    assertEquals(FormStyles.NO_FILL, edge());
  }

  @Test
  void isRedWithItsReasonWhileRefused() {
    field.refuse(REFUSAL);

    assertTrue(field.isRefused());
    assertEquals(FormStyles.DANGER, edge());
    assertEquals(FormStyles.DANGER, input.getColor());
    assertEquals(REFUSAL, help().getText());
    assertEquals(FormStyles.DANGER, help().getColor());
  }

  @Test
  void forgetsTheRefusalAsSoonAsTheValueIsEdited() {
    field.refuse(REFUSAL);
    frame();
    assertTrue(field.isRefused());

    input.setText("5.23");
    frame();

    assertFalse(field.isRefused());
    assertEquals(FormStyles.NO_FILL, edge());
    assertEquals(FormStyles.TEXT_PRIMARY, input.getColor());
    assertEquals(HELP, help().getText());
    assertEquals(FormStyles.TEXT_LO, help().getColor());
  }

  @Test
  void showsAHelpGivenMeanwhileOnlyOnceTheRefusalIsOver() {
    field.refuse(REFUSAL);
    field.setHelp("sun-synchronous");
    assertEquals(REFUSAL, help().getText());

    field.accept();

    assertFalse(field.isRefused());
    assertEquals("sun-synchronous", help().getText());
  }

  @Test
  void forgetsTheRefusalWhenTheProgramWritesAnotherValue() {
    field.refuse(REFUSAL);

    field.setText("28.562");

    assertFalse(field.isRefused());
    assertEquals(HELP, help().getText());
  }

  @Test
  void tellsWhatWasTypedFromWhatWasWritten() {
    assertFalse(field.isEdited());

    input.setText("5.2");
    assertTrue(field.isEdited());

    field.setText("5.2");
    assertFalse(field.isEdited());
  }

  @Test
  void cannotBeTypedInNorPointedAtWhenReadOnly() {
    ValueField readOnly = ValueField.readOnly(80f, "km", null);
    TextField shown = input(readOnly);

    assertNull(shown.getControl(MouseEventControl.class));
    assertFalse(shown.getControl(GuiControl.class).isFocusable());
    assertEquals(FormStyles.TEXT_SECONDARY, shown.getColor());
    assertEquals(
        FormStyles.DISABLED_EDGE, ((TbtQuadBackgroundComponent) shown.getBackground()).getColor());
  }

  @Test
  void keepsTheRoomOfItsHelpLineWhileItIsEmpty() {
    float filled = field.getNode().getPreferredSize().y;

    float empty = new ValueField(80f, "kg", "").getNode().getPreferredSize().y;

    assertEquals(filled, empty, 0.01f);
    assertEquals(
        ValueField.HEIGHT, new ValueField(80f, "kg", null).getNode().getPreferredSize().y, 0.01f);
  }

  private void frame() {
    field.getNode().updateLogicalState(0.016f);
  }

  private ColorRGBA edge() {
    return ((TbtQuadBackgroundComponent) input.getBackground()).getColor();
  }

  private Label help() {
    return all(field, Label.class).getLast();
  }

  private static TextField input(ValueField field) {
    return all(field, TextField.class).getFirst();
  }

  private static <T> List<T> all(ValueField field, Class<T> type) {
    List<T> found = new ArrayList<>();
    field
        .getNode()
        .depthFirstTraversal(
            spatial -> {
              if (type.isInstance(spatial)) {
                found.add(type.cast(spatial));
              }
            });
    return found;
  }
}
