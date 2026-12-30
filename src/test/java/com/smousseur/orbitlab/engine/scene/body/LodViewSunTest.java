package com.smousseur.orbitlab.engine.scene.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.HoverConfig;
import com.smousseur.orbitlab.engine.scene.PlanetRadius;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What a body's view knows of the Sun: the disc drawn at its place, and the light it is under. */
class LodViewSunTest {

  /** The distance of the Earth, in the units of the solar scene. */
  private static final float ONE_AU = 149.6f;

  private static HeadlessInterface app;

  private Node guiNode;
  private LodView sun;
  private Camera camera;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void lookAtTheSunFromTheEarth() {
    guiNode = new Node("gui");
    sun =
        new LodView(
            guiNode,
            new BodyRenderConfig(
                "SUN",
                "Sun",
                ColorRGBA.Yellow,
                PlanetRadius.radiusFor(SolarSystemBody.SUN),
                "models/planets/sun/sun.gltf",
                RenderContext.solar()),
            HoverConfig.defaults(),
            (bucket, model) -> {},
            () -> {},
            null,
            null);
    camera = new Camera(1_280, 720);
    // The field of view the application has beside a rocket.
    camera.setFrustumPerspective(20.8f, 16f / 9f, 0.1f, 50_000f);
    camera.setLocation(new Vector3f(0f, 0f, ONE_AU));
    camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
    nextFrame();
  }

  @Test
  void theMarkerIsNotDrawnWhileTheDiscIs() {
    assertTrue(markerIsDrawn(), "without a disc, the marker is all there is of the Sun");

    sun.setDiscDrawn(true);
    nextFrame();
    assertFalse(markerIsDrawn());

    sun.setDiscDrawn(false);
    nextFrame();
    assertTrue(markerIsDrawn());
  }

  @Test
  void theDiscLeavesNoPlaceToClickWhereTheMarkerWas() {
    MouseEventControl mouse = guiNode.getChild(0).getControl(MouseEventControl.class);
    assertTrue(mouse.isEnabled());

    sun.setDiscDrawn(true);
    nextFrame();

    assertFalse(mouse.isEnabled());
  }

  @Test
  void theLightIsTheOneTheBodyWasGiven() {
    assertTrue(sun.sunlight().isEmpty());

    sun.setOccluder(new Vector3f(384_000f, 0f, 0f), 6_378f, Vector3f.UNIT_X, 0.0047f);

    Sunlight light = sun.sunlight().orElseThrow();
    assertEquals(new Vector3f(384_000f, 0f, 0f), light.occluderPosition());
    assertEquals(6_378f, light.occluderRadius());
    assertEquals(Vector3f.UNIT_X, light.direction());
    assertEquals(0.0047f, light.apparentRadius());
  }

  private void nextFrame() {
    sun.updateScreen(camera, false);
    guiNode.updateLogicalState(0f);
    guiNode.updateGeometricState();
  }

  private boolean markerIsDrawn() {
    return guiNode.getChild(0).getCullHint() != Spatial.CullHint.Always;
  }
}
