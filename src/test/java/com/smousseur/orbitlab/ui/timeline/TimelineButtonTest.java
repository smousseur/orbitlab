package com.smousseur.orbitlab.ui.timeline;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.bounding.BoundingBox;
import com.jme3.font.BitmapText;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.component.IconComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What a time button shows in its two states, whether it wears a text or a glyph. */
class TimelineButtonTest {

  private static final String REST_SKIN = "btn-hover";
  private static final String HOVERED_SKIN = "btn-active";

  private static HeadlessInterface app;

  private TimelineButton button;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void buildAButton() {
    button = new TimelineButton("START", 12, 74f, 18f, FormStyles.CYAN);
  }

  @Test
  void lightsItsTextAndItsSkinUpThenGoesBack() {
    assertEquals(FormStyles.CYAN, drawnText().getColor());
    assertEquals(REST_SKIN, skin());

    SimulatedPointer.enter(button);
    assertEquals(FormStyles.TEXT_PRIMARY, drawnText().getColor());
    assertEquals(HOVERED_SKIN, skin());

    SimulatedPointer.leave(button);
    assertEquals(FormStyles.CYAN, drawnText().getColor());
    assertEquals(REST_SKIN, skin());
  }

  @Test
  void lightsItsGlyphUpThenGoesBack() {
    IconComponent glyph = new IconComponent("interface/timeline/glyph-play.png");
    button.setGlyph(glyph);
    assertEquals(FormStyles.TEXT_SECONDARY, glyph.getColor());

    SimulatedPointer.enter(button);
    assertEquals(ColorRGBA.White, glyph.getColor());

    SimulatedPointer.leave(button);
    assertEquals(FormStyles.TEXT_SECONDARY, glyph.getColor());
  }

  @Test
  void drawsAGlyphReceivedUnderThePointerLit() {
    SimulatedPointer.enter(button);

    IconComponent glyph = new IconComponent("interface/timeline/glyph-pause.png");
    button.setGlyph(glyph);

    assertEquals(ColorRGBA.White, glyph.getColor());
  }

  /** No layout sizes a button of the capsule, and Lemur draws nothing of a skin left unsized. */
  @Test
  void keepsItsSizeWhateverItWears() {
    Vector3f size = new Vector3f(74f, 18f, 0f);
    assertEquals(size, drawnSize());

    SimulatedPointer.enter(button);
    assertEquals(size, drawnSize());

    button.setGlyph(new IconComponent("interface/timeline/glyph-play.png"));
    assertEquals(size, drawnSize());
  }

  private String skin() {
    return HeadlessInterface.drawing(
        ((TbtQuadBackgroundComponent) button.getBackground()).getTexture());
  }

  /** The text as it is drawn, which is not always what the button's colour attribute says. */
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

  private Vector3f drawnSize() {
    button.updateGeometricState();
    Vector3f size = new Vector3f();
    ((BoundingBox) button.getWorldBound()).getExtent(size).multLocal(2f);
    return size.setZ(0f);
  }
}
