package com.smousseur.orbitlab.engine.scene.atmosphere;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.scene.GlobeShape;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The colour the Sun lights a rocket with, from the pad at noon to an orbit at sunrise. */
class AirSunColourTest {

  private static final GlobeShape EARTH = GlobeShape.of(SolarSystemBody.EARTH);

  /** How far the Sun is moved from one colour to the next, in degrees. */
  private static final double STEP = 0.01;

  private static Air air;

  @BeforeAll
  static void prepareTheAir() {
    air = new Air(AirModel.of(SolarSystemBody.EARTH).orElseThrow(), EARTH, 1f);
  }

  @Test
  void itIsWhiteUnderAHighSunAndOverTheAir() {
    assertWhite(colour(0.0, 90.0), 0.01f);
    assertWhite(colour(400.0, 5.0), 0f);
    assertWhite(colour(400.0, -10.0), 0f);
  }

  /** Against the same light summed along the ray in 2 000 steps, without a table. */
  @Test
  void onThePadItIsGoldenWithTheSunAtFiveDegreesAndRedAtOne() {
    assertColour(new Vector3f(0.760f, 0.532f, 0.294f), colour(0.05, 10.0));
    assertColour(new Vector3f(0.581f, 0.290f, 0.085f), colour(0.05, 5.0));
    assertColour(new Vector3f(0.244f, 0.046f, 0.001f), colour(0.05, 1.0));
    assertColour(new Vector3f(0.116f, 0.011f, 0.000f), colour(0.05, 0.0));
  }

  @Test
  void itHasAlmostGoneThirtyKilometresUp() {
    assertColour(new Vector3f(0.658f, 0.345f, 0.195f), colour(10.0, 1.0));
    assertColour(new Vector3f(0.968f, 0.890f, 0.890f), colour(30.0, 1.0));
    assertWhite(colour(50.0, 0.0), 0.005f);
  }

  @Test
  void itReddensWithoutAJumpAsTheSunSetsAndStaysAsItIsOnceItHasSet() {
    for (double height : new double[] {0.0, 10.0, 99.0, 101.0, 400.0}) {
      Vector3f before = colour(height, 90.0);
      for (double elevation = 90.0 - STEP; elevation > -40.0; elevation -= STEP) {
        Vector3f now = colour(height, elevation);
        String when = height + " km up, the Sun at " + elevation;
        assertTrue(now.x <= before.x + 2e-3f, when);
        assertTrue(before.distance(now) < 0.05f, when + ", from " + before + " to " + now);
        before = now;
        if (hidden(height, elevation - STEP)) {
          assertEquals(0f, now.distance(colour(height, elevation - 1.0)), 0.05f, when);
          break;
        }
      }
    }
  }

  /** A satellite sees the Sun rise through the air, which starts long before it is on its level. */
  @Test
  void inOrbitItIsRedWhenTheSunComesThroughTheLowerAir() {
    double height = 400.0;
    double horizon = -Math.toDegrees(Math.acos(EARTH.equatorialRadius() / (radius() + height)));

    Vector3f red = colour(height, horizon + 0.1);
    assertTrue(red.x > 1.5f * red.y && red.y > red.z, "at sunrise " + red);
    assertWhite(colour(height, horizon + 3.0), 0f);
  }

  /** The ozone takes the green of a ray that grazes it and leaves the blue: a pink satellite. */
  @Test
  void itIsNeverPink() {
    for (double height : new double[] {0.0, 10.0, 30.0, 60.0, 400.0, 2_000.0}) {
      for (double elevation = 90.0; !hidden(height, elevation); elevation -= STEP) {
        Vector3f colour = colour(height, elevation);
        String when = height + " km up, the Sun at " + elevation + ": " + colour;
        assertTrue(colour.z <= colour.y && colour.y <= colour.x, when);
      }
    }
  }

  @Test
  void theTopOfTheAirIsCrossedWithoutAJump() {
    for (double elevation : new double[] {-9.0, -5.0, 0.0, 5.0}) {
      assertEquals(
          0f, colour(99.99, elevation).distance(colour(100.01, elevation)), 0.02f, "" + elevation);
    }
  }

  /** A capsule that has come down lies at sea level, give or take the rounding of its place. */
  @Test
  void aCraftOnTheGroundHasTheColourOfTheGround() {
    for (double elevation : new double[] {60.0, 5.0, 0.0, -3.0}) {
      Vector3f ground = colour(0.0, elevation);
      Vector3f buried = colour(-0.05, elevation);
      assertEquals(0f, buried.distance(ground), 0.01f, ground + " then " + buried);
    }
  }

  /** The poles are 21 km closer to the centre: taken for a sphere, a pad there would be buried. */
  @Test
  void aPadNearThePoleIsOnTheGroundToo() {
    Vector3f pole = new Vector3f(0f, (float) (EARTH.polarRadius() + 30.0), 0f);
    float sine = (float) Math.sin(Math.toRadians(1.0));
    Vector3f low = new Vector3f((float) Math.sqrt(1.0 - sine * sine), sine, 0f);

    assertEquals(0f, air.sunColour(pole, low).distance(colour(30.0, 1.0)), 0.01f);
  }

  private static double radius() {
    return EARTH.equatorialRadius();
  }

  private static boolean hidden(double height, double elevation) {
    double dip = Math.toDegrees(Math.acos(radius() / (radius() + height)));
    return elevation < -dip;
  }

  /** On the equator, the Sun at a height over the horizontal, in degrees. */
  private static Vector3f colour(double height, double elevation) {
    double angle = Math.toRadians(elevation);
    return air.sunColour(
        new Vector3f((float) (radius() + height), 0f, 0f),
        new Vector3f((float) Math.sin(angle), 0f, (float) Math.cos(angle)));
  }

  private static void assertColour(Vector3f expected, Vector3f colour) {
    assertEquals(0f, colour.distance(expected), 0.005f, "expected " + expected + ", got " + colour);
  }

  private static void assertWhite(Vector3f colour, float tolerance) {
    assertEquals(0f, colour.distance(new Vector3f(1f, 1f, 1f)), tolerance, "got " + colour);
  }
}
