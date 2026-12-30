package com.smousseur.orbitlab.engine.scene.body.lod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.bounding.BoundingBox;
import com.jme3.font.BitmapText;
import com.jme3.math.ColorRGBA;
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

/** The ring of an icon: centred on the body, and wide enough for the disc drawn under it. */
class BillboardIconRingTest {

  private static final float HALF_A_PIXEL = 0.5f;

  /** The hole of the ring against the whole of its picture: 54 pixels of the 64 of white-dot. */
  private static final float HOLE = 54f / 64f;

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
                "sun",
                "Sun",
                ColorRGBA.Yellow,
                696_000_000.0,
                "models/planets/sun.gltf",
                RenderContext.planet(SolarSystemBody.SUN)),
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
    nextFrame();
  }

  @Test
  void theRingIsCentredOnTheBody() {
    assertRingIsOnTheBody();

    icon.setLabelShownAtRest(false);
    nextFrame();
    assertRingIsOnTheBody();

    icon.setHoverIntensity(1f);
    nextFrame();
    assertRingIsOnTheBody();
  }

  @Test
  void theRingGoesAroundADiscThatIsWiderThanItself() {
    icon.goAround(9.2f);
    nextFrame();

    float hole = boxOf(ring()).getXExtent() * HOLE;
    assertTrue(hole >= 9.2f + 1.5f, "the ring touches the disc: " + hole);
    assertTrue(hole <= 9.2f + 3f, "the ring is lost around the disc: " + hole);
    assertRingIsOnTheBody();
  }

  @Test
  void theRingKeepsItsSizeAroundASmallDiscAndTakesItBackOnceThereIsNone() {
    float atRest = boxOf(ring()).getXExtent();

    icon.goAround(3.5f);
    nextFrame();
    assertEquals(atRest, boxOf(ring()).getXExtent());

    icon.goAround(9.2f);
    nextFrame();
    icon.goAround(0f);
    nextFrame();
    assertEquals(atRest, boxOf(ring()).getXExtent());
  }

  @Test
  void theRingGrowsUnderThePointerByAsMuchAroundADisc() {
    float atRest = boxOf(ring()).getXExtent();
    icon.setHoverIntensity(1f);
    nextFrame();
    float growth = boxOf(ring()).getXExtent() - atRest;

    icon.goAround(9.2f);
    nextFrame();
    float lit = boxOf(ring()).getXExtent();
    icon.setHoverIntensity(0f);
    nextFrame();

    assertTrue(growth > 1f, "the ring grows to begin with");
    assertEquals(growth, lit - boxOf(ring()).getXExtent(), 1e-3f);
  }

  @Test
  void theRingKeepsItsColorWhenItGrows() {
    icon.setHoverDim(0.4f);
    nextFrame();
    ColorRGBA before = colorOf(ring());

    icon.goAround(9.2f);
    nextFrame();

    assertEquals(before, colorOf(ring()));
  }

  private static ColorRGBA colorOf(Geometry geometry) {
    return geometry.getMaterial().<ColorRGBA>getParamValue("Color").clone();
  }

  @Test
  void theNameAndTheEdgeFollowTheRing() {
    icon.goAround(9.2f);
    nextFrame();

    BoundingBox ring = boxOf(ring());
    BoundingBox name = boxOf(name());
    assertTrue(
        name.getCenter().y - name.getYExtent() >= ring.getCenter().y + ring.getYExtent() - 1f,
        "the ring runs through the name");
    assertEquals(ring.getXExtent() + 1f, boxOf(edges().get(1)).getXExtent(), 0.01f);
  }

  private void assertRingIsOnTheBody() {
    Vector3f body = camera.getScreenCoordinates(anchor.getWorldTranslation());
    Vector3f ring = boxOf(ring()).getCenter();
    assertEquals(body.x, ring.x, HALF_A_PIXEL);
    assertEquals(body.y, ring.y, HALF_A_PIXEL);
  }

  private void nextFrame() {
    icon.updateScreenPosition(camera, anchor);
    guiNode.updateLogicalState(0f);
    guiNode.updateGeometricState();
  }

  private static BoundingBox boxOf(Geometry geometry) {
    return (BoundingBox) geometry.getWorldBound();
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

  private List<Geometry> edges() {
    return drawn(true);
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
