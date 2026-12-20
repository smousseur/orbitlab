package com.smousseur.orbitlab.ui.timeline.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.TooltipCard;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The track's tooltip on screen: what it says, and that nothing hides it. */
class TimelineTooltipTest {

  private static final Vector2f SCREEN = new Vector2f(1280f, 720f);
  private static final ScreenRect WINDOW = new ScreenRect(340f, 20f, 940f, 158f);
  private static final List<String> STAGE = List.of("Coasting", "2026-12-20 10:00:00", "T+00:12");

  private static HeadlessInterface app;

  private final Node window = new Node("window");
  private final TimelineTooltip tooltip = new TimelineTooltip(window);

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @Test
  void saysItsLinesUntilItIsSentAway() {
    tooltip.show(STAGE, 400f, WINDOW, SCREEN);
    assertEquals(STAGE, ShownTooltips.under(window));

    tooltip.hide();
    assertEquals(List.of(), ShownTooltips.under(window));
  }

  @Test
  void standsInFrontOfEverythingWhateverTheRankOfItsWindow() {
    for (float rank : new float[] {UiLayers.WINDOW, UiLayers.WINDOW + 3 * UiLayers.WINDOW_STEP}) {
      window.setLocalTranslation(WINDOW.left(), WINDOW.top(), rank);

      tooltip.show(STAGE, 400f, WINDOW, SCREEN);

      Vector3f at = card().getWorldTranslation();
      assertEquals(UiLayers.TOOLTIP, at.z);
      Vector2f size = new Vector2f(card().getSize().x, card().getSize().y);
      assertEquals(TimelineTooltip.place(400f, WINDOW, size, SCREEN), new Vector2f(at.x, at.y));
    }
  }

  private TooltipCard card() {
    return window.descendantMatches(TooltipCard.class).getFirst();
  }
}
