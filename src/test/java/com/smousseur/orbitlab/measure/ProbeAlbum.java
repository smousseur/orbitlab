package com.smousseur.orbitlab.measure;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

/**
 * The images one probe takes of the interface, kept by set so that a change is seen side by side.
 *
 * <p>A set is named by {@code -Dorbitlab.probe.set} and goes to {@code
 * probe-images/<album>/<set>/<probe>/}, outside the build directory: cleaning the build does not
 * lose it. {@code -Dorbitlab.probe.against} names the set it is compared with.
 *
 * <p>A named set is written once. Only the default one is replaced by every run: a set taken before
 * a change cannot be taken again after it.
 */
final class ProbeAlbum {

  private static final String DEFAULT_SET = "current";
  private static final String EXTENSION = ".png";

  /** Height of the band over a board, where its images are named. */
  private static final int BAND = 32;

  /** Between the two images of a board. */
  private static final int GUTTER = 8;

  private final Path directory;

  /** Where the images compared with are, or {@code null} when nothing is to be compared. */
  private final Path reference;

  private final String set;
  private final String referenceSet;

  private ProbeAlbum(Path root, String probe, String set, String referenceSet) {
    this.directory = root.resolve(set).resolve(probe);
    this.reference = referenceSet.isEmpty() ? null : root.resolve(referenceSet).resolve(probe);
    this.set = set;
    this.referenceSet = referenceSet;
  }

  /**
   * Opens the set this run writes to.
   *
   * @param album what the images are about, the same for every set to compare
   * @param probe the probe that takes them
   * @throws IllegalStateException if the set has already been taken, or if there is nothing to
   *     compare it with
   */
  static ProbeAlbum open(String album, String probe) {
    ProbeAlbum opened =
        new ProbeAlbum(
            Path.of("probe-images", album),
            probe,
            System.getProperty("orbitlab.probe.set", DEFAULT_SET),
            System.getProperty("orbitlab.probe.against", ""));
    if (opened.reference != null && !Files.isDirectory(opened.reference)) {
      throw new IllegalStateException("no images to compare with in " + opened.reference);
    }
    if (Files.isDirectory(opened.directory)) {
      if (!DEFAULT_SET.equals(opened.set)) {
        throw new IllegalStateException(
            "the set " + opened.set + " has already been taken: " + opened.directory);
      }
      opened.empty();
    }
    return opened;
  }

  Path directory() {
    return directory;
  }

  void add(String name, BufferedImage image) {
    write(directory.resolve(name + EXTENSION), image);
  }

  /**
   * Puts each image beside the one of the same name in the reference set, and says which ones have
   * changed and where.
   */
  String compare() {
    if (reference == null) {
      return "images: " + directory + System.lineSeparator();
    }
    Set<String> names = new TreeSet<>(names(reference));
    names.addAll(names(directory));
    List<String> lines = names.stream().map(this::compare).toList();
    return "images: "
        + directory
        + ", against "
        + referenceSet
        + System.lineSeparator()
        + lines.stream()
            .map(line -> "  " + line + System.lineSeparator())
            .collect(Collectors.joining());
  }

  private String compare(String name) {
    BufferedImage before = read(reference.resolve(name));
    BufferedImage after = read(directory.resolve(name));
    write(boards().resolve(name), board(name, before, after));
    if (before == null) {
      return "new        " + name;
    }
    if (after == null) {
      return "gone       " + name;
    }
    Rectangle changed = null;
    int pixels = 0;
    for (int y = 0; y < after.getHeight(); y++) {
      for (int x = 0; x < after.getWidth(); x++) {
        if (after.getRGB(x, y) == before.getRGB(x, y)) {
          continue;
        }
        pixels++;
        Rectangle pixel = new Rectangle(x, y, 1, 1);
        changed = changed == null ? pixel : changed.union(pixel);
      }
    }
    return changed == null
        ? "unchanged  " + name
        : String.format(
            "changed    %s: %d pixels, within x %d..%d, y %d..%d",
            name,
            pixels,
            changed.x,
            changed.x + changed.width,
            changed.y,
            changed.y + changed.height);
  }

  private Path boards() {
    return directory.resolve("against-" + referenceSet);
  }

  private BufferedImage board(String name, BufferedImage before, BufferedImage after) {
    BufferedImage model = after == null ? before : after;
    int width = model.getWidth();
    BufferedImage board =
        new BufferedImage(2 * width + GUTTER, model.getHeight() + BAND, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = board.createGraphics();
    graphics.setColor(Color.WHITE);
    graphics.fillRect(0, 0, board.getWidth(), board.getHeight());
    graphics.setColor(Color.BLACK);
    graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
    String title = name.replace(EXTENSION, "");
    graphics.drawString(title + " - " + referenceSet, 10, 22);
    graphics.drawString(title + " - " + set, width + GUTTER + 10, 22);
    if (before != null) {
      graphics.drawImage(before, 0, BAND, null);
    }
    if (after != null) {
      graphics.drawImage(after, width + GUTTER, BAND, null);
    }
    graphics.dispose();
    return board;
  }

  private static List<String> names(Path folder) {
    try (Stream<Path> files = Files.list(folder)) {
      return files
          .map(file -> file.getFileName().toString())
          .filter(name -> name.endsWith(EXTENSION))
          .toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * Images are found again by their name: one that is no longer taken would be compared for ever.
   */
  private void empty() {
    try (Stream<Path> files = Files.walk(directory)) {
      for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static BufferedImage read(Path file) {
    try {
      return Files.isRegularFile(file) ? ImageIO.read(file.toFile()) : null;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void write(Path file, BufferedImage image) {
    try {
      Files.createDirectories(file.getParent());
      ImageIO.write(image, "png", file.toFile());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
