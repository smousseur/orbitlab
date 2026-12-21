package com.smousseur.orbitlab.ui.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Which notices are on screen, which wait, and how long a passing one stays. */
class NoticeQueueTest {

  private final NoticeQueue<String> queue = new NoticeQueue<>();

  @Test
  void showsThreeAtMostAndKeepsTheOthersWaiting() {
    queue.add("one", null, true);
    queue.add("two", null, true);
    queue.add("three", null, true);
    queue.add("four", null, true);

    assertEquals(List.of("one", "two", "three"), shown());
    assertEquals(1, queue.waitingCount());
  }

  @Test
  void aWaitingNoticeEntersAsSoonAsAPlaceIsFree() {
    long first = queue.add("one", null, true);
    queue.add("two", null, true);
    queue.add("three", null, true);
    queue.add("four", null, true);

    assertTrue(queue.dismiss(first));

    assertEquals(List.of("two", "three", "four"), shown());
    assertEquals(0, queue.waitingCount());
  }

  @Test
  void aPassingNoticeLeavesAfterEightSeconds() {
    queue.add("ready", null, false);

    queue.advance(NoticeQueue.PASSING_SECONDS - 0.1f, Set.of());
    assertEquals(List.of("ready"), shown());

    queue.advance(0.2f, Set.of());
    assertEquals(List.of(), shown());
  }

  @Test
  void thePointerOnANoticeStopsItsCountdown() {
    long ready = queue.add("ready", null, false);

    queue.advance(NoticeQueue.PASSING_SECONDS - 1f, Set.of());
    queue.advance(60f, Set.of(ready));
    assertEquals(List.of("ready"), shown());

    queue.advance(1.1f, Set.of());
    assertEquals(List.of(), shown());
  }

  @Test
  void aLastingNoticeStaysUntilItIsDismissed() {
    long failed = queue.add("failed", null, true);

    queue.advance(3600f, Set.of());
    assertEquals(List.of("failed"), shown());

    queue.dismiss(failed);
    assertEquals(List.of(), shown());
  }

  /** Its eight seconds are those it is seen for, not those it waited. */
  @Test
  void aWaitingNoticeCountsFromWhenItIsShown() {
    long one = queue.add("one", null, true);
    queue.add("two", null, true);
    queue.add("three", null, true);
    queue.add("ready", null, false);

    queue.advance(60f, Set.of());
    queue.dismiss(one);
    queue.advance(NoticeQueue.PASSING_SECONDS - 0.1f, Set.of());

    assertTrue(shown().contains("ready"));
  }

  @Test
  void removingAnOwnerTakesItsNoticesShownAndWaiting() {
    Object gone = new Object();
    Object kept = new Object();
    queue.add("gone failed", gone, true);
    queue.add("kept failed", kept, true);
    queue.add("third", null, true);
    queue.add("gone ready", gone, false);

    queue.removeOwnedBy(gone);

    assertEquals(List.of("kept failed", "third"), shown());
    assertEquals(0, queue.waitingCount());
  }

  @Test
  void dismissingANoticeNoLongerShownDoesNothing() {
    long ready = queue.add("ready", null, false);
    queue.advance(NoticeQueue.PASSING_SECONDS + 1f, Set.of());

    assertFalse(queue.dismiss(ready));
  }

  /** The newest is drawn at the bottom of the stack, the oldest on top. */
  @Test
  void listsTheShownNoticesFromTheOldest() {
    queue.add("old", null, true);
    queue.add("new", null, true);

    List<NoticeQueue.Notice<String>> notices = queue.shown();
    assertTrue(notices.getFirst().id() < notices.getLast().id());
    assertEquals(List.of("old", "new"), shown());
  }

  private List<String> shown() {
    return queue.shown().stream().map(NoticeQueue.Notice::content).toList();
  }
}
