package com.smousseur.orbitlab.simulation.mission.workspace;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.app.settings.SavedDisplay;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceFile;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceMission;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceSite;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceVehicle;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The disk layer on a temporary folder: what it writes it reads back, and what it refuses. */
class WorkspaceStoreTest {

  @TempDir Path directory;

  private static WorkspaceFile fileNamed(String missionName) {
    return new WorkspaceFile(
        WorkspaceFile.CURRENT_FORMAT_VERSION,
        "2026-08-21T14:32:10Z",
        "2030-03-01T05:30:00Z",
        SavedDisplay.NONE,
        List.of(
            new WorkspaceMission.Geo(
                MissionType.GEO,
                missionName,
                "2030-03-01T12:00:00Z",
                new WorkspaceSite("Kourou - French Guiana", 5.236, -52.769, 14.0),
                new WorkspaceVehicle("FALCON_HEAVY", "GEO_SAT", 2_000.0),
                null,
                "NONE",
                "FAST",
                "#FFAA00",
                true,
                null,
                300.0)));
  }

  @Test
  void writesThenReadsBack() {
    WorkspaceStore store = new WorkspaceStore(directory);

    store.write("My workspace", fileNamed("GEO sat"));

    assertTrue(store.exists("My workspace"));
    assertEquals("GEO sat", store.read("My workspace").missions().getFirst().name());
  }

  /** Written beside the file first: what is in the way there stops the write before the file. */
  @Test
  void aWriteThatFailsLeavesTheWorkspaceAsItWas() throws Exception {
    WorkspaceStore store = new WorkspaceStore(directory);
    store.write("Tuesday", fileNamed("before"));
    Files.createDirectories(directory.resolve("Tuesday.json.tmp").resolve("in-the-way"));

    assertThrows(OrbitlabException.class, () -> store.write("Tuesday", fileNamed("after")));

    assertEquals("before", store.read("Tuesday").missions().getFirst().name());
  }

  @Test
  void writingAgainReplacesTheWorkspaceAndLeavesNothingBesideIt() throws Exception {
    WorkspaceStore store = new WorkspaceStore(directory);
    store.write("Tuesday", fileNamed("before"));

    store.write("Tuesday", fileNamed("after"));

    assertEquals("after", store.read("Tuesday").missions().getFirst().name());
    try (Stream<Path> files = Files.list(directory)) {
      assertEquals(List.of(directory.resolve("Tuesday.json")), files.toList());
    }
  }

  @Test
  void writeCreatesTheFolderOnDemand() {
    Path nested = directory.resolve("orbitlab").resolve("workspaces");
    new WorkspaceStore(nested).write("first", fileNamed("GEO sat"));

    assertTrue(Files.isRegularFile(nested.resolve("first.json")));
  }

  /**
   * Opening the browser on a machine that never saved anything must not fail, nor create a folder.
   */
  @Test
  void listsNothingWhenTheFolderDoesNotExist() {
    Path missing = directory.resolve("never-created");
    WorkspaceStore store = new WorkspaceStore(missing);

    assertEquals(List.of(), store.list());
    assertFalse(store.exists("anything"));
    assertFalse(Files.exists(missing), "listing must not create the folder");
  }

  @Test
  void listsNamesSortedAndWithoutTheirExtension() {
    WorkspaceStore store = new WorkspaceStore(directory);
    store.write("charlie", fileNamed("c"));
    store.write("alpha", fileNamed("a"));
    store.write("bravo", fileNamed("b"));

    assertEquals(List.of("alpha", "bravo", "charlie"), store.list());
  }

  @Test
  void ignoresFilesThatAreNotWorkspaces() throws Exception {
    WorkspaceStore store = new WorkspaceStore(directory);
    store.write("alpha", fileNamed("a"));
    Files.writeString(directory.resolve("notes.txt"), "not a workspace");

    assertEquals(List.of("alpha"), store.list());
  }

  /**
   * Refused, never sanitised: quietly turning a traversal into a bare name would save the workspace
   * somewhere the user did not ask for, and would make {@code exists} answer about another file.
   */
  @Test
  void refusesANameOutsideTheAllowedSet() {
    WorkspaceStore store = new WorkspaceStore(directory);

    for (String name :
        List.of("../escape", "with/slash", "with\\backslash", "dots.in.name", "", "   ")) {
      assertThrows(
          OrbitlabException.class, () -> store.write(name, fileNamed("x")), "name: " + name);
    }
    assertThrows(OrbitlabException.class, () -> store.exists(".."));
    assertThrows(OrbitlabException.class, () -> store.read("../escape"));
  }

  @Test
  void acceptsLettersDigitsSpacesUnderscoresAndDashes() {
    WorkspaceStore store = new WorkspaceStore(directory);

    store.write("LEO 400 - run_2", fileNamed("GEO sat"));

    assertEquals(List.of("LEO 400 - run_2"), store.list());
  }

  @Test
  void readingAMissingWorkspaceFails() {
    assertThrows(OrbitlabException.class, () -> new WorkspaceStore(directory).read("absent"));
  }

  @Test
  void readingSomethingThatIsNotAWorkspaceFails() throws Exception {
    Files.writeString(directory.resolve("broken.json"), "{ not json");

    assertThrows(OrbitlabException.class, () -> new WorkspaceStore(directory).read("broken"));
  }

  /**
   * The message says why, not only where: the exceptions of the file system carry the path and
   * leave the cause to their class, which no one reads on screen.
   */
  @Test
  void aMissingWorkspaceIsSaidToBeMissing() {
    OrbitlabException failure =
        assertThrows(OrbitlabException.class, () -> new WorkspaceStore(directory).read("absent"));

    assertEquals("Cannot read workspace 'absent': not found", failure.getMessage());
  }

  @Test
  void aFileInPlaceOfTheFolderIsNamedAsWhatBlocksTheWrite() throws Exception {
    Path blocked = Files.writeString(directory.resolve("blocked"), "in the way");

    OrbitlabException failure =
        assertThrows(
            OrbitlabException.class,
            () -> new WorkspaceStore(blocked).write("Tuesday", fileNamed("x")));

    assertEquals(
        "Cannot write workspace 'Tuesday': a file is in the way: " + blocked, failure.getMessage());
  }

  @Test
  void theApplicationStoreLivesInTheWorkspacesFolder() {
    assertEquals(
        Path.of(System.getProperty("user.home"), ".orbitlab", "workspaces"),
        WorkspaceStore.inUserHome().directory());
  }

  @Test
  void theCauseOfAFileSystemFailureIsPutInWords() {
    assertEquals("access denied", WorkspaceStore.cause(new AccessDeniedException("C:/x")));
    assertEquals("not found", WorkspaceStore.cause(new NoSuchFileException("C:/x")));
    assertEquals(
        "a file is in the way: C:/x", WorkspaceStore.cause(new FileAlreadyExistsException("C:/x")));
    assertEquals(
        "the disk is full",
        WorkspaceStore.cause(new FileSystemException("C:/x", null, "the disk is full")));
    assertEquals(
        "the disk is on fire", WorkspaceStore.cause(new IOException("the disk is on fire")));
    assertEquals("IOException", WorkspaceStore.cause(new IOException()));
  }
}
