package com.smousseur.orbitlab.tools.missiongrid;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.OrekitService;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;

/**
 * Three real flights whose figures must add up: nothing appears or vanishes in the mass, no tank
 * burns more than its load, the phases last as long as the flight, and the flight goes where it was
 * asked to.
 *
 * <p>Each brings what the two others do not have: a disposal and a fall to the ground, a kick motor
 * that finishes the job of the launcher, a second body and an insertion around it. The full grid
 * covers the other missions, and is not a test: it takes far longer, and what it finds is to be
 * read, not turned red.
 *
 * <p>{@link ExactRule#REPORT} is left out: the report describes the optimization pass, on which a
 * bare coast lasts no time at all, so it does not equal the flight today.
 */
@EnabledIfSystemProperty(named = "orbitlab.slowTests", matches = "true")
class FlightFiguresTest {

  private record Flight(GridCell cell, AbsoluteDate date) {

    @Override
    public String toString() {
      return cell.id();
    }
  }

  @BeforeAll
  static void initialize() {
    OrekitService.get().initialize();
  }

  static Stream<Flight> flights() {
    AbsoluteDate anyDate = new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC());
    // A date found by the launch window search on the due-east plane, which the mission flies by
    // default: searching for it again would triple the length of the test.
    AbsoluteDate lunarWindow =
        new AbsoluteDate(2026, 12, 26, 4, 39, 18.0, TimeScalesFactory.getUTC());
    return Stream.of(
        new Flight(cell("FH_Kourou_LEO_DEORBIT"), anyDate),
        new Flight(cell("A64_Kourou_GEO"), anyDate),
        new Flight(cell("FH_Canaveral_LUNAR_ORBIT"), lunarWindow));
  }

  @ParameterizedTest
  @MethodSource("flights")
  void theFiguresOfTheFlightAddUp(Flight flight) {
    FlownCell flown = GridFlight.flyAt(flight.cell(), flight.date());

    Map<ExactRule, String> breaches = new EnumMap<>(ExactRule.class);
    for (ExactRule rule : EnumSet.complementOf(EnumSet.of(ExactRule.REPORT))) {
      rule.breach(flown).ifPresent(breach -> breaches.put(rule, breach));
    }
    assertEquals(Map.of(), breaches);
  }

  private static GridCell cell(String id) {
    return Stream.concat(GridCell.base().stream(), GridCell.variants().stream())
        .filter(cell -> cell.id().equals(id))
        .findFirst()
        .orElseThrow();
  }
}
