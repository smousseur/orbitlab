package com.smousseur.orbitlab.ui.mission.wizard.step.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.collision.CollisionResults;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.Slider;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** An altitude, its slider and its field: the thumb can be grabbed, and the two never disagree. */
class AltitudeSliderTest {

  private static HeadlessInterface app;

  private LunarDynamicParameters panel;
  private Slider slider;
  private TextField field;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void buildAPanel() {
    panel = new LunarDynamicParameters(new MissionProfile.AltitudeRange(50, 1000, 100));
    Container root = panel.getContainer();
    root.updateLogicalState(0.016f);
    root.updateGeometricState();
    slider = first(root, Slider.class);
    field = first(root, TextField.class);
  }

  @Test
  void theGeostationaryParkingOpensOnTheDefaultOfItsBand() {
    GEODynamicParameters geostationary =
        new GEODynamicParameters(new MissionProfile.AltitudeRange(200, 2_000, 700));

    assertEquals(List.of("700"), geostationary.getTexts());
    assertEquals(700L, geostationary.getDynamicValues().get(FormField.GTO_PARKING_ALT.key()));
  }

  @Test
  void theThumbIsWhatThePointerMeetsOverItsWholeHeight() {
    Panel thumb = slider.getThumbButton();
    Vector3f corner = thumb.getWorldTranslation();
    Vector3f size = thumb.getSize();
    List<Float> missed = new ArrayList<>();

    for (int row = 0; row < size.y; row++) {
      float below = row + 0.5f;
      Vector3f from = new Vector3f(corner.x + size.x / 2f, corner.y - below, 1000f);
      CollisionResults hits = new CollisionResults();
      panel.getContainer().collideWith(new Ray(from, new Vector3f(0f, 0f, -1f)), hits);
      if (hits.size() == 0 || !belongsTo(hits.getClosestCollision().getGeometry(), thumb)) {
        missed.add(below);
      }
    }

    assertEquals(List.of(), missed, "heights at which something else is in front of the thumb");
  }

  @Test
  void aTypedAltitudeIsTakenWhenTheFieldIsLeft() {
    type("250");

    assertEquals(250L, published());
  }

  @Test
  void anAltitudeOutOfTheBandIsBroughtBackToIt() {
    type("5000");

    assertEquals(1000L, published());
    assertEquals("1000", field.getText());
  }

  @Test
  void aFieldLeftAsItWasDoesNotMoveTheSlider() {
    slider.getModel().setValue(120.37);
    panel.update(0.016f);

    type("120");

    assertEquals(120.37, slider.getModel().getValue());
  }

  @ParameterizedTest
  @ValueSource(strings = {"high", "NaN", ""})
  void anUnreadableAltitudeGivesItsPlaceBackToTheLastOne(String text) {
    type(text);

    assertEquals(100L, published());
    assertEquals("100", field.getText());
  }

  private void type(String text) {
    GuiGlobals.getInstance().requestFocus(field);
    panel.update(0.016f);
    field.setText(text);
    panel.update(0.016f);
    GuiGlobals.getInstance().requestFocus(null);
    panel.update(0.016f);
  }

  private Object published() {
    return panel.getDynamicValues().get(FormField.LUNAR_PERILUNE_ALT.key());
  }

  private static boolean belongsTo(Spatial spatial, Spatial ancestor) {
    for (Spatial node = spatial; node != null; node = node.getParent()) {
      if (node == ancestor) {
        return true;
      }
    }
    return false;
  }

  private static <T extends Spatial> T first(Node root, Class<T> type) {
    List<T> found = new ArrayList<>();
    root.breadthFirstTraversal(
        spatial -> {
          if (type.isInstance(spatial)) {
            found.add(type.cast(spatial));
          }
        });
    assertTrue(!found.isEmpty(), "no " + type.getSimpleName());
    return found.getFirst();
  }
}
