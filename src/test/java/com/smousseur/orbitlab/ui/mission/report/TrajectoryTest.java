package com.smousseur.orbitlab.ui.mission.report;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPath;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Box;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Colour;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Dot;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Globe;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Line;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Link;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The flight seen from above, on the overview. */
class TrajectoryTest {

  private static final MissionSpec LEO = MadeUpFlight.lowOrbit(400e3, 400e3);
  private static final MissionSpec GEO = MadeUpFlight.geostationary("GEO-001");

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  @Test
  void eachPhaseIsDrawnInItsColourFromWhereTheLastOneEnds() {
    List<Line> lines = pathOf(new MadeUpFlight(), GEO).lines();

    assertEquals(
        List.of(Colour.WHITE, Colour.AMBER, Colour.PINK, Colour.BLUE),
        lines.stream().map(Line::colour).toList());
    for (int i = 1; i < lines.size(); i++) {
      assertArrayEquals(lastOf(lines.get(i - 1)), firstOf(lines.get(i)));
    }
  }

  /** Forty more would only thicken the line. */
  @Test
  void aSingleRevolutionOfTheFinalOrbitIsDrawn() {
    MadeUpFlight flight = MadeUpFlight.lowOrbitFlight();

    assertArrayEquals(
        inKilometers(flight.path().at(7_000.6 + 5_550.0)),
        lastOf(pathOf(flight, LEO).lines().getLast()));
  }

  @Test
  void theWayDownIsDrawnToItsEnd() {
    MadeUpFlight flight = MadeUpFlight.deorbitedFlight();
    List<Line> lines = pathOf(flight, MadeUpFlight.deorbited()).lines();

    assertEquals(
        List.of(Colour.WHITE, Colour.AMBER, Colour.BLUE, Colour.PINK),
        lines.stream().map(Line::colour).toList());
    assertArrayEquals(inKilometers(flight.path().at(280_000.0)), lastOf(lines.getLast()));
  }

  /** Seen from the Earth, a revolution around the Moon is a knot on the line. */
  @Test
  void theWayToTheMoonStopsWhereItsOrbitStarts() {
    MadeUpFlight orbit = MadeUpFlight.lunarOrbitFlight();
    assertArrayEquals(
        inKilometers(orbit.path().at(337_710.0)),
        lastOf(pathOf(orbit, MadeUpFlight.lunarOrbit()).lines().getLast()));

    MadeUpFlight flyby = MadeUpFlight.flybyFlight();
    assertArrayEquals(
        inKilometers(flyby.path().at(604_800.0)),
        lastOf(pathOf(flyby, MadeUpFlight.flyby()).lines().getLast()));
  }

  @Test
  void eachBurnAfterTheAscentIsADotThatOpensItsCurves() {
    MadeUpFlight flight = new MadeUpFlight();
    List<Dot> dots = pathOf(flight, GEO).dots();

    assertEquals(
        List.of("Parking 1", "Parking 2", "GTO injection", "Trim"),
        dots.stream().map(Dot::name).toList());
    assertEquals(new Link("parking", 2), dots.get(2).link());
    assertArrayEquals(
        inKilometers(flight.path().at(9_047.5)),
        new long[] {dots.get(2).x(), dots.get(2).y()},
        "at the middle of the burn");
  }

  @Test
  void theBodiesAreToScale() {
    List<Globe> alone = pathOf(new MadeUpFlight(), GEO).globes();
    assertEquals(1, alone.size());
    assertEquals("Earth", alone.getFirst().name());
    assertEquals(6_378, alone.getFirst().radius());
    assertNull(alone.getFirst().sphere());

    assertEquals(
        new Globe("Moon", 384_000, 0, 1_737, 66_100L),
        pathOf(MadeUpFlight.flybyFlight(), MadeUpFlight.flyby()).globes().getLast());
  }

  @Test
  void theBoxHoldsEverythingThatIsDrawn() {
    Box around = pathOf(new MadeUpFlight(), GEO).box();
    assertTrue(around.x() <= -6_790 && around.x() + around.width() >= 6_790, around::toString);
    assertTrue(around.y() <= -6_790 && around.y() + around.height() >= 6_790, around::toString);

    Box lunar = pathOf(MadeUpFlight.flybyFlight(), MadeUpFlight.flyby()).box();
    assertEquals(384_000 + 66_100, lunar.x() + lunar.width());
    assertEquals(-66_100, lunar.y());
    assertEquals(66_100, lunar.y() + lunar.height());
  }

  /** The Earth is part of the picture even when a short flight stays on one side of it. */
  @Test
  void theBoxHoldsTheEarthOfAShortFlight() {
    MadeUpFlight flight = new MadeUpFlight();
    flight.leaveTheGroundOnly();
    flight.ascent = null;
    flight.orbit = null;
    flight.upperStageDropped = Double.NaN;
    flight.flightSeconds = 280.0;

    Box box = pathOf(flight, LEO).box();

    assertTrue(box.x() <= -6_378 && box.y() <= -6_378, box::toString);
  }

  @Test
  void theNoteSaysWhatIsSeen() {
    assertEquals(
        "To scale, seen from above the final orbit. One revolution of it is drawn. Each dot is a"
            + " burn.",
        pathOf(new MadeUpFlight(), GEO).note());
    assertEquals(
        "To scale, seen from above the path to the Moon, around a still Earth. Each dot is a burn.",
        pathOf(MadeUpFlight.flybyFlight(), MadeUpFlight.flyby()).note());

    MadeUpFlight lost = new MadeUpFlight();
    lost.leaveTheGroundOnly();
    lost.orbit = null;
    lost.upperStageDropped = Double.NaN;
    lost.flightSeconds = 2_000.0;
    assertEquals("To scale, seen from above.", pathOf(lost, GEO).note());
  }

  private static Path pathOf(MadeUpFlight flight, MissionSpec spec) {
    ReportFigures figures = flight.figuresOf(spec);
    return Trajectory.of(figures, FlightLegs.of(figures));
  }

  private static long[] inKilometers(FlightPath.Point point) {
    return new long[] {Math.round(point.x() / 1_000.0), Math.round(point.y() / 1_000.0)};
  }

  private static long[] firstOf(Line line) {
    return new long[] {line.x()[0], line.y()[0]};
  }

  private static long[] lastOf(Line line) {
    return new long[] {line.x()[line.x().length - 1], line.y()[line.y().length - 1]};
  }
}
