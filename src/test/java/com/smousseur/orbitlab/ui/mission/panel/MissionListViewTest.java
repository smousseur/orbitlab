package com.smousseur.orbitlab.ui.mission.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.jme3.bounding.BoundingBox;
import com.jme3.font.BitmapText;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.texture.Image;
import com.jme3.texture.image.ImageRaster;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Where the titles of the list stand, against what they name in a row, and what an empty list shows
 * instead of them.
 */
class MissionListViewTest {

  private static HeadlessInterface app;

  private final Node screen = new Node("screen");
  private final MissionListView list = new MissionListView(720f, 440f);

  @BeforeAll
  static void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  private MissionEntry mission;

  @BeforeEach
  void listAMission() {
    Map<String, Object> form =
        Map.of(
            "MISSION_NAME", "Coastal imager",
            "LAUNCH_SITE_NAME", "Kourou - French Guiana",
            "LAUNCH_SITE_LAT", 5.236,
            "LAUNCH_SITE_LONG", -52.769,
            "LAUNCH_SITE_ALT", 14d,
            "LAUNCHER_TYPE", "FALCON_HEAVY",
            "PAYLOAD_TYPE", "EARTH_OBS_SAT",
            "PAYLOAD_MASS", 10_000d,
            "LEO_PERIGEE_ALT", 400d,
            "LEO_APOGEE_ALT", 400d);
    mission = new MissionEntry(MissionFactory.specFromWizardValues(form, MissionType.LEO));
    screen.attachChild(list.getNode());
    show(List.of(mission));
  }

  @Test
  void everyTitleStartsWhereItsColumnDoes() {
    assertEquals(left(label("Coastal imager")), left(label("NAME")), 1f);
    assertEquals(left(label("LEO")), left(label("TYPE")), 1f);
    assertEquals(left(label("DRAFT")), left(label("STATUS")), 1f);
    assertEquals(inkLeft(pencil()), left(label("ACTIONS")), 1f);
  }

  @Test
  void anEmptyListOnlyNamesTheNextStep() {
    show(List.of());

    assertEquals(List.of("+ New mission", "No missions yet", "Create your first mission"), texts());
    for (String sentence : List.of("No missions yet", "Create your first mission")) {
      assertEquals(middle(list.getNode()), middle(text(sentence)), 1f, sentence);
    }
  }

  @Test
  void theTitlesComeBackWithTheFirstMission() {
    float before = left(label("NAME"));
    float top = top(label("Coastal imager"));

    show(List.of());
    show(List.of(mission));

    assertEquals(before, left(label("NAME")));
    assertEquals(top, top(label("Coastal imager")));
    assertFalse(texts().contains("No missions yet"), () -> "shown: " + texts());
  }

  @Test
  void newMissionIsTheMainActionOfAnEmptyListOnly() {
    assertEquals(0f, inside(label("+ New mission")).a);

    show(List.of());
    assertEquals(FormStyles.ACTION, inside(label("+ New mission")));

    show(List.of(mission));
    assertEquals(0f, inside(label("+ New mission")).a);
  }

  @Test
  void newMissionAnswersWhateverItsLook() {
    int[] asked = {0};
    list.setOnNewMission(() -> asked[0]++);

    SimulatedPointer.click(label("+ New mission"));
    show(List.of());
    SimulatedPointer.click(label("+ New mission"));

    assertEquals(2, asked[0]);
  }

  private void show(List<MissionEntry> entries) {
    list.refresh(entries, null);
    screen.updateLogicalState(0.016f);
    screen.updateGeometricState();
  }

  private List<String> texts() {
    return screen.descendantMatches(Label.class).stream().map(Label::getText).toList();
  }

  /** The colour a button is filled with. */
  private static ColorRGBA inside(Label button) {
    return ((TbtQuadBackgroundComponent) button.getBorder()).getColor();
  }

  /** The letters of a sentence, without the box they are centred in. */
  private BitmapText text(String sentence) {
    return screen.descendantMatches(BitmapText.class).stream()
        .filter(text -> sentence.equals(text.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("nothing reads " + sentence));
  }

  private static float middle(Spatial element) {
    return element.getWorldBound().getCenter().x;
  }

  private static float top(Spatial element) {
    BoundingBox box = (BoundingBox) element.getWorldBound();
    return box.getCenter().y + box.getYExtent();
  }

  private Label label(String text) {
    return screen.descendantMatches(Label.class).stream()
        .filter(label -> text.equals(label.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no label reads " + text));
  }

  private Panel pencil() {
    return screen.descendantMatches(Panel.class).stream()
        .filter(
            panel ->
                panel.getBackground() instanceof QuadBackgroundComponent skin
                    && skin.getTexture() != null
                    && "icon-action-edit-white"
                        .equals(HeadlessInterface.drawing(skin.getTexture())))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no pencil in the row"));
  }

  /** The left edge of the pencil itself, past what its image leaves empty. */
  private static float inkLeft(Panel pencil) {
    Image image = ((QuadBackgroundComponent) pencil.getBackground()).getTexture().getImage();
    ImageRaster raster = ImageRaster.create(image);
    int column = 0;
    while (isEmpty(raster, column)) {
      column++;
    }
    return left(pencil) + column * pencil.getSize().x / raster.getWidth();
  }

  private static boolean isEmpty(ImageRaster raster, int column) {
    for (int y = 0; y < raster.getHeight(); y++) {
      if (raster.getPixel(column, y).a > 0f) {
        return false;
      }
    }
    return true;
  }

  /** The left edge of what an element draws. */
  private static float left(Spatial element) {
    BoundingBox box = (BoundingBox) element.getWorldBound();
    return box.getCenter().x - box.getXExtent();
  }
}
