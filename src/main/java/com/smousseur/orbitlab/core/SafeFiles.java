package com.smousseur.orbitlab.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** How the application writes the files of the user, and says why it could not. */
public final class SafeFiles {

  private SafeFiles() {}

  /**
   * Writes a text file, in place of the one of the same name if there is one. The folders it lives
   * in are created.
   *
   * <p>It is written whole beside the file, which it then takes the place of: a write that is cut
   * short leaves the file as it was.
   *
   * @param file the file to write
   * @param text what it holds from now on, written in UTF-8
   * @throws IOException if the file cannot be written
   */
  public static void replace(Path file, String text) throws IOException {
    Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
    Files.createDirectories(file.getParent());
    Files.writeString(temporary, text, StandardCharsets.UTF_8);
    Files.move(
        temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
  }

  /**
   * Puts in words why the file system refused.
   *
   * <p>Its exceptions carry the path in their message and leave the cause to their class: a denied
   * folder reads as nothing but its own path. A message that already says which file it speaks of
   * needs the cause alone.
   *
   * @param e the failure of the file system
   * @return the cause, in a few words
   */
  public static String cause(IOException e) {
    if (e instanceof AccessDeniedException) {
      return "access denied";
    }
    if (e instanceof NoSuchFileException) {
      return "not found";
    }
    if (e instanceof FileAlreadyExistsException blocking) {
      return "a file is in the way: " + blocking.getFile();
    }
    if (e instanceof NotDirectoryException notFolder) {
      return "not a folder: " + notFolder.getFile();
    }
    if (e instanceof FileSystemException other && other.getReason() != null) {
      return other.getReason();
    }
    String message = e.getMessage();
    return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
  }
}
