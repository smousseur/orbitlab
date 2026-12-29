package com.smousseur.orbitlab.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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

/** A file is written whole or left as it was, and a refusal says why. */
class SafeFilesTest {

  @TempDir Path directory;

  @Test
  void theFoldersAreMadeAndNothingElseIsLeft() throws Exception {
    Path file = directory.resolve("one").resolve("two").resolve("page.html");

    SafeFiles.replace(file, "caf\u00e9");
    SafeFiles.replace(file, "\u0394V");

    assertEquals("\u0394V", Files.readString(file));
    try (Stream<Path> left = Files.list(file.getParent())) {
      assertEquals(List.of(file), left.toList());
    }
  }

  @Test
  void aWriteThatFailsLeavesTheFileAsItWas() throws Exception {
    Path file = Files.writeString(directory.resolve("page.html"), "before");
    Files.createDirectories(directory.resolve("page.html.tmp").resolve("in-the-way"));

    assertThrows(IOException.class, () -> SafeFiles.replace(file, "after"));

    assertEquals("before", Files.readString(file));
  }

  @Test
  void theCauseOfAFailureIsPutInWords() {
    assertEquals("access denied", SafeFiles.cause(new AccessDeniedException("C:/x")));
    assertEquals("not found", SafeFiles.cause(new NoSuchFileException("C:/x")));
    assertEquals(
        "a file is in the way: C:/x", SafeFiles.cause(new FileAlreadyExistsException("C:/x")));
    assertEquals(
        "the disk is full",
        SafeFiles.cause(new FileSystemException("C:/x", null, "the disk is full")));
    assertEquals("the disk is on fire", SafeFiles.cause(new IOException("the disk is on fire")));
    assertEquals("IOException", SafeFiles.cause(new IOException()));
  }
}
