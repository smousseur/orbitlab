package com.smousseur.orbitlab.app.settings;

import com.smousseur.orbitlab.core.OrbitlabPath;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The settings of the application on disk, from one launch to the next.
 *
 * <p>Neither side ever fails: settings are a comfort, and a file that cannot be read or written
 * must keep the application from neither starting nor closing. What went wrong is logged, and the
 * application goes on with the settings of a first launch.
 */
public final class SettingsStore {

  private static final Logger LOGGER = LogManager.getLogger(SettingsStore.class);

  private static final ObjectMapper MAPPER =
      JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

  private final Path file;

  /**
   * @param file the file the settings are kept in, which may not exist
   */
  public SettingsStore(Path file) {
    this.file = Objects.requireNonNull(file, "file");
  }

  /**
   * The store of the application, in the folder of the user.
   *
   * @return the store
   */
  public static SettingsStore inUserHome() {
    return new SettingsStore(OrbitlabPath.SETTINGS_PATH);
  }

  /**
   * Reads the settings.
   *
   * @return what the file holds, or {@link SettingsFile#NONE} when there is no file, or none this
   *     build can use
   */
  public SettingsFile read() {
    if (Files.notExists(file)) {
      return SettingsFile.NONE;
    }
    try {
      JsonNode tree = MAPPER.readTree(Files.readString(file));
      // Before binding: a later version may hold what this build would misread without failing.
      int version = tree.path("formatVersion").asInt(0);
      if (version > SettingsFile.CURRENT_FORMAT_VERSION) {
        LOGGER.warn("Ignoring the settings in {}: written by a later version ({})", file, version);
        return SettingsFile.NONE;
      }
      SettingsFile settings = MAPPER.treeToValue(tree, SettingsFile.class);
      if (settings == null) {
        LOGGER.warn("Ignoring the settings in {}: the file is empty", file);
        return SettingsFile.NONE;
      }
      return settings;
    } catch (IOException e) {
      LOGGER.warn("Ignoring the settings in {}: {}", file, e.toString());
      return SettingsFile.NONE;
    } catch (JacksonException e) {
      LOGGER.warn("Ignoring the settings in {}: {}", file, e.getOriginalMessage());
      return SettingsFile.NONE;
    }
  }

  /**
   * Writes the settings, replacing the ones the file held.
   *
   * @param settings the settings to keep
   */
  public void write(SettingsFile settings) {
    Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
    try {
      Files.createDirectories(file.getParent());
      Files.writeString(temporary, MAPPER.writeValueAsString(settings));
      Files.move(
          temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException | JacksonException e) {
      LOGGER.warn("The settings could not be written in {}: {}", file, e.toString());
    }
  }
}
