package com.smousseur.orbitlab.ui.timeline.components;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.jme3.font.BitmapCharacterSet;
import com.simsilica.lemur.Container;
import com.smousseur.orbitlab.app.SimulationClock;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.Tooltip;
import com.smousseur.orbitlab.ui.timeline.TimelineButton;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/** What the five buttons of the time capsule, which wear no word, say under the pointer. */
class TimeButtonTooltipsTest {

  private static final float CAPSULE_HEIGHT = 52f;

  private static HeadlessInterface app;

  private final Container capsule = new Container();
  private final SimulationClock clock = new SimulationClock(AbsoluteDate.J2000_EPOCH);

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @Test
  void theTransportButtonsSayWhatAClickDoes() {
    new TransportControls(capsule, CAPSULE_HEIGHT, 0f, clock);

    assertEquals(List.of("Back 1 min"), ShownTooltips.saidBy(button(0)));
    assertEquals(List.of("Pause"), ShownTooltips.saidBy(button(1)));
    assertEquals(List.of("Forward 1 min"), ShownTooltips.saidBy(button(2)));
  }

  @Test
  void thePlayButtonFollowsTheClock() {
    new TransportControls(capsule, CAPSULE_HEIGHT, 0f, clock);
    TimelineButton play = button(1);
    SimulatedPointer.enter(play);
    capsule.updateLogicalState(Tooltip.DELAY);
    assertEquals(List.of("Pause"), ShownTooltips.under(play));

    clock.setPlaying(false);
    capsule.updateLogicalState(0f);

    assertEquals(List.of("Play"), ShownTooltips.under(play));
  }

  @Test
  void theSpeedButtonsSayTheSpeedAClickSets() {
    SpeedStepper stepper = new SpeedStepper(capsule, CAPSULE_HEIGHT, 200f, delta -> {});
    assertEquals(List.of("Speed -2x"), ShownTooltips.saidBy(button(0)));
    assertEquals(List.of("Speed +2x"), ShownTooltips.saidBy(button(1)));

    stepper.refresh(5);

    assertEquals(List.of("Speed +30x"), ShownTooltips.saidBy(button(0)));
    assertEquals(List.of("Speed +5m/s"), ShownTooltips.saidBy(button(1)));
  }

  @Test
  void theSpeedButtonsSayTheCurrentSpeedWhereAClickChangesNothing() {
    SpeedStepper stepper = new SpeedStepper(capsule, CAPSULE_HEIGHT, 200f, delta -> {});

    stepper.refresh(SpeedStepper.MAX_INDEX);
    assertEquals(List.of("Speed +80d/s"), ShownTooltips.saidBy(button(1)));

    stepper.refresh(SpeedStepper.MIN_INDEX);
    assertEquals(List.of("Speed -80d/s"), ShownTooltips.saidBy(button(0)));
  }

  /** A character its font does not have is not drawn, and nothing tells. */
  @Test
  void everySpeedIsWrittenWithCharactersTheFontHas() {
    SpeedStepper stepper = new SpeedStepper(capsule, CAPSULE_HEIGHT, 200f, delta -> {});
    BitmapCharacterSet font = UiKit.sora(12).getCharSet();

    for (int i = SpeedStepper.MIN_INDEX; i <= SpeedStepper.MAX_INDEX; i++) {
      stepper.refresh(i);
      String said = ShownTooltips.saidBy(button(1)).getFirst();
      said.chars().forEach(c -> assertNotNull(font.getCharacter(c), said + ": " + (char) c));
    }
  }

  /** The buttons are counted from left to right. */
  private TimelineButton button(int index) {
    return capsule.descendantMatches(TimelineButton.class).stream()
        .sorted(Comparator.comparing(button -> button.getLocalTranslation().x))
        .toList()
        .get(index);
  }
}
