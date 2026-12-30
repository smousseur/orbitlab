package com.smousseur.orbitlab.engine.scene.body.lod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.collision.CollisionResults;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.texture.Texture;
import com.simsilica.lemur.Label;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.HoverConfig;
import com.smousseur.orbitlab.engine.scene.body.BodyRenderConfig;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The name an icon shows, when the user hides the names: it goes, the point stays where it was and
 * keeps answering the mouse, and the name comes back while the icon is hovered.
 */
class BillboardIconLabelTest {

  private static final String NAME = "Earth";

  /** How close two positions of the dot must be to count as the same, in pixels. */
  private static final float SAME_PLACE = 0.01f;

  private static HeadlessInterface app;

  private Node guiNode;
  private BillboardIconView icon;
  private Camera camera;
  private Node anchor;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void placeAnIcon() {
    guiNode = new Node("gui");
    icon =
        new BillboardIconView(
            guiNode,
            new BodyRenderConfig(
                "earth",
                NAME,
                ColorRGBA.Blue,
                6_371_000.0,
                "models/planets/earth.gltf",
                RenderContext.planet(SolarSystemBody.EARTH)),
            HoverConfig.defaults(),
            () -> {},
            hovered -> {});
    camera = new Camera(HeadlessInterface.SCREEN_WIDTH, HeadlessInterface.SCREEN_HEIGHT);
    camera.setFrustumPerspective(45f, 16f / 9f, 0.1f, 1000f);
    camera.setLocation(new Vector3f(0f, 0f, 10f));
    camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
    anchor = new Node("anchor");
    anchor.setLocalTranslation(1f, 0.5f, 0f);
    anchor.updateGeometricState();
    place();
  }

  @Test
  void theNameIsShownAtRestByDefault() {
    assertEquals(NAME, name().getText());
  }

  @Test
  void aHiddenNameLeavesTheDotWhereItWas() {
    Vector3f before = dot();

    icon.setLabelShownAtRest(false);
    place();

    assertEquals("", name().getText());
    assertEquals(0f, before.distance(dot()), SAME_PLACE);
  }

  @Test
  void aHiddenNameAnswersNoPointer() {
    Area area = nameArea();
    assertTrue(pointsAnswering(area) > 0, "the shown name answers the pointer to begin with");

    icon.setLabelShownAtRest(false);
    place();

    assertEquals(0, pointsAnswering(area));
  }

  @Test
  void theDotStillAnswersThePointerWithoutItsName() {
    icon.setLabelShownAtRest(false);
    place();

    Vector3f dot = dot();
    CollisionResults results = new CollisionResults();
    guiNode.collideWith(rayAt(dot.x, dot.y), results);
    assertTrue(results.size() > 0);
  }

  @Test
  void theNameComesBackWhileTheIconIsLitAndGoesOnceItIsNot() {
    icon.setLabelShownAtRest(false);

    icon.setHoverIntensity(0.25f);
    assertEquals(NAME, name().getText());

    icon.setHoverIntensity(1f);
    assertEquals(NAME, name().getText());

    icon.setHoverIntensity(0f);
    assertEquals("", name().getText());
  }

  @Test
  void aNameShownAtRestStaysWhateverTheHover() {
    icon.setHoverIntensity(1f);
    icon.setHoverIntensity(0f);

    assertEquals(NAME, name().getText());
  }

  @Test
  void showingTheNamesAgainBringsTheNameBack() {
    icon.setLabelShownAtRest(false);
    icon.setLabelShownAtRest(true);

    assertEquals(NAME, name().getText());
  }

  /** Places the icon and lays it out, as one frame of the application does. */
  private void place() {
    icon.updateScreenPosition(camera, anchor);
    guiNode.updateLogicalState(0f);
    guiNode.updateGeometricState();
  }

  /** The name: the first label of the icon, the second one carrying the dot. */
  private Label name() {
    return labels().getFirst();
  }

  private List<Label> labels() {
    List<Label> labels = new ArrayList<>();
    guiNode.depthFirstTraversal(
        spatial -> {
          if (spatial instanceof Label label) {
            labels.add(label);
          }
        });
    return labels;
  }

  /** The centre of the dot, where the point is drawn. */
  private Vector3f dot() {
    List<Geometry> dots = new ArrayList<>();
    guiNode.depthFirstTraversal(
        spatial -> {
          if (spatial instanceof Geometry geometry
              && !geometry.getName().startsWith(IconEdge.NAME)
              && drawsTheDot(geometry)) {
            dots.add(geometry);
          }
        });
    assertEquals(1, dots.size());
    return dots.getFirst().getWorldBound().getCenter().clone();
  }

  private static boolean drawsTheDot(Geometry geometry) {
    return geometry.getMaterial().getParams().stream()
        .anyMatch(
            param ->
                param.getValue() instanceof Texture texture
                    && texture.getKey() != null
                    && texture.getKey().getName().contains("white-dot"));
  }

  private record Area(float left, float bottom, float right, float top) {}

  private Area nameArea() {
    Label name = name();
    Vector3f top = name.getWorldTranslation();
    Vector3f size = name.getSize();
    assertNotNull(size);
    return new Area(top.x, top.y - size.y, top.x + size.x, top.y);
  }

  /** How many points of an area, one pixel apart, a ray from the screen meets the icon at. */
  private int pointsAnswering(Area area) {
    int answering = 0;
    int columns = (int) (area.right() - area.left());
    int rows = (int) (area.top() - area.bottom());
    for (int i = 0; i <= columns; i++) {
      for (int j = 0; j <= rows; j++) {
        CollisionResults results = new CollisionResults();
        guiNode.collideWith(rayAt(area.left() + i, area.bottom() + j), results);
        if (results.size() > 0) {
          answering++;
        }
      }
    }
    return answering;
  }

  private static Ray rayAt(float x, float y) {
    return new Ray(new Vector3f(x, y, 1000f), new Vector3f(0f, 0f, -1f));
  }
}
