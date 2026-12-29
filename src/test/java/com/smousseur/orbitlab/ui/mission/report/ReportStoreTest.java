package com.smousseur.orbitlab.ui.mission.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** One file per computation. */
class ReportStoreTest {

  private static final Instant COMPUTED = MadeUpFlight.COMPUTED;

  @TempDir Path home;

  @Test
  void theSameComputationIsWrittenOverAndAnotherBesideIt() throws Exception {
    ReportStore store = new ReportStore(home.resolve("reports"));

    Path first = store.write("LEO-001", COMPUTED, "one");
    Path again = store.write("LEO-001", COMPUTED, "two");
    Path other = store.write("LEO-001", COMPUTED.plusSeconds(1), "three");

    assertEquals(first, again);
    assertNotEquals(first, other);
    assertEquals("two", Files.readString(first));
    assertEquals("three", Files.readString(other));
    try (Stream<Path> files = Files.list(home.resolve("reports"))) {
      assertEquals(List.of(first, other), files.sorted().toList());
    }
  }

  @Test
  void theApplicationKeepsItsReportsWithItsOtherFiles() {
    Path directory = ReportStore.inUserHome().directory();

    assertEquals(Path.of(System.getProperty("user.home"), ".orbitlab", "reports"), directory);
    assertTrue(directory.isAbsolute());
  }
}
