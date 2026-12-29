package com.smousseur.orbitlab.simulation.source;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.ephemeris.BodySample;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScale;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.PVCoordinates;

/**
 * EphemerisSource backed by the on-disk dataset (*.bin), using FileChannel random access.
 *
 * <p>Thread-safe once open: the only mutable state left is each body file's chunk cache, which
 * {@link BodyFile} guards. Several threads do sample one instance — the ephemeris worker filling
 * the windows, and a reader asking beyond a window ({@code
 * SlidingWindowEphemerisBuffer.trySampleOnGrid}) on its own thread.
 */
public final class DatasetEphemerisSource
    implements EphemerisSource, PrefetchingEphemerisSource, AutoCloseable {

  private static final Logger logger = LogManager.getLogger(DatasetEphemerisSource.class);

  // Dataset coverage (as requested)
  private static final TimeScale TAI = TimeScalesFactory.getTAI();
  private static final AbsoluteDate DATASET_T_START = new AbsoluteDate(1990, 1, 1, 0, 0, 0.0, TAI);
  private static final AbsoluteDate DATASET_T_END_EXCL =
      new AbsoluteDate(2101, 1, 1, 0, 0, 0.0, TAI);
  private final Path datasetDir;

  /**
   * Open file handles, one per body, owned by this source for its whole lifetime: they are opened
   * in the constructor and closed only by {@link #close()}. Every other method borrows them.
   */
  private final Map<SolarSystemBody, BodyFile> bodyFiles = new EnumMap<>(SolarSystemBody.class);

  /**
   * Creates a new dataset ephemeris source backed by binary files in the given directory.
   *
   * <p>All solar system body files are opened and indexed immediately. If any body file is missing
   * or invalid, an {@link OrbitlabException} is thrown and all previously opened files are closed.
   *
   * @param datasetDir the directory containing {@code .bin} ephemeris dataset files (one per body)
   * @param chunksInCachePerBody the maximum number of decoded chunks to cache per body
   * @throws OrbitlabException if the directory does not exist or any body file is missing or
   *     invalid
   * @throws IllegalArgumentException if {@code chunksInCachePerBody} is less than 1
   */
  public DatasetEphemerisSource(Path datasetDir, int chunksInCachePerBody) {
    this.datasetDir = Objects.requireNonNull(datasetDir, "datasetDir").toAbsolutePath().normalize();
    if (chunksInCachePerBody < 1) {
      throw new IllegalArgumentException("chunksInCachePerBody must be >= 1");
    }

    if (!Files.isDirectory(this.datasetDir)) {
      throw new OrbitlabException("Ephemeris dataset directory not found: " + this.datasetDir);
    }

    // Open & index all bodies upfront; skip bodies whose dataset file is missing.
    for (SolarSystemBody b : SolarSystemBody.values()) {
      Path p = this.datasetDir.resolve(b.name() + ".bin");
      if (!Files.isRegularFile(p)) {
        logger.warn("No ephemeris dataset file for {} — body will not be available: {}", b, p);
        continue;
      }
      try {
        bodyFiles.put(b, BodyFile.open(b, p, chunksInCachePerBody));
      } catch (IOException e) {
        throw new OrbitlabException(
            "Failed to open ephemeris dataset file: " + p + " (" + e.getMessage() + ")", e);
      } catch (RuntimeException e) {
        throw new OrbitlabException(
            "Invalid ephemeris dataset file: " + p + " (" + e.getMessage() + ")", e);
      }
    }
  }

  /** Dataset coverage lower bound, in TAI. */
  @Override
  public Optional<AbsoluteDate> coverageStart() {
    return Optional.of(DATASET_T_START);
  }

  /** Dataset coverage upper bound (exclusive), in TAI. */
  @Override
  public Optional<AbsoluteDate> coverageEndExclusive() {
    return Optional.of(DATASET_T_END_EXCL);
  }

  // PMD.CloseResource: the handle is borrowed from bodyFiles, not acquired here. Closing it would
  // shut the shared FileChannel and make every later sample of that body fail.
  @Override
  @SuppressWarnings("PMD.CloseResource")
  public BodySample sampleIcrf(SolarSystemBody body, AbsoluteDate date) {
    Objects.requireNonNull(body, "body");
    Objects.requireNonNull(date, "date");

    if (date.compareTo(DATASET_T_START) < 0 || date.compareTo(DATASET_T_END_EXCL) >= 0) {
      throw new OrbitlabException(
          "Date outside ephemeris dataset range: "
              + fmtDate(date)
              + " (expected ["
              + fmtDate(DATASET_T_START)
              + ", "
              + fmtDate(DATASET_T_END_EXCL)
              + "))");
    }

    BodyFile f = bodyFiles.get(body);
    if (f == null) {
      throw new OrbitlabException("No dataset file loaded for body=" + body);
    }

    double offsetSeconds = date.durationFrom(DATASET_T_START);
    int chunkId = f.chunkIdForOffset(offsetSeconds);

    DecodedChunk chunk = f.getDecodedChunk(chunkId);

    // Read whatever the offset, so that the next chunk is already in the cache when the time gets
    // there; prefetch() is the speed-aware way to load further ahead.
    DecodedChunk next = chunkId + 1 < f.chunkCount ? f.getDecodedChunk(chunkId + 1) : null;

    PVCoordinates pv = chunk.samplePv(offsetSeconds, next);
    Rotation rot = chunk.sampleRot(offsetSeconds, next);

    return new BodySample(date, pv, rot);
  }

  // PMD.CloseResource: see sampleIcrf — the handle is borrowed from bodyFiles, never owned here.
  @Override
  @SuppressWarnings("PMD.CloseResource")
  public void prefetch(SolarSystemBody body, AbsoluteDate start, AbsoluteDate end, double speed) {
    Objects.requireNonNull(body, "body");
    Objects.requireNonNull(start, "start");
    Objects.requireNonNull(end, "end");

    BodyFile f = bodyFiles.get(body);
    if (f == null) return;

    AbsoluteDate a = (start.compareTo(end) <= 0) ? start : end;
    AbsoluteDate b = (start.compareTo(end) <= 0) ? end : start;

    if (b.compareTo(DATASET_T_START) < 0 || a.compareTo(DATASET_T_END_EXCL) >= 0) {
      return; // outside dataset => ignore hint
    }

    double aOff = Math.max(0.0, a.durationFrom(DATASET_T_START));
    double bOff = Math.max(0.0, b.durationFrom(DATASET_T_START));

    int c0 = f.chunkIdForOffset(aOff);
    int c1 = f.chunkIdForOffset(bOff);

    // Margin: tune this. 2-4 is usually enough to hide stalls.
    int margin = 3;

    int from = Math.min(c0, c1);
    int to = Math.max(c0, c1);

    if (speed >= 0.0) {
      to = Math.min(f.chunkCount - 1, to + margin);
    } else {
      from = Math.max(0, from - margin);
    }

    for (int c = from; c <= to; c++) {
      f.prefetchDecodedChunk(c);
    }
  }

  @Override
  public void close() {
    bodyFiles.forEach(DatasetEphemerisSource::closeQuietly);
    bodyFiles.clear();
  }

  private static void closeQuietly(SolarSystemBody body, BodyFile file) {
    try {
      file.close();
    } catch (IOException e) {
      logger.warn("Failed to close ephemeris dataset file for {}: {}", body, e.getMessage(), e);
    }
  }

  private static String fmtDate(AbsoluteDate d) {
    // Human readable without depending on Orekit formatting utilities.
    double taiOffset = d.durationFrom(AbsoluteDate.J2000_EPOCH);
    return "TAI+(" + taiOffset + "s from J2000)";
  }
}
