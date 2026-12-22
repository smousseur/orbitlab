package com.smousseur.orbitlab.ui.timeline.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.ui.timeline.mission.TimeAxis.Caption;
import com.smousseur.orbitlab.ui.timeline.mission.TimeAxis.Tick;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/** The projection and the graduations of a part of the flight. */
class TimeAxisCloseTest {

  private static final AbsoluteDate T0 = AbsoluteDate.J2000_EPOCH;
  private static final double FLIGHT = 302_690.0;
  private static final float CHARACTER = 6f;
  private final TimeAxis whole = new TimeAxis(T0, T0.shiftedBy(FLIGHT), 14f, 572f);

  @Test
  void theTrackRunsFromOneEndOfThePartToTheOther() {
    TimeAxis axis = showing(1_000.0, 200.0);
    assertEquals(14f, axis.offsetToX(1_000.0));
    assertEquals(586f, axis.offsetToX(1_200.0));
    assertEquals(1_100.0, axis.xToTime(300f).durationFrom(T0), 1e-3);
    assertTrue(axis.shows(T0.shiftedBy(1_100.0)));
    assertFalse(axis.shows(T0.shiftedBy(999.0)));
    assertEquals(T0, axis.start());
  }

  @Test
  void theAscentIsReadFromTheLaunch() {
    assertEquals(
        List.of("T+0", "T+30s", "T+1min", "T+1min30", "T+2min", "T+2min30", "T+3min"),
        labels(showing(0.0, 200.0)));
  }

  @Test
  void farIntoTheFlightTheFirstIsWholeAndTheOthersSayWhatChanges() {
    assertEquals(
        List.of("T+3d 08:04:30", "04:45", "05:00", "05:15", "05:30", "05:45", "06:00", "06:15"),
        labels(showing(288_265.0, 120.0)));
    assertEquals(
        List.of("T+3d 08:10", "08:20", "08:30", "08:40", "08:50", "09:00"),
        labels(showing(288_300.0, 3_300.0)));
    assertEquals("T+01:04:30", labels(showing(3_865.0, 120.0)).getFirst());
  }

  @Test
  void noTwoGraduationsReadTheSameAndTheirCaptionsKeepApart() {
    for (double length = 60.0; length < FLIGHT; length *= 1.5) {
      for (double from = 0.0; from < FLIGHT - length; from += FLIGHT / 97.0) {
        TimeAxis axis = showing(from, length);
        List<String> labels = labels(axis);
        String where = length + " s from " + from + ": " + labels;
        assertEquals(labels.size(), new HashSet<>(labels).size(), where);
        assertTrue(labels.size() >= 3 && labels.size() <= TimeAxis.MAX_MAJOR_TICKS, where);
        float end = 0f;
        for (Caption caption : axis.captions(text -> text.length() * CHARACTER)) {
          assertTrue(caption.left() >= end, where);
          end = caption.left() + caption.width();
        }
      }
    }
  }

  private TimeAxis showing(double from, double length) {
    return whole.showing(new TimeView(FLIGHT, from, length));
  }

  private static List<String> labels(TimeAxis axis) {
    return axis.majorTicks().stream().map(Tick::label).toList();
  }
}
