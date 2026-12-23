package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.HoverConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A mission's trace under the hover: lit as an orbit is, dimmed with the squares it carries. */
class MissionTraceHoverTest {

  private static final float TOLERANCE = 1e-6f;

  private MissionTrajectoryRenderer trace;
  private Geometry squares;

  @BeforeAll
  static void initAssetFactory() {
    try {
      AssetFactory.init(new DesktopAssetManager(true));
    } catch (OrbitlabException alreadyInitialized) {
      // Another test class got there first: its asset manager serves just as well.
    }
  }

  @BeforeEach
  void setUp() {
    Node near = new Node("near");
    trace = new MissionTrajectoryRenderer("m", ColorRGBA.Orange, HoverConfig.defaults());
    trace.initialize(near);
    squares = (Geometry) near.getChild("MissionPhaseNodes-m");
  }

  @Test
  void aLitTraceShowsTheHaloOfALitOrbit() {
    trace.setHoverLook(1f, 1f);

    Material ribbon = trace.geometry().getMaterial();
    assertEquals(2.5f, ribbon.<Float>getParamValue("WidthPx"), TOLERANCE);
    assertEquals(0.35f, ribbon.<Float>getParamValue("CoreWhite"), TOLERANCE);
    assertEquals(0.36f, ribbon.<Float>getParamValue("HaloAlpha"), TOLERANCE);
    assertEquals(1f, alphaOf(trace.geometry()), TOLERANCE);
  }

  @Test
  void aDimmedTraceTakesItsSquaresWithIt() {
    trace.setHoverLook(0f, 0.35f);

    assertEquals(0.35f, alphaOf(trace.geometry()), TOLERANCE);
    assertEquals(0.35f, alphaOf(squares), TOLERANCE);
    assertEquals(BlendMode.Alpha, blendOf(squares), "an opaque square would not show its dimming");
    assertEquals(Bucket.Transparent, squares.getLocalQueueBucket());
  }

  @Test
  void theSquaresAreOpaqueAgainOnceNothingIsHovered() {
    BlendMode blend = blendOf(squares);
    Bucket bucket = squares.getLocalQueueBucket();

    trace.setHoverLook(0f, 0.35f);
    trace.setHoverLook(0f, 1f);

    assertEquals(1f, alphaOf(squares), TOLERANCE);
    assertEquals(blend, blendOf(squares));
    assertEquals(bucket, squares.getLocalQueueBucket());
  }

  /** The hover never brings back a trace that is fading out after a landing. */
  @Test
  void theFadeAfterALandingAndTheDimmingAddUp() {
    trace.setOpacity(0.5f);
    trace.setHoverLook(0f, 0.35f);
    assertEquals(0.175f, alphaOf(trace.geometry()), TOLERANCE);

    trace.setHoverLook(1f, 1f);
    assertEquals(0.5f, alphaOf(trace.geometry()), TOLERANCE);
  }

  private static float alphaOf(Geometry geometry) {
    return geometry.getMaterial().<ColorRGBA>getParamValue("Color").a;
  }

  private static BlendMode blendOf(Geometry geometry) {
    return geometry.getMaterial().getAdditionalRenderState().getBlendMode();
  }
}
