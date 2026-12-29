package com.smousseur.orbitlab.ui.mission.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.operation.MissionComposer;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.ui.mission.report.FlightLegs.Kind;
import com.smousseur.orbitlab.ui.mission.report.FlightLegs.Leg;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Link;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Where each type of mission is cut into phases, and where its burns fall. */
class FlightLegsTest {

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  static Stream<Arguments> missions() {
    MissionSpec leo = MadeUpFlight.lowOrbit(400e3, 400e3);
    MissionSpec meo = MadeUpFlight.lowOrbit(20_200e3, 20_200e3);
    MissionSpec geo = MadeUpFlight.geostationary("GEO-001");
    return Stream.of(
        Arguments.of(
            leo, MadeUpFlight.lowOrbitFlight(), List.of(Kind.ASCENT, Kind.TRANSFER, Kind.ON_ORBIT)),
        Arguments.of(
            MadeUpFlight.deorbited(),
            MadeUpFlight.deorbitedFlight(),
            List.of(Kind.ASCENT, Kind.TRANSFER, Kind.ON_ORBIT, Kind.DEORBIT)),
        Arguments.of(
            meo,
            new MadeUpFlight(),
            List.of(Kind.ASCENT, Kind.PARKING, Kind.CIRCULARIZATION, Kind.ON_ORBIT)),
        Arguments.of(
            geo,
            new MadeUpFlight(),
            List.of(Kind.ASCENT, Kind.PARKING, Kind.CIRCULARIZATION, Kind.ON_ORBIT)),
        Arguments.of(
            MadeUpFlight.flyby(),
            MadeUpFlight.flybyFlight(),
            List.of(Kind.ASCENT, Kind.PARKING, Kind.MOON)),
        Arguments.of(
            MadeUpFlight.lunarOrbit(),
            MadeUpFlight.lunarOrbitFlight(),
            List.of(Kind.ASCENT, Kind.PARKING, Kind.MOON)));
  }

  @ParameterizedTest
  @MethodSource("missions")
  void eachTypeOfMissionHasItsPhases(MissionSpec spec, MadeUpFlight flight, List<Kind> expected) {
    List<Leg> legs = flight.legs(spec).legs();

    assertEquals(expected, legs.stream().map(Leg::kind).toList());
    assertEquals(0.0, legs.getFirst().from());
    assertEquals(flight.flightSeconds, legs.getLast().to());
    for (int i = 1; i < legs.size(); i++) {
      assertEquals(legs.get(i - 1).to(), legs.get(i).from(), "one starts where the other ends");
    }
  }

  @ParameterizedTest
  @MethodSource("missions")
  void everyBurnIsInOnePhaseAndOpensItsOwnCurves(MissionSpec spec, MadeUpFlight flight) {
    FlightLegs legs = flight.legs(spec);
    List<Integer> burns =
        legs.legs().stream().flatMap(leg -> leg.burns().stream()).sorted().toList();

    assertEquals(IntStream.range(0, flight.burns.size()).boxed().toList(), burns);
    for (int burn : burns) {
      Leg leg = legs.of(burn);
      Link link = legs.linkTo(burn);
      assertTrue(leg.burns().contains(burn));
      assertEquals(leg.kind().tab(), link.tab());
      assertEquals(burn, leg.burns().get(link.burn()));
    }
  }

  @Test
  void anUpperStageThatIsKeptEndsItsPhaseWithItsLastBurn() {
    MadeUpFlight flight = MadeUpFlight.lowOrbitFlight();
    flight.upperStageDropped = Double.NaN;

    Leg transfer = leg(flight.legs(MadeUpFlight.lowOrbit(400e3, 400e3)), Kind.TRANSFER);

    assertEquals(301.0, transfer.from());
    assertEquals(7_000.6, transfer.to());
    assertEquals(
        4_305.0, leg(MadeUpFlight.flybyFlight().legs(MadeUpFlight.flyby()), Kind.PARKING).to());
  }

  /** A payload that trims its orbit by itself does it for the orbit it was sent to. */
  @Test
  void aBurnMadeAfterTheSeparationIsStillOfTheTransfer() {
    MadeUpFlight flight = MadeUpFlight.lowOrbitFlight();
    flight.add(
        MadeUpFlight.burn("Trim", 8_000.0, 30.0, StageRole.KICK, 2.0, 400.0, 0.02), 4e5, 4e5, 5.3);

    Leg transfer = leg(flight.legs(MadeUpFlight.lowOrbit(400e3, 400e3)), Kind.TRANSFER);

    assertEquals(8_030.0, transfer.to());
    assertEquals(3, transfer.burns().size());
  }

  @Test
  void aFlightStoppedBeforeTheMoonIsOnlyOnItsWay() {
    MadeUpFlight flight = MadeUpFlight.flybyFlight();
    flight.flightSeconds = 172_800.0;
    flight.nearTheMoon = null;
    flight.approach = null;

    FlightLegs legs = flight.legs(MadeUpFlight.flyby());

    assertEquals(
        List.of(Kind.ASCENT, Kind.PARKING, Kind.TOWARDS_THE_MOON),
        legs.legs().stream().map(Leg::kind).toList());
    assertFalse(legs.legs().getLast().hasTab());
  }

  /** What is left of a flight that stops there is neither an orbit nor the phase it never began. */
  @Test
  void aFlightThatStopsShortHasOnlyThePhasesItFlew() {
    MadeUpFlight flight = new MadeUpFlight();
    flight.leaveTheGroundOnly();
    flight.upperStageDropped = Double.NaN;
    flight.orbit = null;
    flight.complete = false;
    flight.flightSeconds = 2_000.0;

    for (MissionSpec spec :
        List.of(
            MadeUpFlight.lowOrbit(400e3, 400e3),
            MadeUpFlight.geostationary("GEO-001"),
            MadeUpFlight.flyby())) {
      assertEquals(
          List.of(Kind.ASCENT, Kind.COASTING),
          flight.legs(spec).legs().stream().map(Leg::kind).toList());
    }

    flight.ascent = null;
    FlightLegs broken = flight.legs(MadeUpFlight.flyby());
    assertEquals(List.of(Kind.ASCENT), broken.legs().stream().map(Leg::kind).toList());
    assertFalse(broken.legs().getFirst().hasTab(), "nothing is known of an ascent that is cut");
    assertNull(broken.linkTo(0));
  }

  /** The thrust of the upper stage is 2 500 times that of the payload, whose curves it flattens. */
  @Test
  void theCurvesOfTheCircularizationStartAfterTheUpperStageHasFired() {
    MadeUpFlight flight = new MadeUpFlight();
    flight.upperStageDropped = 9_050.0;

    Leg circularization =
        leg(flight.legs(MadeUpFlight.geostationary("GEO-001")), Kind.CIRCULARIZATION);

    assertEquals(9_050.0, circularization.from());
    assertEquals(9_095.0, circularization.curves().from());
  }

  @Test
  void theCurvesNearTheMoonStayInItsSphere() {
    FlightLegs.Window flyby =
        leg(MadeUpFlight.flybyFlight().legs(MadeUpFlight.flyby()), Kind.MOON).curves();
    FlightLegs.Window orbit =
        leg(MadeUpFlight.lunarOrbitFlight().legs(MadeUpFlight.lunarOrbit()), Kind.MOON).curves();

    assertEquals(new FlightLegs.Window(278_969.0, 399_072.0), flyby);
    assertEquals(new FlightLegs.Window(277_920.0, 344_810.0), orbit, "one revolution of its orbit");
  }

  /** The names the phases are recognized by are those the missions give their stages. */
  @Test
  void theInjectionsAreNamedAsTheMissionsNameThem() {
    for (MissionSpec spec :
        List.of(
            MadeUpFlight.geostationary("GEO-001"),
            MadeUpFlight.flyby(),
            MadeUpFlight.lunarOrbit())) {
      assertEquals(
          1,
          MissionComposer.compose(spec).getStages().stream()
              .filter(stage -> FlightLegs.INJECTIONS.contains(stage.getName()))
              .count());
    }
  }

  private static Leg leg(FlightLegs legs, Kind kind) {
    return legs.legs().stream().filter(leg -> leg.kind() == kind).findFirst().orElseThrow();
  }
}
