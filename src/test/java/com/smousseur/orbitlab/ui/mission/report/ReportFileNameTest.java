package com.smousseur.orbitlab.ui.mission.report;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The name of the file a mission of any name is reported in. */
class ReportFileNameTest {

  private static final LocalDateTime COMPUTED = LocalDateTime.of(2026, 12, 29, 14, 32, 5);
  private static final String DATE = "_2026-12-29_14-32-05.html";

  @ParameterizedTest
  @CsvSource({
    "LEO-001, LEO-001",
    "Coastal imager 2, Coastal imager 2",
    "../../passwd, ..-..-passwd",
    "a\\b/c:d*e?f\"g<h>i|j, a-b-c-d-e-f-g-h-i-j",
    "Rel\u00e8ve d'\u00e9t\u00e9, Rel-ve d'-t-",
    "\uD83D\uDE80 one, - one",
    "'  spaced  ', spaced"
  })
  void aCharacterAFileNameCannotHoldBecomesADash(String mission, String file) {
    assertEquals(file + DATE, ReportFileName.of(mission, COMPUTED));
  }

  @Test
  void whatCannotBeSeenBecomesADashToo() {
    assertEquals("a-b-c" + DATE, ReportFileName.of("a\tb\u0000c", COMPUTED));
  }

  @Test
  void aNameThatSaysNothingIsAMission() {
    assertEquals("mission" + DATE, ReportFileName.of("   ", COMPUTED));
    assertEquals("mission" + DATE, ReportFileName.of("", COMPUTED));
  }

  @Test
  void aLongNameIsCut() {
    assertEquals("x".repeat(60) + DATE, ReportFileName.of("x".repeat(300), COMPUTED));
  }
}
