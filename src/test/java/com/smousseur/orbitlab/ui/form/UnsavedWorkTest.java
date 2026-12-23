package com.smousseur.orbitlab.ui.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Test;

/** What is said of the missions about to be left, and what gives way when it is too long. */
class UnsavedWorkTest {

  private static final ToDoubleFunction<String> SIX_PIXELS_A_CHAR = text -> 6.0 * text.length();

  @Test
  void theQuestionNamesTheWorkspaceLeftAndTheOneOpened() {
    assertEquals("Save \"w1\" before quitting?", question(work("w1", null), 412f));
    assertEquals("Save your missions before quitting?", question(work(null, null), 412f));
    assertEquals(
        "Save \"w1\" before opening \"leo-moon\"?", question(work("w1", "leo-moon"), 412f));
    assertEquals(
        "Save your missions before opening \"leo-moon\"?", question(work(null, "leo-moon"), 412f));
  }

  /** Forty characters of room, of which the words of the question take twenty-six. */
  @Test
  void twoLongNamesAreCutAndTheWordsKept() {
    assertEquals(
        "Save \"abcd...\" before opening \"nopq...\"?",
        question(work("abcdefghijklm", "nopqrstuvwxyz"), 240f));
  }

  @Test
  void aShortNameLeavesItsRoomToTheOther() {
    assertEquals(
        "Save \"w1\" before opening \"nopqrstuv...\"?",
        question(work("w1", "nopqrstuvwxyz"), 240f));
    assertEquals(
        "Save \"abcdefghi...\" before opening \"w1\"?",
        question(work("abcdefghijklm", "w1"), 240f));
  }

  @Test
  void theDetailNamesTheMissionsAndCountsTheComputations() {
    assertEquals("Not saved: Alpha, Bravo", detail(List.of("Alpha", "Bravo"), 0, 412f));
    assertEquals("1 computation will stop", detail(List.of(), 1, 412f));
    assertEquals("Not saved: Alpha - 2 computations will stop", detail(List.of("Alpha"), 2, 412f));
  }

  @Test
  void theMissionsGiveWayBeforeTheComputations() {
    assertEquals(
        "Not saved: Al... - 2 computations will stop",
        detail(List.of("Alpha", "Bravo", "Charlie"), 2, 6f * 43));
  }

  @Test
  void nothingIsLostWithoutAMissionToSaveNorAComputation() {
    assertTrue(new UnsavedWork("w1", null, List.of(), 0).isNone());
    assertFalse(new UnsavedWork("w1", null, List.of("Alpha"), 0).isNone());
    assertFalse(new UnsavedWork("w1", null, List.of(), 1).isNone());
  }

  private static UnsavedWork work(String workspace, String opening) {
    return new UnsavedWork(workspace, opening, List.of("Alpha"), 0);
  }

  private static String question(UnsavedWork work, float room) {
    return work.question(room, SIX_PIXELS_A_CHAR);
  }

  private static String detail(List<String> missions, int computations, float room) {
    return new UnsavedWork("w1", null, missions, computations).detail(room, SIX_PIXELS_A_CHAR);
  }
}
