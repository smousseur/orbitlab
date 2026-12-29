package com.smousseur.orbitlab.tools.ephemerisgen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.ephemeris.BodySample;
import com.smousseur.orbitlab.simulation.source.DatasetEphemerisSource;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.function.ToDoubleFunction;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.orekit.frames.Frame;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;

/**
 * Reads a freshly written two-day dataset across its midnight.
 *
 * <p>A chunk of the dataset covers one day and stores nothing at its closing midnight, so the last
 * step of every day has no stored point to end on. Read inside its own chunk, that step froze the
 * rotation of every body, then made it jump.
 */
class EphemerisDatasetMidnightTest {

  private static final double DAY = 86_400.0;

  /**
   * The Earth and the Moon with the steps of the shipped dataset; Mars with steps that do not
   * divide the day, whose last one is therefore shorter than the others.
   */
  private static final Map<SolarSystemBody, BodyGenerationParams> STEPS =
      Map.of(
          SolarSystemBody.EARTH, new BodyGenerationParams(300.0, 600.0, DAY),
          SolarSystemBody.MOON, new BodyGenerationParams(60.0, 300.0, DAY),
          SolarSystemBody.MARS, new BodyGenerationParams(500.0, 700.0, DAY));

  /** On each side of midnight; no step is longer. */
  private static final double WATCHED_SECONDS = 700.0;

  private static final double ROTATION_TOLERANCE_DEG = 1.0e-3;

  private static final double POSITION_TOLERANCE_M = 1.0;

  @TempDir private static Path datasetDir;

  private static AbsoluteDate datasetStart;

  @BeforeAll
  static void writeTwoDays() throws Exception {
    OrekitService.get().initialize();
    datasetStart = new AbsoluteDate(1990, 1, 1, 0, 0, 0.0, TimeScalesFactory.getTAI());
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      for (SolarSystemBody body : STEPS.keySet()) {
        writeBody(body, pool);
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void theEarthKeepsTurningUntilMidnight() {
    assertEquals(0.0, worstRotationErrorDeg(SolarSystemBody.EARTH), ROTATION_TOLERANCE_DEG);
  }

  @Test
  void theMoonKeepsTurningUntilMidnight() {
    assertEquals(0.0, worstRotationErrorDeg(SolarSystemBody.MOON), ROTATION_TOLERANCE_DEG);
  }

  @Test
  void aLastStepShorterThanTheOthersIsReadAtItsOwnLength() {
    assertEquals(0.0, worstRotationErrorDeg(SolarSystemBody.MARS), ROTATION_TOLERANCE_DEG);
    assertEquals(0.0, worstPositionErrorMeters(SolarSystemBody.MARS), POSITION_TOLERANCE_M);
  }

  @Test
  void positionsStayExactAcrossMidnight() {
    assertEquals(0.0, worstPositionErrorMeters(SolarSystemBody.EARTH), POSITION_TOLERANCE_M);
    assertEquals(0.0, worstPositionErrorMeters(SolarSystemBody.MOON), POSITION_TOLERANCE_M);
  }

  private static double worstRotationErrorDeg(SolarSystemBody body) {
    Frame icrf = OrekitService.get().icrf();
    Frame bodyFrame = OrekitService.get().body(body).getBodyOrientedFrame();
    return worstAroundMidnight(
        body,
        sample ->
            Math.toDegrees(
                Rotation.distance(
                    sample.rotationIcrf(),
                    icrf.getTransformTo(bodyFrame, sample.date()).getRotation())));
  }

  private static double worstPositionErrorMeters(SolarSystemBody body) {
    Frame icrf = OrekitService.get().icrf();
    return worstAroundMidnight(
        body,
        sample ->
            sample
                .pvIcrf()
                .getPosition()
                .distance(OrekitService.get().body(body).getPosition(sample.date(), icrf)));
  }

  private static double worstAroundMidnight(
      SolarSystemBody body, ToDoubleFunction<BodySample> error) {
    AbsoluteDate midnight = datasetStart.shiftedBy(DAY);
    double worst = 0.0;
    try (DatasetEphemerisSource source = new DatasetEphemerisSource(datasetDir, 4)) {
      for (double t = -WATCHED_SECONDS; t <= WATCHED_SECONDS; t += 7.0) {
        worst =
            Math.max(worst, error.applyAsDouble(source.sampleIcrf(body, midnight.shiftedBy(t))));
      }
    }
    return worst;
  }

  private static void writeBody(SolarSystemBody body, ExecutorService pool) throws Exception {
    BodyGenerationParams steps = STEPS.get(body);
    GeneratorConfigV1 config =
        new GeneratorConfigV1(
            Path.of("orekit-data.zip"),
            "0",
            datasetDir,
            List.of(body),
            0.0,
            2 * DAY,
            2,
            1,
            2,
            2,
            3,
            Map.of(body, steps));
    new BodyFileWriterV1(
            config,
            body,
            steps,
            datasetStart,
            datasetStart.shiftedBy(2 * DAY),
            2 * DAY,
            pool,
            new Semaphore(2, true))
        .generateAndWrite();
  }
}
