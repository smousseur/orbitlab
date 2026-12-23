package com.smousseur.orbitlab.ui.mission.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.math.ColorRGBA;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What an action of a mission looks like to the pointer, and what a click on it does. */
class RowActionIconsTest {

  private static HeadlessInterface app;

  private int clicks;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @Test
  void wearsTheColourItIsGivenOnlyUnderThePointer() {
    Container bin =
        RowActionIcons.actionIcon("delete", "Delete", FormStyles.DANGER, true, () -> clicks++);
    assertEquals("icon-action-delete-white", drawing(bin));
    assertEquals(FormStyles.TEXT_SECONDARY, tint(bin));

    SimulatedPointer.enter(bin);
    assertEquals(FormStyles.DANGER, tint(bin));

    SimulatedPointer.leave(bin);
    assertEquals(FormStyles.TEXT_SECONDARY, tint(bin));
  }

  @Test
  void theSquareThatStopsIsRedAtRestToo() {
    Container square = RowActionIcons.stopIcon(() -> clicks++);
    assertEquals("icon-action-stop-white", drawing(square));
    assertEquals(FormStyles.STOP, tint(square));

    SimulatedPointer.enter(square);
    assertEquals(FormStyles.DANGER, tint(square));

    SimulatedPointer.click(square);
    assertEquals(1, clicks);
    assertEquals(List.of("Stop"), ShownTooltips.saidBy(RowActionIcons.stopIcon(() -> {})));
  }

  @Test
  void answersAClickOnce() {
    Container pencil = pencil(true);

    SimulatedPointer.click(pencil);

    assertEquals(1, clicks);
  }

  @Test
  void saysWhatItDoes() {
    assertEquals(List.of("Edit"), ShownTooltips.saidBy(pencil(true)));
  }

  @Test
  void isGreyAndLeavesThePointerToTheRowWhenItCannotBeUsed() {
    Container pencil = pencil(false);

    assertEquals("icon-action-edit-white", drawing(pencil));
    assertEquals(FormStyles.DISABLED_ICON, tint(pencil));
    assertEquals(List.of(), SimulatedPointer.targets(pencil));
  }

  private Container pencil(boolean enabled) {
    return RowActionIcons.actionIcon(
        "edit", "Edit", FormStyles.ACCENT_BRIGHT, enabled, () -> clicks++);
  }

  private static String drawing(Container icon) {
    return HeadlessInterface.drawing(background(icon).getTexture());
  }

  private static ColorRGBA tint(Container icon) {
    return background(icon).getColor();
  }

  private static QuadBackgroundComponent background(Container icon) {
    return (QuadBackgroundComponent) icon.getBackground();
  }
}
