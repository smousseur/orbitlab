package com.smousseur.orbitlab.simulation.mission.workspace;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceFile;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The thin Jackson envelope around {@link WorkspaceFile}: text in, DTO out, and back.
 *
 * <p>It knows nothing about missions and nothing about the disk — {@code WorkspaceStore} owns the
 * files, {@code WorkspaceSession} owns the meaning. What it does own is the <b>version gate</b>: a
 * file claiming a {@code formatVersion} above {@link WorkspaceFile#CURRENT_FORMAT_VERSION} is
 * refused whole, with its number in the message, because nothing here knows what it is reading .
 * That is the only whole-file refusal; every other rejection is per mission and happens further up,
 * in {@code WorkspaceSession}.
 *
 * <p>Nulls are omitted on write — through {@code @JsonInclude(NON_NULL)} on the records — which is
 * what makes a meaningful absence legible in the file rather than written out as {@code null}.
 *
 * <p><b>Unknown properties are tolerated on read, and dropped</b> — Jackson 3's default, {@code
 * FAIL_ON_UNKNOWN_PROPERTIES} off, measured on this codec: a mission carrying a field this build
 * has no component for is read without it, and saved back without it, with nothing said. That is a
 * silent degradation, and the version gate is the only thing that refuses one; a field added
 * without moving {@link WorkspaceFile#CURRENT_FORMAT_VERSION} is therefore a field an older build
 * loses quietly. The deorbit toggle, the lunar plane and what is shown were added that way,
 * deliberately, and say so on their own records.
 */
public final class WorkspaceCodec {

  private static final ObjectMapper MAPPER =
      JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

  private WorkspaceCodec() {}

  /**
   * Serialises a workspace to its JSON text.
   *
   * @param file the workspace to write
   * @return the indented JSON
   * @throws OrbitlabException if the workspace cannot be serialised
   */
  public static String write(WorkspaceFile file) {
    try {
      return MAPPER.writeValueAsString(file);
    } catch (JacksonException e) {
      throw new OrbitlabException("Cannot write the workspace: " + e.getMessage(), e);
    }
  }

  /**
   * Parses a workspace from its JSON text.
   *
   * <p>The version is read off the tree <b>before</b> the tree is bound to records: a future file
   * may well carry fields this build would refuse, and the reader must be able to say which version
   * it could not read rather than fail on one of them.
   *
   * @param json the JSON text
   * @return the parsed workspace
   * @throws OrbitlabException if the text is not readable, or was written by a later version
   */
  public static WorkspaceFile read(String json) {
    JsonNode tree;
    try {
      tree = MAPPER.readTree(json);
    } catch (JacksonException e) {
      throw new OrbitlabException("Cannot read the workspace: " + e.getMessage(), e);
    }
    int version = tree.path("formatVersion").asInt(0);
    if (version > WorkspaceFile.CURRENT_FORMAT_VERSION) {
      throw new OrbitlabException(
          "Workspace format version "
              + version
              + " is newer than this build reads (version "
              + WorkspaceFile.CURRENT_FORMAT_VERSION
              + ")");
    }
    try {
      return MAPPER.treeToValue(tree, WorkspaceFile.class);
    } catch (JacksonException e) {
      throw new OrbitlabException("Cannot read the workspace: " + e.getMessage(), e);
    }
  }
}
