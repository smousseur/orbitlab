package com.smousseur.orbitlab.ui.help;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.app.HelpTopic;
import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The file of the help texts: what it gives, and the slips it does not let through in silence. */
class HelpTextReaderTest {

  private static final String PAGE =
      """
      # A comment
      TELEMETRY.name    = Telemetry
      TELEMETRY.purpose = Where the rocket is.

      TELEMETRY.1   = READ
      TELEMETRY.1.1 = Altitude  | Above the ground
      TELEMETRY.1.2 = |< START  | Back to the start

      TELEMETRY.2   = MOVE
      TELEMETRY.2.1 = < >       | Previous or next
      """;

  private static Map<HelpTopic, HelpText> read(String file) throws IOException {
    return HelpTextReader.read(new StringReader(file));
  }

  @Test
  void aPageIsReadInTheOrderOfItsNumbers() throws IOException {
    HelpText expected =
        new HelpText(
            "Telemetry",
            "Where the rocket is.",
            List.of(
                new HelpText.Section(
                    "READ",
                    List.of(
                        new HelpText.Row("Altitude", "Above the ground"),
                        new HelpText.Row("|< START", "Back to the start"))),
                new HelpText.Section(
                    "MOVE", List.of(new HelpText.Row("< >", "Previous or next")))));

    assertEquals(Map.of(HelpTopic.TELEMETRY, expected), read(PAGE));
  }

  @Test
  void theTenthRowComesAfterTheNinth() throws IOException {
    StringBuilder file = new StringBuilder(PAGE);
    for (int row = 2; row <= 10; row++) {
      file.append("TELEMETRY.2.").append(row).append(" = Row ").append(row).append(" | Effect\n");
    }

    List<HelpText.Row> rows =
        read(file.toString()).get(HelpTopic.TELEMETRY).sections().get(1).rows();

    assertEquals(10, rows.size());
    assertEquals("Row 10", rows.getLast().gesture());
  }

  /** Each of them would take a gesture off the screen without a word. */
  @ParameterizedTest
  @CsvSource(
      delimiter = ';',
      value = {
        "a row after a missing number;  TELEMETRY.2.3 = Wheel | Zoom;     TELEMETRY.2.3",
        "a heading after a missing one; TELEMETRY.4 = ZOOM;               TELEMETRY.4",
        "a number given twice;          TELEMETRY.2.1 = Wheel | Zoom;     TELEMETRY.2.1",
        "a heading without a row;       TELEMETRY.3 = ZOOM;               TELEMETRY.3.1",
        "a row without a separator;     TELEMETRY.2.2 = Wheel, zoom;      TELEMETRY.2.2",
        "a row without an effect;       TELEMETRY.2.2 = Wheel |;          TELEMETRY.2.2",
        "a window that does not exist;  TELEMETRI.name = Telemetry;       TELEMETRI.name",
        "a page without its purpose;    WORKSPACES.name = Workspaces;     WORKSPACES.purpose"
      })
  void aSlipIsRefusedWithTheKeyToLookFor(String slip, String line, String key) {
    IllegalArgumentException refusal =
        assertThrows(IllegalArgumentException.class, () -> read(PAGE + line + "\n"), slip);

    assertTrue(refusal.getMessage().contains(key), slip + ": " + refusal.getMessage());
  }
}
