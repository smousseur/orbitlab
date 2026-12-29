package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.core.OrbitlabPath;
import com.smousseur.orbitlab.core.SafeFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;

/**
 * The reports on disk, one file per computation: the same computation is written over, another one
 * beside it. Nothing here deletes any.
 */
public final class ReportStore {

  private final Path directory;

  /**
   * @param directory the folder the reports live in, created with the first of them
   */
  public ReportStore(Path directory) {
    this.directory = Objects.requireNonNull(directory, "directory");
  }

  /**
   * The store of the application, in the folder of the user.
   *
   * @return the store
   */
  public static ReportStore inUserHome() {
    return new ReportStore(OrbitlabPath.REPORTS_PATH);
  }

  /**
   * @return the folder the reports live in
   */
  public Path directory() {
    return directory;
  }

  /**
   * Writes a report.
   *
   * @param mission the name of the mission
   * @param computedAt when its computation ended
   * @param html the page
   * @return the file written
   * @throws IOException if it cannot be written
   */
  public Path write(String mission, Instant computedAt, String html) throws IOException {
    LocalDateTime computed = LocalDateTime.ofInstant(computedAt, ZoneId.systemDefault());
    Path file = directory.resolve(ReportFileName.of(mission, computed));
    SafeFiles.replace(file, html);
    return file;
  }
}
