package com.smousseur.orbitlab.engine.scene.body.lod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.bounding.BoundingBox;
import com.jme3.collision.CollisionResults;
import com.jme3.font.BitmapText;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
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
 * The dark edge of an icon, without which neither its name nor its ring can be read over the sky of
 * the Earth by day: a pixel around both, behind them, and following whatever the hover does to
 * them.
 */
class BillboardIconEdgeTest {

  private static final float TOLERANCE = 0.01f;

  private static HeadlessInterface app;

  private Node guiNode;
  private BillboardIconView icon;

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
                "Earth",
                ColorRGBA.Blue,
                6_371_000.0,
                "models/planets/earth.gltf",
                RenderContext.planet(SolarSystemBody.EARTH)),
            HoverConfig.defaults(),
            () -> {},
            hovered -> {});
    Camera camera = new Camera(HeadlessInterface.SCREEN_WIDTH, HeadlessInterface.SCREEN_HEIGHT);
    camera.setFrustumPerspective(45f, 16f / 9f, 0.1f, 1000f);
    camera.setLocation(new Vector3f(0f, 0f, 10f));
    camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
    Node anchor = new Node("anchor");
    anchor.updateGeometricState();
    icon.updateScreenPosition(camera, anchor);
    nextFrame();
  }

  @Test
  void theEdgeGoesAPixelAroundTheNameAndTheRing() {
    assertIsAPixelAround(name(), edges().get(0));
    assertIsAPixelAround(ring(), edges().get(1));
  }

  @Test
  void theEdgeIsDark() {
    assertEquals(2, edges().size());
    for (Geometry edge : edges()) {
      ColorRGBA dark = colorOf(edge);
      assertTrue(Math.max(dark.r, Math.max(dark.g, dark.b)) < 0.05f, "not dark: " + dark);
    }
  }

  @Test
  void theEdgeIsBehindTheNamesAndTheRingsOfAllIcons() {
    assertEquals(2, edges().size());
    for (Geometry edge : edges()) {
      assertTrue(edge.getWorldTranslation().z < name().getWorldTranslation().z);
      assertTrue(edge.getWorldTranslation().z < ring().getWorldTranslation().z);
    }
  }

  @Test
  void theEdgeGrowsWithTheRing() {
    float atRest = boxOf(ring()).getXExtent();

    icon.setHoverIntensity(1f);
    nextFrame();

    assertTrue(boxOf(ring()).getXExtent() > atRest + 1f, "the ring has grown to begin with");
    assertIsAPixelAround(name(), edges().get(0));
    assertIsAPixelAround(ring(), edges().get(1));
  }

  @Test
  void aHiddenNameHasNoEdgeUntilItComesBack() {
    icon.setLabelShownAtRest(false);
    nextFrame();
    assertEquals(1, edges().size());
    assertIsAPixelAround(ring(), edges().get(0));

    icon.setHoverIntensity(0.5f);
    nextFrame();
    assertEquals(2, edges().size());
    assertIsAPixelAround(name(), edges().get(0));
  }

  @Test
  void theEdgeFadesWithItsIcon() {
    float atRest = colorOf(edges().get(0)).a;

    icon.setHoverDim(0.35f);

    assertEquals(2, edges().size());
    for (Geometry edge : edges()) {
      assertEquals(0.35f * atRest, colorOf(edge).a, 1e-6f);
    }
  }

  /** The pointer reaches what is hovered and clicked today, no more. */
  @Test
  void theEdgeAnswersNoPointer() {
    BoundingBox ring = boxOf(ring());
    float beside = ring.getCenter().x + ring.getXExtent() + 0.5f;

    CollisionResults results = new CollisionResults();
    guiNode.collideWith(
        new Ray(new Vector3f(beside, ring.getCenter().y, 1000f), new Vector3f(0f, 0f, -1f)),
        results);

    assertEquals(0, results.size());
  }

  private void nextFrame() {
    guiNode.updateLogicalState(0f);
    guiNode.updateGeometricState();
  }

  private static void assertIsAPixelAround(Geometry drawn, Geometry edge) {
    BoundingBox inside = boxOf(drawn);
    BoundingBox around = boxOf(edge);
    assertEquals(inside.getXExtent() + 1f, around.getXExtent(), TOLERANCE);
    assertEquals(inside.getYExtent() + 1f, around.getYExtent(), TOLERANCE);
    assertEquals(inside.getCenter().x, around.getCenter().x, TOLERANCE);
    assertEquals(inside.getCenter().y, around.getCenter().y, TOLERANCE);
  }

  private static BoundingBox boxOf(Geometry geometry) {
    return (BoundingBox) geometry.getWorldBound();
  }

  private static ColorRGBA colorOf(Geometry geometry) {
    return geometry.getMaterial().getParamValue("Color");
  }

  /** The edges, from the top of the icon to its foot: the one of the name if any, the ring's. */
  private List<Geometry> edges() {
    return drawn(true);
  }

  private Geometry name() {
    return drawn(false).stream().filter(g -> g.getParent() instanceof BitmapText).findFirst().get();
  }

  private Geometry ring() {
    return drawn(false).stream()
        .filter(g -> !(g.getParent() instanceof BitmapText))
        .findFirst()
        .get();
  }

  private List<Geometry> drawn(boolean edges) {
    List<Geometry> found = new ArrayList<>();
    guiNode.depthFirstTraversal(
        spatial -> {
          if (spatial instanceof Geometry geometry
              && geometry.getTriangleCount() > 0
              && edges == geometry.getName().startsWith(IconEdge.NAME)) {
            found.add(geometry);
          }
        });
    return found;
  }
}
