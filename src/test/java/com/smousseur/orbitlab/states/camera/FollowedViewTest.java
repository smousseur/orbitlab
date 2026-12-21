package com.smousseur.orbitlab.states.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import org.junit.jupiter.api.Test;

/** The view that follows an object: it turns with it, and glides over what jumps. */
class FollowedViewTest {

  private static final float KM_TO_SOLAR = 1e-6f;
  private static final float FRAME = 1f / 60f;

  private static final LocalHorizon OVER_THE_PAD =
      LocalHorizon.of(Vector3f.UNIT_X, Vector3f.UNIT_Z, LocalHorizon.WORLD);
  private static final LocalHorizon ELSEWHERE =
      LocalHorizon.of(new Vector3f(-1f, 0.2f, 0.3f), Vector3f.UNIT_Y, LocalHorizon.WORLD);

  private final FollowedView view = new FollowedView();

  /** A stack 70 m tall, seated on its point. */
  private static FollowedView.Subject stack(LocalHorizon horizon) {
    return subject("rocket", "stack", horizon, 0f, 0.035f);
  }

  /** What is left of it once its first stage is gone: drawn 55 m higher. */
  private static FollowedView.Subject upperStage(LocalHorizon horizon) {
    return subject("rocket", "upper stage", horizon, 0.055f, 0.0075f);
  }

  private static FollowedView.Subject subject(
      String object, String shape, LocalHorizon horizon, float seatKm, float middleKm) {
    return new FollowedView.Subject(
        object, "Earth", shape, horizon, horizon.up().mult(seatKm), horizon.up().mult(middleKm));
  }

  /** Where the view aims, counted from the point the rocket flies through and not where drawn. */
  private Vector3f aimFromTheFlight(FollowedView.Subject subject) {
    return view.pivot().divide(KM_TO_SOLAR).add(subject.seat());
  }

  @Test
  void theViewAimsAtTheMiddleOfWhatIsDrawn() {
    view.follow(stack(OVER_THE_PAD), FRAME);

    assertClose(OVER_THE_PAD.up().mult(0.035f), view.pivot().divide(KM_TO_SOLAR), 1e-5f);
    assertClose(OVER_THE_PAD.up(), view.horizon().up(), 1e-5f);
  }

  @Test
  void theViewTurnsWithTheRocketAtOnce() {
    view.follow(stack(OVER_THE_PAD), FRAME);
    view.follow(stack(ELSEWHERE), FRAME);

    assertClose(ELSEWHERE.up(), view.horizon().up(), 1e-5f);
    assertClose(ELSEWHERE.up().mult(0.035f), view.pivot().divide(KM_TO_SOLAR), 1e-5f);
  }

  @Test
  void aSeparationMovesNothingOnItsFrame() {
    FollowedView.Subject before = stack(OVER_THE_PAD);
    view.follow(before, FRAME);
    Vector3f aimed = aimFromTheFlight(before);

    FollowedView.Subject after = upperStage(OVER_THE_PAD);
    view.follow(after, 0f);

    assertClose(aimed, aimFromTheFlight(after), 1e-5f);
  }

  @Test
  void aSeparationGlidesForOneSecond() {
    view.follow(stack(OVER_THE_PAD), FRAME);
    FollowedView.Subject after = upperStage(OVER_THE_PAD);

    view.follow(after, 0f);
    view.follow(after, 0.5f);
    float halfway = aimFromTheFlight(after).length();
    view.follow(after, 0.5f);
    float arrived = aimFromTheFlight(after).length();

    assertEquals((0.035f + 0.0625f) / 2f, halfway, 1e-4f);
    assertEquals(0.0625f, arrived, 1e-5f);
  }

  @Test
  void aChangeOfBodyTurnsTheViewInOneSecond() {
    view.follow(inTheArcOf("Earth", OVER_THE_PAD), FRAME);

    FollowedView.Subject inTheMoonsArc = inTheArcOf("Moon", ELSEWHERE);
    view.follow(inTheMoonsArc, 0f);
    assertClose(OVER_THE_PAD.up(), view.horizon().up(), 1e-4f);

    view.follow(inTheMoonsArc, 0.5f);
    float fromTheOld = view.horizon().up().angleBetween(OVER_THE_PAD.up());
    float toTheNew = view.horizon().up().angleBetween(ELSEWHERE.up());
    assertTrue(fromTheOld > 0.3f && toTheNew > 0.3f, "between the two: " + fromTheOld);

    view.follow(inTheMoonsArc, 0.5f);
    assertClose(ELSEWHERE.up(), view.horizon().up(), 1e-4f);
  }

  /** Its nose points where it flies: up and away from the Earth, then down to the Moon. */
  @Test
  void aChangeOfBodyKeepsItInTheMiddleOfTheScreen() {
    view.follow(advancing("Earth", OVER_THE_PAD, new Vector3f(0.4f, 0.9f, 0f)), FRAME);

    FollowedView.Subject inTheMoonsArc =
        advancing("Moon", ELSEWHERE, new Vector3f(0.1f, -0.99f, 0f));
    for (int i = 0; i < 70; i++) {
      view.follow(inTheMoonsArc, FRAME);
      assertClose(inTheMoonsArc.middle(), view.pivot().divide(KM_TO_SOLAR), 1e-5f);
    }
  }

  /** An upper stage seated 55 m ahead of the point it flies through, its nose along its flight. */
  private static FollowedView.Subject advancing(String body, LocalHorizon horizon, Vector3f nose) {
    Vector3f axis = horizon.toWorld(nose.normalize());
    return new FollowedView.Subject(
        "probe", body, "upper stage", horizon, axis.mult(0.055f), axis.mult(0.0075f));
  }

  private static FollowedView.Subject inTheArcOf(String body, LocalHorizon horizon) {
    return new FollowedView.Subject(
        "probe", body, "probe", horizon, new Vector3f(), new Vector3f());
  }

  @Test
  void aGlideIsSmoothWhileTheRocketTurnsFast() {
    view.follow(stack(turned(0)), FRAME);
    Vector3f last = view.horizon().up();
    float largest = 0f;
    // Eight degrees a frame: a low orbit, two hours a second.
    for (int i = 1; i <= 90; i++) {
      view.follow(upperStage(turned(8 * i)), FRAME);
      largest = Math.max(largest, view.horizon().up().angleBetween(last));
      last = view.horizon().up();
    }

    assertTrue(Math.toDegrees(largest) < 8.5, "largest turn " + Math.toDegrees(largest));
    assertClose(turned(8 * 90).up(), last, 1e-4f);
  }

  private static LocalHorizon turned(double degrees) {
    float angle = (float) Math.toRadians(degrees);
    Vector3f up = new Vector3f((float) Math.cos(angle), (float) Math.sin(angle), 0f);
    return LocalHorizon.of(
        up, new Vector3f(-(float) Math.sin(angle), (float) Math.cos(angle), 0f), null);
  }

  @Test
  void whatTheUserMovedAsideStaysAsideAsTheRocketTurns() {
    view.follow(stack(OVER_THE_PAD), FRAME);
    Vector3f aside = OVER_THE_PAD.toWorld(new Vector3f(0.2f, 0.1f, 0f)).mult(KM_TO_SOLAR);
    view.pan(aside);

    view.follow(stack(ELSEWHERE), FRAME);

    Vector3f fromTheMiddle = view.pivot().divide(KM_TO_SOLAR).subtract(ELSEWHERE.up().mult(0.035f));
    assertClose(ELSEWHERE.toWorld(new Vector3f(0.2f, 0.1f, 0f)), fromTheMiddle, 1e-4f);
  }

  @Test
  void anotherObjectIsLookedAtAfresh() {
    view.follow(stack(OVER_THE_PAD), FRAME);
    view.pan(new Vector3f(1e-7f, 0f, 0f));

    view.follow(subject("booster", "booster", ELSEWHERE, 0f, 0.02f), FRAME);

    assertClose(ELSEWHERE.up(), view.horizon().up(), 1e-5f);
    assertClose(ELSEWHERE.up().mult(0.02f), view.pivot().divide(KM_TO_SOLAR), 1e-5f);
  }

  @Test
  void comingBackToAnObjectStartsAfresh() {
    view.follow(stack(OVER_THE_PAD), FRAME);
    view.pan(new Vector3f(1e-7f, 0f, 0f));
    view.stop();

    view.follow(upperStage(ELSEWHERE), FRAME);

    assertClose(ELSEWHERE.up().mult(0.0075f), view.pivot().divide(KM_TO_SOLAR), 1e-5f);
  }

  private static void assertClose(Vector3f expected, Vector3f actual, float tolerance) {
    assertTrue(
        expected.normalize().distance(actual.normalize()) < 1e-3f
            && Math.abs(expected.length() - actual.length()) < tolerance,
        expected + " but was " + actual);
  }
}
