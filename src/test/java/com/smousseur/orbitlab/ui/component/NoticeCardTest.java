package com.smousseur.orbitlab.ui.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.component.NoticeCard.Content;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A notice card: as tall as what it says, its title on one line, and "Watch" when it has one. */
class NoticeCardTest {

  private static final String ONE_LINE = "not found";
  private static final String TWO_LINES = "Cannot write workspace 'Tuesday': a file is in the way";
  private static final String MANY_LINES =
      "Cannot read workspace 'broken': Unrecognized token 'not': was expecting JSON, a String,"
          + " a Number, an Array, an Object or a token 'null', 'true' or 'false' at line 1,"
          + " column 4 of a file that is no workspace at all and never was one";

  private static HeadlessInterface app;

  private final AtomicInteger closed = new AtomicInteger();
  private final AtomicInteger watched = new AtomicInteger();

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @Test
  void aFailureIsAsTallAsItsReason() {
    assertEquals(62f, card(Content.failed("LEO-001", ONE_LINE)).getSize().y);
    assertEquals(77f, card(Content.failed("LEO-001", TWO_LINES)).getSize().y);
    assertEquals(92f, card(Content.failed("LEO-001", MANY_LINES)).getSize().y);
  }

  @Test
  void aReasonTakesThreeLinesAtMost() {
    NoticeCard card = card(Content.failed("LEO-001", MANY_LINES));

    List<String> reason = texts(card).subList(1, texts(card).size());
    assertEquals(3, reason.size());
    assertTrue(reason.getLast().endsWith(TextFit.MARK), reason::toString);
  }

  @Test
  void aSuccessHoldsItsTitleAndWatch() {
    NoticeCard card = card(Content.ready("LEO-001"));

    assertEquals(75f, card.getSize().y);
    assertEquals(List.of("LEO-001 is ready"), texts(card));
    assertTrue(watch(card).isEnabled());
  }

  @Test
  void everyCardIsAsWideAsTheOthers() {
    String longName = "A mission name far too long for the title of any card to hold on one line";

    assertEquals(NoticeCard.WIDTH, card(Content.ready(longName)).getSize().x);
    assertEquals(NoticeCard.WIDTH, card(Content.failed(longName, MANY_LINES)).getSize().x);
  }

  /** What the title says of the mission stays whole: the name is what gives way. */
  @Test
  void aLongNameIsCutBeforeWhatTheTitleSays() {
    NoticeCard card =
        card(Content.ready("A mission name far too long for the title of any card to hold"));

    Label title =
        card.descendantMatches(Label.class).stream()
            .filter(label -> label.getText().endsWith(" is ready"))
            .findFirst()
            .orElseThrow();
    assertTrue(title.getText().endsWith("... is ready"), title.getText());
    assertTrue(title.getPreferredSize().x <= NoticeCard.TITLE_ROOM, title.getText());
  }

  @Test
  void watchRunsItsActionOnlyWhileEnabled() {
    NoticeCard card = card(Content.ready("LEO-001"));

    watch(card).click();
    card.setWatchEnabled(false);
    watch(card).click();

    assertEquals(1, watched.get());
    assertFalse(watch(card).isEnabled());
  }

  @Test
  void aFailureHasNoWatch() {
    assertTrue(card(Content.failed("LEO-001", ONE_LINE)).descendantMatches(Button.class).isEmpty());
  }

  private NoticeCard card(Content content) {
    return new NoticeCard(content, closed::incrementAndGet, watched::incrementAndGet);
  }

  private static List<String> texts(NoticeCard card) {
    return card.descendantMatches(Label.class).stream()
        .filter(label -> !(label instanceof Button))
        .map(Label::getText)
        .toList();
  }

  private static Button watch(NoticeCard card) {
    return card.descendantMatches(Button.class).getFirst();
  }
}
