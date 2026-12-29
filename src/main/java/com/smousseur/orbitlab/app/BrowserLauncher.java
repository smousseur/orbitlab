package com.smousseur.orbitlab.app;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Opens a page in the browser of the user, by the means of each system.
 *
 * <p>Java's own way is kept to Windows. On macOS the main thread belongs to the window of the
 * application, which the Java desktop would wait for, and on Linux Java only knows the desktops
 * whose libraries it finds. Both have a command that does it.
 */
public final class BrowserLauncher {

  /**
   * How long a command is given to fail. One that still runs has found a browser: some of them only
   * end with it.
   */
  private static final Duration PATIENCE = Duration.ofSeconds(5);

  private final String system;
  private final Desk desk;
  private final Shell shell;
  private final Duration patience;

  /** The desktop of Java. */
  @FunctionalInterface
  interface Desk {
    void browse(URI page) throws IOException;
  }

  /** What starts a command. */
  @FunctionalInterface
  interface Shell {
    Process start(List<String> command) throws IOException;
  }

  /** The launcher of this computer. */
  public BrowserLauncher() {
    this(
        System.getProperty("os.name", ""),
        page -> Desktop.getDesktop().browse(page),
        BrowserLauncher::startQuietly,
        PATIENCE);
  }

  BrowserLauncher(String system, Desk desk, Shell shell, Duration patience) {
    this.system = Objects.requireNonNull(system, "system");
    this.desk = Objects.requireNonNull(desk, "desk");
    this.shell = Objects.requireNonNull(shell, "shell");
    this.patience = Objects.requireNonNull(patience, "patience");
  }

  /**
   * Opens a page. It may take a few seconds: not for the thread that draws.
   *
   * @param page the file of the page
   * @throws IOException if the system says it could not be opened
   */
  public void open(Path page) throws IOException {
    if (system.startsWith("Windows")) {
      desk.browse(page.toUri());
    } else {
      run(system.startsWith("Mac") ? "open" : "xdg-open", page);
    }
  }

  private void run(String command, Path page) throws IOException {
    Process process = shell.start(List.of(command, page.toString()));
    try {
      boolean ended = process.waitFor(patience.toMillis(), TimeUnit.MILLISECONDS);
      if (ended && process.exitValue() != 0) {
        throw new IOException(command + " ended with code " + process.exitValue());
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  private static Process startQuietly(List<String> command) throws IOException {
    return new ProcessBuilder(command)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start();
  }
}
