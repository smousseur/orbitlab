package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The font sizes the interface asks for are the ones it ships. A size that is not bundled does not
 * fail: another typeface is drawn in its place, which only shows on screen.
 */
class BundledFontsTest {

  private static final Path SOURCES = Path.of("src", "main", "java");
  private static final Path FONTS = Path.of("src", "main", "resources", "fonts");

  private static final Map<String, String> FILE_OF_LOADER =
      Map.of(
          "sora", "sora-medium",
          "mono", "share-tech-mono",
          "ibmPlexMono", "ibmplexmono-regular");

  private static final Pattern REQUEST = Pattern.compile("\\b(sora|mono|ibmPlexMono)\\((\\d+)\\)");

  @Test
  void everyFontAskedForIsBundledAndEveryBundledFontIsAskedFor() throws IOException {
    assertEquals(requested(), bundled());
  }

  private static Set<String> requested() throws IOException {
    Set<String> requested = new TreeSet<>();
    try (Stream<Path> files = Files.walk(SOURCES)) {
      for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
        REQUEST
            .matcher(Files.readString(file))
            .results()
            .map(BundledFontsTest::fileName)
            .forEach(requested::add);
      }
    }
    return requested;
  }

  private static String fileName(MatchResult request) {
    return FILE_OF_LOADER.get(request.group(1)) + "-" + request.group(2) + ".fnt";
  }

  private static Set<String> bundled() throws IOException {
    try (Stream<Path> files = Files.list(FONTS)) {
      return files
          .map(file -> file.getFileName().toString())
          .filter(name -> name.endsWith(".fnt"))
          .collect(Collectors.toCollection(TreeSet::new));
    }
  }
}
