package com.smousseur.orbitlab.app.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.app.DisplaySettings;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The settings on a temporary folder: what is written comes back, and what cannot be is ignored.
 */
class SettingsStoreTest {

  @TempDir private Path home;

  private final CapturedLog log = new CapturedLog();
  private Path file;
  private SettingsStore store;

  @BeforeEach
  void openTheStore() {
    log.start();
    storeLogger().addAppender(log);
    file = home.resolve(".orbitlab").resolve("settings.json");
    store = new SettingsStore(file);
  }

  @AfterEach
  void letGoOfTheLog() {
    storeLogger().removeAppender(log);
    log.stop();
  }

  private static Logger storeLogger() {
    return (Logger) LogManager.getLogger(SettingsStore.class);
  }

  /**
   * Every setting there is, found by its accessors rather than listed here: one added later without
   * its place in the file would otherwise be lost at each closing, and nothing would tell.
   */
  @ParameterizedTest
  @MethodSource("settings")
  void aSettingComesBackAsItWasLeft(String setting) throws Exception {
    DisplaySettings left = new DisplaySettings();
    boolean flipped = !values(left).get(setting);
    DisplaySettings.class.getMethod("set" + setting, boolean.class).invoke(left, flipped);

    store.write(SettingsFile.of(left));

    assertEquals(values(left), values(readBack()));
  }

  static List<String> settings() {
    return Arrays.stream(DisplaySettings.class.getMethods())
        .map(Method::getName)
        .filter(name -> name.startsWith("set"))
        .map(name -> name.substring(3))
        .sorted()
        .toList();
  }

  @Test
  void withoutAFileTheSettingsAreThoseOfAFirstLaunch() throws Exception {
    assertEquals(values(new DisplaySettings()), values(readBack()));
    assertFalse(Files.exists(file.getParent()), "reading must not create the folder");
    assertEquals(List.of(), log.lines);
  }

  @Test
  void aSettingTheFileDoesNotCarryIsTheOneOfAFirstLaunch() throws Exception {
    given("{\"formatVersion\": 1, \"display\": {\"debris\": true, \"labels\": false}}");
    DisplaySettings expected = new DisplaySettings();
    expected.setDebrisVisible(true);
    expected.setLabelsVisible(false);

    assertEquals(values(expected), values(readBack()));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "{ not json",
        "null",
        "[]",
        "{\"formatVersion\": 1, \"display\": {\"debris\": \"perhaps\"}}",
        "{\"formatVersion\": 2, \"display\": {\"debris\": true}}"
      })
  void aFileThatCannotBeUsedIsIgnoredAndToldOnOneLineOfTheLog(String content) throws Exception {
    given(content);

    assertEquals(values(new DisplaySettings()), values(readBack()));
    assertEquals(1, log.lines.size(), log.lines.toString());
    assertEquals(1, log.lines.getFirst().lines().count(), log.lines.getFirst());
  }

  @ParameterizedTest
  @ValueSource(strings = {"{\"formatVersion\": 1}", "{\"formatVersion\": 1, \"display\": null}"})
  void aFileThatSaysNothingOfTheDisplayLeavesItAsOnAFirstLaunch(String content) throws Exception {
    given(content);

    assertEquals(values(new DisplaySettings()), values(readBack()));
    assertEquals(List.of(), log.lines);
  }

  @Test
  void aFolderInPlaceOfTheFileStopsNeitherTheReadingNorTheWriting() throws Exception {
    Files.createDirectories(file.resolve("in-the-way"));

    assertEquals(values(new DisplaySettings()), values(readBack()));
    store.write(SettingsFile.of(new DisplaySettings()));
    assertTrue(Files.isDirectory(file));
  }

  @Test
  void writingReplacesTheFileAndLeavesNothingBeside() throws Exception {
    given("{ not json");

    store.write(SettingsFile.of(new DisplaySettings()));

    assertTrue(Files.readString(file).contains("\"missionTimeline\""), "the file is replaced");
    try (Stream<Path> folder = Files.list(file.getParent())) {
      assertEquals(List.of(file), folder.toList());
    }
  }

  /** The new settings are written beside the file first: failing there, the old ones survive. */
  @Test
  void aWritingThatFailsKeepsThePreviousSettings() throws Exception {
    DisplaySettings previous = new DisplaySettings();
    previous.setDebrisVisible(true);
    store.write(SettingsFile.of(previous));
    Files.createDirectories(file.resolveSibling("settings.json.tmp").resolve("in-the-way"));

    store.write(SettingsFile.of(new DisplaySettings()));

    assertEquals(values(previous), values(readBack()));
  }

  private void given(String content) throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }

  private DisplaySettings readBack() {
    DisplaySettings settings = new DisplaySettings();
    store.read().display().applyTo(settings);
    return settings;
  }

  private static Map<String, Boolean> values(DisplaySettings settings) throws Exception {
    Map<String, Boolean> values = new TreeMap<>();
    for (String setting : settings()) {
      values.put(
          setting, (Boolean) DisplaySettings.class.getMethod("is" + setting).invoke(settings));
    }
    return values;
  }

  private static final class CapturedLog extends AbstractAppender {

    private final List<String> lines = new ArrayList<>();

    private CapturedLog() {
      super("settings-store-capture", null, null, true, Property.EMPTY_ARRAY);
    }

    @Override
    public void append(LogEvent event) {
      lines.add(event.getMessage().getFormattedMessage());
    }
  }
}
