package com.smousseur.orbitlab.ui.timeline.components;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.bounding.BoundingBox;
import com.jme3.font.BitmapText;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.component.IconComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.app.OrekitTime;
import com.smousseur.orbitlab.app.SimulationClock;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.timeline.TimelineButton;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/** The LIVE button: a green light while the clock shows real time, a button to get back to it. */
class LiveIndicatorTest {

  private static final float CAPSULE_HEIGHT = 52f;

  private static HeadlessInterface app;

  private final Container capsule = new Container();
  private final SimulationClock clock = new SimulationClock(AbsoluteDate.J2000_EPOCH);
  private final AtomicInteger resets = new AtomicInteger();

  private LiveIndicator indicator;
  private TimelineButton button;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
    OrekitService.get().initialize();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void buildTheIndicator() {
    indicator = new LiveIndicator(capsule, CAPSULE_HEIGHT, 14f, clock, resets::incrementAndGet);
    button = (TimelineButton) SimulatedPointer.targets(capsule).getFirst();
  }

  @Test
  void isAGreenLightWithoutAFrameWhenLive() {
    indicator.refresh(true);

    assertEquals("LIVE", button.getText());
    assertEquals(FormStyles.LIVE, button.getColor());
    assertEquals(FormStyles.LIVE, led().getColor());
    assertEquals("glyph-live-active", HeadlessInterface.drawing(led().getImageTexture()));
    assertEquals(FormStyles.NO_FILL, frame().getColor());
  }

  @Test
  void isAGreyButtonWhenNotLive() {
    indicator.refresh(true);
    indicator.refresh(false);

    assertEquals("LIVE", button.getText());
    assertEquals(FormStyles.TEXT_SECONDARY, button.getColor());
    assertEquals(FormStyles.TEXT_SECONDARY, led().getColor());
    assertEquals("glyph-live-muted", HeadlessInterface.drawing(led().getImageTexture()));
    assertEquals("btn-hover", skin());
    assertEquals(ColorRGBA.White, frame().getColor());
  }

  @Test
  void answersThePointerOnlyWhenNotLive() {
    indicator.refresh(false);
    SimulatedPointer.enter(button);
    assertEquals(FormStyles.TEXT_PRIMARY, button.getColor());
    assertEquals("btn-active", skin());

    indicator.refresh(true);
    assertEquals(FormStyles.LIVE, button.getColor());
    assertEquals(FormStyles.NO_FILL, frame().getColor());
  }

  /** Lemur gives a button a black copy of its text, which smears letters this small. */
  @Test
  void writesItsLabelOnceOnWholePixelsInBothStates() {
    for (boolean live : new boolean[] {true, false}) {
      indicator.refresh(live);
      capsule.updateLogicalState(0f);
      capsule.updateGeometricState();

      List<BitmapText> texts = new ArrayList<>();
      button.depthFirstTraversal(
          (Spatial spatial) -> {
            if (spatial instanceof BitmapText text) {
              texts.add(text);
            }
          });

      assertEquals(1, texts.size());
      BoundingBox ink = (BoundingBox) texts.getFirst().getWorldBound();
      assertEquals(0f, (ink.getCenter().x - ink.getXExtent()) % 1f, 1e-3f);
      assertEquals(0f, (ink.getCenter().y - ink.getYExtent()) % 1f, 1e-3f);
    }
  }

  @Test
  void aClickBringsTheClockBackToRealTime() {
    clock.setPlaying(false);
    clock.setSpeed(60.0);
    indicator.refresh(false);

    SimulatedPointer.click(button);

    assertTrue(
        LiveIndicator.isLive(clock.isPlaying(), clock.speed(), clock.now(), OrekitTime.utcNow()));
    assertEquals(1, resets.get());
  }

  private IconComponent led() {
    return (IconComponent) button.getIcon();
  }

  private String skin() {
    return HeadlessInterface.drawing(frame().getTexture());
  }

  private TbtQuadBackgroundComponent frame() {
    return (TbtQuadBackgroundComponent) button.getBackground();
  }
}
