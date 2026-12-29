package com.smousseur.orbitlab.simulation;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;

/** Reads the values of JPL Horizons kept under {@code src/test/resources/horizons}. */
final class HorizonsReference {

  private HorizonsReference() {}

  /** The lines of a file, comments left out, each split into its fields. */
  static List<String[]> read(String fileName) {
    try (InputStream in =
        Objects.requireNonNull(
            HorizonsReference.class.getResourceAsStream("/horizons/" + fileName), fileName)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8)
          .lines()
          .filter(line -> !line.startsWith("#") && !line.isBlank())
          .map(line -> line.split(","))
          .toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Horizons dates its vectors in TDB. */
  static AbsoluteDate date(String field) {
    return new AbsoluteDate(field, TimeScalesFactory.getTDB());
  }

  /** Three fields in kilometers, or kilometers per second, as a vector in SI units. */
  static Vector3D vector(String[] fields, int first) {
    return new Vector3D(
        1.0e3 * Double.parseDouble(fields[first]),
        1.0e3 * Double.parseDouble(fields[first + 1]),
        1.0e3 * Double.parseDouble(fields[first + 2]));
  }
}
