package com.smousseur.orbitlab.app;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What each system is asked to open a page with, and what counts as a failure. */
class BrowserLauncherTest {

  private static final Path PAGE = Path.of("reports", "Coastal imager 2.html").toAbsolutePath();

  private final List<URI> browsed = new ArrayList<>();
  private final List<List<String>> started = new ArrayList<>();

  @Test
  void windowsGoesThroughTheJavaDesktop() throws Exception {
    launcher("Windows 10", 0).open(PAGE);

    assertEquals(List.of(PAGE.toUri()), browsed);
    assertEquals(List.of(), started);
  }

  @ParameterizedTest
  @CsvSource({"Mac OS X, open", "Linux, xdg-open", "FreeBSD, xdg-open"})
  void theOthersHaveACommand(String system, String command) throws Exception {
    launcher(system, 0).open(PAGE);

    assertEquals(List.of(List.of(command, PAGE.toString())), started);
    assertEquals(List.of(), browsed);
  }

  @Test
  void aCommandThatFailsIsAFailure() {
    IOException failure = assertThrows(IOException.class, () -> launcher("Linux", 3).open(PAGE));

    assertEquals("xdg-open ended with code 3", failure.getMessage());
  }

  /** Where the browser is the command itself, it lasts as long as the browser. */
  @Test
  void aCommandThatGoesOnHasOpenedThePage() {
    assertDoesNotThrow(() -> launcher("Linux", null).open(PAGE));
  }

  @Test
  void aMissingCommandIsAFailure() {
    BrowserLauncher launcher =
        new BrowserLauncher(
            "Linux",
            browsed::add,
            command -> {
              throw new IOException("no such program");
            },
            Duration.ZERO);

    assertThrows(IOException.class, () -> launcher.open(PAGE));
  }

  /**
   * @param exitCode what the command ends with, or {@code null} for one that does not end
   */
  private BrowserLauncher launcher(String system, Integer exitCode) {
    return new BrowserLauncher(
        system,
        browsed::add,
        command -> {
          started.add(command);
          return new MadeUpProcess(exitCode);
        },
        Duration.ofMillis(20));
  }

  private static final class MadeUpProcess extends Process {
    private final Integer exitCode;

    MadeUpProcess(Integer exitCode) {
      this.exitCode = exitCode;
    }

    @Override
    public int exitValue() {
      if (exitCode == null) {
        throw new IllegalThreadStateException("still running");
      }
      return exitCode;
    }

    @Override
    public int waitFor() {
      throw new UnsupportedOperationException("nobody waits for ever");
    }

    @Override
    public void destroy() {
      throw new UnsupportedOperationException("the browser of the user is left alone");
    }

    @Override
    public OutputStream getOutputStream() {
      return OutputStream.nullOutputStream();
    }

    @Override
    public InputStream getInputStream() {
      return InputStream.nullInputStream();
    }

    @Override
    public InputStream getErrorStream() {
      return InputStream.nullInputStream();
    }
  }
}
