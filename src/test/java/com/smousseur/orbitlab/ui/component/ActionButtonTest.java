package com.smousseur.orbitlab.ui.component;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.font.BitmapText;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * What a button looks like in each of its states, on the colours it is really drawn with.
 *
 * <p>A click is not simulated here: without a screen Lemur has neither focus manager nor input
 * mapper, and handing it a mouse button fails. {@code Ui9ButtonInputProbe} covers the clicks, and
 * the colours they leave behind.
 */
class ActionButtonTest {

  private static final MouseMotionEvent POINTER = new MouseMotionEvent(0, 0, 0, 0, 0, 0);

  private static final ColorRGBA NOTHING = new ColorRGBA(1f, 1f, 1f, 0f);

  private static HeadlessInterface app;

  private ActionButton button;

  /** What a button shows: its text, its inside and its edge. */
  private record Shown(ColorRGBA text, ColorRGBA fill, ColorRGBA edge) {}

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void buildAnOutlineButton() {
    button = new ActionButton("Cancel", Look.OUTLINE);
  }

  @Test
  void lightsUpUnderThePointerAndGoesBackWhenItLeaves() {
    Shown rest = shown();

    point(true);

    assertEquals(
        new Shown(FormStyles.TEXT_PRIMARY, FormStyles.EDGE_FILL_HOVER, FormStyles.EDGE_HOVER),
        shown());

    point(false);

    assertEquals(rest, shown());
  }

  @ParameterizedTest
  @EnumSource(value = Look.class, names = "TEXT", mode = EnumSource.Mode.EXCLUDE)
  void turnsGreyWhenDisabledUnderThePointer(Look look) {
    button = new ActionButton("Open", look);
    point(true);

    button.setEnabled(false);

    assertEquals(
        new Shown(FormStyles.DISABLED_TEXT, FormStyles.DISABLED_FILL, FormStyles.DISABLED_EDGE),
        shown());
  }

  @Test
  void dimsItsWordAloneWhenItHasNoBox() {
    button = new ActionButton("Hide all", Look.TEXT);
    point(true);

    button.setEnabled(false);

    assertEquals(new Shown(FormStyles.TEXT_LO, NOTHING, NOTHING), shown());
  }

  @ParameterizedTest
  @EnumSource(Look.class)
  void doesNotAnswerThePointerWhileDisabled(Look look) {
    button = new ActionButton("Open", look);
    button.setEnabled(false);
    Shown disabled = shown();

    point(true);

    assertEquals(disabled, shown());
  }

  @ParameterizedTest
  @EnumSource(Look.class)
  void takesItsOwnColoursBackWhenEnabledAgain(Look look) {
    button = new ActionButton("Open", look);
    Shown rest = shown();

    button.setEnabled(false);
    button.setEnabled(true);

    assertEquals(rest, shown());
  }

  private void point(boolean entering) {
    MouseEventControl control = button.getControl(MouseEventControl.class);
    if (entering) {
      control.mouseEntered(POINTER, button, button);
    } else {
      control.mouseExited(POINTER, button, button);
    }
  }

  private Shown shown() {
    return new Shown(
        drawnText().getColor().clone(),
        ((TbtQuadBackgroundComponent) button.getBorder()).getColor().clone(),
        ((TbtQuadBackgroundComponent) button.getBackground()).getColor().clone());
  }

  /** The text as it is drawn: the button's own colour attribute does not follow its states. */
  private BitmapText drawnText() {
    AtomicReference<BitmapText> found = new AtomicReference<>();
    button.depthFirstTraversal(
        (Spatial spatial) -> {
          if (spatial instanceof BitmapText text) {
            found.compareAndSet(null, text);
          }
        });
    return found.get();
  }
}
