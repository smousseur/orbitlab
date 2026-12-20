package com.smousseur.orbitlab.ui.mission.display;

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

/** The two switches of a row: whether they are on has to show, under the pointer too. */
class DisplayRowIconsTest {

  private static HeadlessInterface app;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  /** What a switch shows: its drawing, and the colour it is tinted with. */
  private record Shown(String drawing, ColorRGBA tint) {}

  @Test
  void aSwitchThatIsOnKeepsItsOwnColours() {
    Container eye = DisplayRowIcons.visibilityIconButton(true, () -> {});
    assertEquals(new Shown("icon-action-view", ColorRGBA.White), shown(eye));

    SimulatedPointer.enter(eye);

    assertEquals(new Shown("icon-action-view-hover", ColorRGBA.White), shown(eye));
  }

  @Test
  void aSwitchThatIsOffGoesFromGreyToWhite() {
    Container eye = DisplayRowIcons.visibilityIconButton(false, () -> {});
    Shown rest = new Shown("icon-action-view-white", FormStyles.TEXT_LO);
    assertEquals(rest, shown(eye));

    SimulatedPointer.enter(eye);
    assertEquals(new Shown("icon-action-view-white", FormStyles.TEXT_PRIMARY), shown(eye));

    SimulatedPointer.leave(eye);
    assertEquals(rest, shown(eye));
  }

  @Test
  void theTelemetrySwitchFollowsTheSameRule() {
    Container telemetry = DisplayRowIcons.telemetryIconButton(false, () -> {});

    assertEquals(new Shown("icon-action-telemetry-white", FormStyles.TEXT_LO), shown(telemetry));
  }

  @Test
  void eachSwitchSaysWhatAClickDoes() {
    assertEquals(
        List.of("Show telemetry"),
        ShownTooltips.saidBy(DisplayRowIcons.telemetryIconButton(false, () -> {})));
    assertEquals(
        List.of("Hide telemetry"),
        ShownTooltips.saidBy(DisplayRowIcons.telemetryIconButton(true, () -> {})));
    assertEquals(
        List.of("Show in scene"),
        ShownTooltips.saidBy(DisplayRowIcons.visibilityIconButton(false, () -> {})));
    assertEquals(
        List.of("Hide from scene"),
        ShownTooltips.saidBy(DisplayRowIcons.visibilityIconButton(true, () -> {})));
  }

  private static Shown shown(Container icon) {
    QuadBackgroundComponent background = (QuadBackgroundComponent) icon.getBackground();
    ColorRGBA tint = background.getColor();
    return new Shown(
        HeadlessInterface.drawing(background.getTexture()),
        tint == null ? ColorRGBA.White : tint.clone());
  }
}
