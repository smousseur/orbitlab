package com.smousseur.orbitlab.simulation.mission.operation;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.disposal.DeorbitTail;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropellantBudget;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class MissionFactoryTest {

  private static final double S1_CAPACITY = 1_233_000;

  /**
   * Propellant loaded into the launcher's parallel block, whose two entries fly as one burn since
   * {@code PHY-8 / L2}.
   */
  private static double blockLoad(List<Vehicle> vehicles) {
    return vehicles.get(0).propellantLoad() + vehicles.get(1).propellantLoad();
  }

  private static final double S2_CAPACITY = 107_500;

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  private static Map<String, Object> baseValues() {
    Map<String, Object> values = new HashMap<>();
    values.put("MISSION_NAME", "Wizard mission");
    values.put("LAUNCH_SITE_LAT", 5.23);
    values.put("LAUNCH_SITE_LONG", -52.77);
    values.put("LAUNCH_SITE_ALT", 0.0);
    values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
    values.put("PAYLOAD_TYPE", "EARTH_OBS_SAT");
    values.put("PAYLOAD_MASS", 10_000.0);
    values.put("LEO_PERIGEE_ALT", 400.0);
    values.put("LEO_APOGEE_ALT", 400.0);
    values.put("GTO_PARKING_ALT", 400.0);
    return values;
  }

  private static List<Vehicle> stackOf(Mission mission) {
    return assertInstanceOf(VehicleStack.class, mission.getVehicle()).vehicles();
  }

  /**
   * MIS-4 / L5 §6.2 — a lunar flyby built from wizard values, where until this lot the factory
   * refused by naming the lot that would fill it.
   */
  @Test
  void lunarFromWizard_periluneInMeters_parkingFromTheMissionConstant() {
    Map<String, Object> values = baseValues();
    values.put("LAUNCH_SITE_LAT", 28.562);
    values.put("LAUNCH_SITE_LONG", -80.577);
    values.put("LAUNCH_SITE_ALT", 3.0);
    values.put("PAYLOAD_TYPE", "LUNAR_PROBE");
    values.put("PAYLOAD_MASS", 2_000.0);
    values.put("LUNAR_PERILUNE_ALT", 100.0);

    MissionSpec spec = MissionFactory.specFromWizardValues(values, MissionType.LUNAR_FLYBY);
    MissionSpec.Lunar lunar = assertInstanceOf(MissionSpec.Lunar.class, spec);
    assertEquals(100_000.0, lunar.periluneAltitude(), 1e-6, "perilune in meters");
    assertEquals(
        LunarFlybyMission.DEFAULT_PARKING_ALTITUDE,
        lunar.parkingAltitude(),
        1e-6,
        "the parking altitude is the mission's constant, not a wizard field");
    assertEquals(
        0.0, lunar.configuration().payload().propellantLoad(), 1e-9, "the payload flies inert");
    assertInstanceOf(
        LunarFlybyMission.class, MissionComposer.compose(lunar, OptimizationType.FAST));
  }

  /**
   * PHY-2 / L5: a mission created through the wizard flies drag-on by default. The atmosphere is
   * not a wizard field, so the default is applied here, at the single production origin — which is
   * why a spec assembled by hand still defaults to {@code NONE}. The default reaches the composed
   * mission, not just the spec.
   */
  @Test
  void wizardMission_defaultsToDragOn() {
    MissionSpec spec = MissionFactory.specFromWizardValues(baseValues(), MissionType.LEO);
    assertEquals(AtmosphereModel.NRLMSISE, spec.atmosphere());

    Mission mission =
        MissionFactory.fromWizardValues(baseValues(), MissionType.LEO, OptimizationType.FAST);
    assertEquals(AtmosphereModel.NRLMSISE, mission.getAtmosphere());
  }

  /** The top stage is sized by the budget, not filled to capacity. */
  @Test
  void lunarFromWizard_topStageIsSizedByTheBudget() {
    Map<String, Object> values = baseValues();
    values.put("PAYLOAD_TYPE", "LUNAR_PROBE");
    values.put("PAYLOAD_MASS", 2_000.0);
    values.put("LUNAR_PERILUNE_ALT", 100.0);

    Mission mission = MissionFactory.fromWizardValues(values, MissionType.LUNAR_FLYBY);
    List<Vehicle> vehicles = stackOf(mission);
    assertEquals(S1_CAPACITY, blockLoad(vehicles), 1e-6, "the whole block flies full in v1");
    double s2Load = vehicles.get(2).propellantLoad();
    assertTrue(s2Load > 0 && s2Load < S2_CAPACITY, () -> "sized S2 load, got " + s2Load);
    assertEquals(2_000, vehicles.get(3).getMass(), 1e-6, "payload mass as entered, no AKM");
  }

  /** The values of the lunar orbit L0 measured from Kourou, Falcon Heavy, 2 000 kg orbiter. */
  private static Map<String, Object> kourouLunarValues(String payloadId) {
    Map<String, Object> values = baseValues();
    values.put("LAUNCH_SITE_LAT", 5.236);
    values.put("LAUNCH_SITE_LONG", -52.775);
    values.put("PAYLOAD_TYPE", payloadId);
    values.put("PAYLOAD_MASS", 2_000.0);
    values.put("LUNAR_ORBIT_ALT", 100.0);
    values.put("LUNAR_PERILUNE_ALT", 100.0);
    return values;
  }

  /**
   * A lunar orbit whose window chose a plane is sized and composed on that plane: the two derived
   * keys reach the spec, the budget charges the ascent at the plane's azimuth rather than due east,
   * and the composed chain carries the plane. Without the keys it is the due-east mission of
   * before, loads included, to the bit.
   */
  @Test
  void lunarOrbitPlane_reachesTheSpecTheBudgetAndTheChain() {
    Map<String, Object> values = kourouLunarValues("LUNAR_ORBITER");
    MissionSpec.LunarOrbit dueEast =
        assertInstanceOf(
            MissionSpec.LunarOrbit.class,
            MissionFactory.specFromWizardValues(values, MissionType.LUNAR_ORBIT));
    values.put("LUNAR_PLANE_INCLINATION", 9.0);
    values.put("LUNAR_PLANE_BRANCH", "DESCENDING");
    MissionSpec.LunarOrbit planed =
        assertInstanceOf(
            MissionSpec.LunarOrbit.class,
            MissionFactory.specFromWizardValues(values, MissionType.LUNAR_ORBIT));

    LaunchPlane plane = LaunchPlane.ofDegrees(9.0, NodeBranch.DESCENDING);
    assertFalse(dueEast.hasPlane(), "no key, no plane");
    assertEquals(LaunchPlane.dueEast(5.236), dueEast.launchPlane());
    assertEquals(plane, planed.plane());
    assertArrayEquals(
        lunarOrbitLoads(FastMath.PI / 2), dueEast.configuration().propellantLoads(), 0.0);
    double[] atPlane = lunarOrbitLoads(plane.launchAzimuth(FastMath.toRadians(5.236)));
    assertArrayEquals(atPlane, planed.configuration().propellantLoads(), 0.0);
    assertTrue(
        atPlane[2] > dueEast.configuration().propellantLoads()[2],
        "a plane south of east banks less of the entrainment, so the upper stage is loaded more");
    LunarOrbitMission mission =
        assertInstanceOf(
            LunarOrbitMission.class, MissionComposer.compose(planed, OptimizationType.FAST));
    assertEquals(plane, mission.getLaunchPlane());
    assertEquals(
        LaunchPlane.dueEast(5.236),
        assertInstanceOf(
                LunarOrbitMission.class, MissionComposer.compose(dueEast, OptimizationType.FAST))
            .getLaunchPlane());
  }

  /** The flyby's half of the same property: its own budget branch, its own chain. */
  @Test
  void lunarFlybyPlane_reachesTheBudgetAndTheChain() {
    Map<String, Object> values = kourouLunarValues("LUNAR_PROBE");
    values.put("LUNAR_PLANE_INCLINATION", 9.0);
    values.put("LUNAR_PLANE_BRANCH", "DESCENDING");
    MissionSpec.Lunar planed =
        assertInstanceOf(
            MissionSpec.Lunar.class,
            MissionFactory.specFromWizardValues(values, MissionType.LUNAR_FLYBY));

    LaunchPlane plane = LaunchPlane.ofDegrees(9.0, NodeBranch.DESCENDING);
    assertEquals(plane, planed.plane());
    double[] expected =
        PropellantBudget.loadsForLunar(
                Launchers.FALCON_HEAVY,
                Payloads.byId("LUNAR_PROBE").toSpacecraft(2_000.0, 0.0),
                LunarFlybyMission.DEFAULT_PARKING_ALTITUDE,
                5.236,
                plane.launchAzimuth(FastMath.toRadians(5.236)))
            .launcherLoads();
    assertArrayEquals(expected, planed.configuration().propellantLoads(), 0.0);
    LunarFlybyMission mission =
        assertInstanceOf(
            LunarFlybyMission.class, MissionComposer.compose(planed, OptimizationType.FAST));
    assertEquals(plane, mission.getLaunchPlane());
  }

  private static double[] lunarOrbitLoads(double azimuth) {
    return PropellantBudget.loadsForLunarOrbit(
            Launchers.FALCON_HEAVY,
            Payloads.byId("LUNAR_ORBITER"),
            2_000.0,
            LunarOrbitMission.DEFAULT_PARKING_ALTITUDE,
            100_000.0,
            5.236,
            azimuth)
        .launcherLoads();
  }

  /**
   * Exit criteria of spec 06 I2 (vehicle mass reflects the entered payload) and I3 (loads sized per
   * mission: S1 full, S2 well under capacity for LEO 400 km).
   */
  @Test
  void leoFromWizard_payloadReflected_andS2SizedByBudget() {
    Mission mission = MissionFactory.fromWizardValues(baseValues(), MissionType.LEO);
    assertInstanceOf(EarthOrbitMission.class, mission);

    List<Vehicle> vehicles = stackOf(mission);
    assertEquals(S1_CAPACITY, blockLoad(vehicles), 1e-6, "the whole block flies full in v1");
    double s2Load = vehicles.get(2).propellantLoad();
    assertTrue(s2Load > 0 && s2Load < 0.5 * S2_CAPACITY, () -> "sized S2 load, got " + s2Load);

    // The payload leaves the pad with propellant in it since PHY-8 / L6: 10 t of satellite plus the
    // 76.7 kg its 15 m/s budget costs at Isp 220 with the standard 10 % margin. Nothing burns it
    // before PHY-6 -- a direct chain
    // keeps its upper stage, which is what flies the trim -- so what it does today is ride up.
    Vehicle payload = vehicles.get(3);
    assertEquals(10_000, payload.dryMass(), 1e-6, "dry mass as entered");
    assertEquals(76.745, payload.propellantLoad(), 1e-3, "its own ΔV budget, sized");
    assertEquals(10_076.745, payload.getMass(), 1e-3, "and the launcher lifts both");
  }

  @Test
  void geoFromWizard_akmSized_andS2HeavierThanLeo() {
    Map<String, Object> values = baseValues();
    values.put("PAYLOAD_TYPE", "GEO_SAT");
    values.put("PAYLOAD_MASS", 2_000.0);
    Mission geoMission = MissionFactory.fromWizardValues(values, MissionType.GEO);
    assertInstanceOf(GEOMission.class, geoMission);

    Mission leoMission = MissionFactory.fromWizardValues(baseValues(), MissionType.LEO);

    List<Vehicle> geoVehicles = stackOf(geoMission);
    Vehicle propelledPayload = geoVehicles.get(3);
    assertEquals(2_000, propelledPayload.dryMass(), 1e-6);
    assertTrue(
        propelledPayload.propellantLoad() > 1_000 && propelledPayload.propellantLoad() <= 2_000,
        () -> "sized AKM load expected, got " + propelledPayload.propellantLoad());

    double geoS2 = geoVehicles.get(2).propellantLoad();
    double leoS2 = stackOf(leoMission).get(2).propellantLoad();
    // 1.4x since the top stage carries an insertion reserve (PHY-8): a common addend compresses
    // the ratio without touching the ordering, which is what this asserts. Measured 14 735 against
    // 9 834.
    assertTrue(
        geoS2 > 1.4 * leoS2,
        () ->
            String.format(
                "GEO S2 load (%.0f) must stay well above LEO S2 load (%.0f)", geoS2, leoS2));
  }

  /**
   * The wizard filters inert payloads out of a GEO mission; this is the net for every other caller,
   * turning what used to be an NPE inside the propagation thread into an explicit refusal.
   */
  @Test
  void geoWithInertPayload_rejected() {
    Map<String, Object> values = baseValues();
    values.put("PAYLOAD_TYPE", "CARGO_MODULE");
    values.put("PAYLOAD_MASS", 15_000.0);
    assertThrows(
        IllegalArgumentException.class,
        () -> MissionFactory.fromWizardValues(values, MissionType.GEO));
  }

  @Test
  void nonPositivePayloadMass_fallsBackToCatalogDefault() {
    Map<String, Object> values = baseValues();
    values.put("PAYLOAD_MASS", 0.0);
    Mission mission = MissionFactory.fromWizardValues(values, MissionType.LEO);
    assertEquals(10_000, stackOf(mission).get(3).dryMass(), 1e-6);
  }

  @Test
  void unknownLauncherId_rejected() {
    Map<String, Object> values = baseValues();
    values.put("LAUNCHER_TYPE", "SATURN_V");
    assertThrows(
        IllegalArgumentException.class,
        () -> MissionFactory.fromWizardValues(values, MissionType.LEO));
  }

  @Test
  void missingValue_rejected() {
    Map<String, Object> values = baseValues();
    values.remove("LEO_PERIGEE_ALT");
    assertThrows(
        IllegalArgumentException.class,
        () -> MissionFactory.fromWizardValues(values, MissionType.LEO));
  }

  // --- MIS-7 P2: the inclination the wizard hands over ---

  private static MissionSpec.EarthOrbit earthOrbitSpec(Map<String, Object> values) {
    return assertInstanceOf(
        MissionSpec.EarthOrbit.class, MissionFactory.specFromWizardValues(values, MissionType.LEO));
  }

  /**
   * The non-regression rule, and the reason the wizard omits the key rather than publishing the
   * derived value: an absent inclination must rebuild the plane from the latitude <b>in double</b>.
   * Comparing against {@code dueEast} rather than against a literal is deliberate — it is the one
   * comparison that stays true if the latitude ever changes.
   */
  @Test
  void absentInclination_isTheSitesFreePlane() {
    MissionSpec.EarthOrbit spec = earthOrbitSpec(baseValues());
    LaunchPlane expected = LaunchPlane.dueEast(5.23);

    assertEquals(expected.targetInclination(), spec.targetInclination(), 0.0, "exactly due east");
    assertEquals(NodeBranch.ASCENDING, spec.nodeBranch());
    assertFalse(
        spec.launchPlane().commands(FastMath.toRadians(5.23)),
        "a free plane must not be flown as a commanded one");
  }

  /** A blank entry is an absent one: it means the field was cleared, not that 0° was asked for. */
  @Test
  void blankInclination_isTheSitesFreePlane() {
    Map<String, Object> values = baseValues();
    values.put("TARGET_INCLINATION", "  ");
    assertEquals(
        LaunchPlane.dueEast(5.23).targetInclination(),
        earthOrbitSpec(values).targetInclination(),
        0.0);
  }

  @Test
  void polarInclination_isCarriedToTheSpec() {
    Map<String, Object> values = baseValues();
    values.put("TARGET_INCLINATION", 90.0);
    MissionSpec.EarthOrbit spec = earthOrbitSpec(values);

    assertEquals(90.0, FastMath.toDegrees(spec.targetInclination()), 1e-9);
    assertTrue(
        spec.launchPlane().commands(FastMath.toRadians(5.23)),
        "a polar target must be flown as a commanded plane");
  }

  /** The wizard writes doubles, a hand-assembled map may well write text. Both are read. */
  @Test
  void inclinationGivenAsText_isRead() {
    Map<String, Object> values = baseValues();
    values.put("TARGET_INCLINATION", "98.19");
    assertEquals(98.19, FastMath.toDegrees(earthOrbitSpec(values).targetInclination()), 1e-9);
  }

  /**
   * Refused, not clamped. The message has to name the reachable band, because it is the one the
   * wizard shows the user.
   */
  @Test
  void unreachableInclination_isRefusedWithTheReachableBand() {
    Map<String, Object> values = baseValues();
    values.put("TARGET_INCLINATION", 2.0);
    OrbitlabException error =
        assertThrows(
            OrbitlabException.class,
            () -> MissionFactory.specFromWizardValues(values, MissionType.LEO));
    assertTrue(error.getMessage().contains("5.230"), () -> "no reachable bound named: " + error);
  }

  @Test
  void unreadableInclination_isRefused() {
    Map<String, Object> values = baseValues();
    values.put("TARGET_INCLINATION", "polar");
    assertThrows(
        OrbitlabException.class,
        () -> MissionFactory.specFromWizardValues(values, MissionType.LEO));
  }

  // --- MIS-2: the target node ---

  @Test
  void noTargetNode_meansNoWindowToWaitFor() {
    assertFalse(earthOrbitSpec(baseValues()).hasTargetRaan());
  }

  @Test
  void blankTargetNode_isAnAbsentOne() {
    Map<String, Object> values = baseValues();
    values.put("TARGET_RAAN", "  ");
    assertFalse(earthOrbitSpec(values).hasTargetRaan());
  }

  @Test
  void targetNode_isCarriedToTheSpec() {
    Map<String, Object> values = baseValues();
    values.put("TARGET_RAAN", 120.0);
    assertEquals(120.0, earthOrbitSpec(values).targetRaan(), 1e-9);
  }

  @Test
  void targetNodeGivenAsText_isRead() {
    Map<String, Object> values = baseValues();
    values.put("TARGET_RAAN", "42.5");
    assertEquals(42.5, earthOrbitSpec(values).targetRaan(), 1e-9);
  }

  /**
   * Refused rather than degraded to "no target": the horizon may fall back on a derived default
   * because a duration is a preference, but a node that could not be read is an intention, and
   * dropping it would launch the mission at the typed date as if nothing had been asked for.
   */
  @Test
  void unreadableTargetNode_isRefused() {
    Map<String, Object> values = baseValues();
    values.put("TARGET_RAAN", "iss");
    assertThrows(
        OrbitlabException.class,
        () -> MissionFactory.specFromWizardValues(values, MissionType.LEO));
  }

  // --- MIS-7 P2.e: what the wizard's launcher step dry-runs before submitting ---

  private static Map<String, Object> meoValues(String launcherId, String payloadId) {
    Map<String, Object> values = baseValues();
    values.put("LAUNCHER_TYPE", launcherId);
    values.put("PAYLOAD_TYPE", payloadId);
    values.put("PAYLOAD_MASS", 2_000.0);
    values.put("LEO_PERIGEE_ALT", 20_200.0);
    values.put("LEO_APOGEE_ALT", 20_200.0);
    values.put("TARGET_INCLINATION", 55.0);
    return values;
  }

  /**
   * The refusal the wizard shows on its launcher step: the satellite flies the apogee burn itself,
   * whatever the launcher, and a station-keeping thruster is nowhere near it. What matters as much
   * as the refusal is its <b>wording</b> — it is shown verbatim, so it has to name what is missing
   * and the way out.
   */
  @Test
  void mediumEarthOrbit_withoutAnApogeeKickMotor_isRefusedByName() {
    for (String launcherId : List.of("FALCON_HEAVY", "ARIANE_64")) {
      Map<String, Object> values = meoValues(launcherId, "EARTH_OBS_SAT");
      OrbitlabException error =
          assertThrows(
              OrbitlabException.class,
              () -> MissionFactory.fromWizardValues(values, MissionType.LEO),
              launcherId);

      String message = error.getMessage();
      assertTrue(message.contains("EARTH_OBS_SAT"), () -> "payload not named: " + message);
      assertTrue(message.contains("m/s"), () -> "missing ΔV not named: " + message);
      assertTrue(message.contains("kick motor"), () -> "no way out offered: " + message);
    }
  }

  /**
   * A full tank that covers the ideal burn and not the real one strands the satellite short of its
   * orbit, with nothing left. The refusal names the heaviest mass that arrives, and that mass has
   * to be accepted as it reads.
   */
  @Test
  void aSatelliteTooHeavyForItsTank_isRefused_andTheMassNamedIsAccepted() {
    Map<String, Object> geo = baseValues();
    geo.put("LAUNCH_SITE_LAT", 28.5);
    geo.put("PAYLOAD_TYPE", "GEO_SAT");
    assertHeaviestMassNamed(2_409, geo, MissionType.GEO);
    assertHeaviestMassNamed(3_376, meoValues("ARIANE_64", "GEO_SAT"), MissionType.LEO);
  }

  private static void assertHeaviestMassNamed(
      double expected, Map<String, Object> values, MissionType type) {
    values.put("PAYLOAD_MASS", expected + 100.0);
    String message =
        assertThrows(RuntimeException.class, () -> MissionFactory.fromWizardValues(values, type))
            .getMessage();
    Matcher named = Pattern.compile("(\\d+) kg or less").matcher(message);
    assertTrue(named.find(), () -> "no mass offered: " + message);
    double heaviest = Double.parseDouble(named.group(1));
    assertEquals(expected, heaviest, 2.0, message);

    values.put("PAYLOAD_MASS", heaviest);
    assertInstanceOf(GEOMission.class, MissionFactory.fromWizardValues(values, type));
    values.put("PAYLOAD_MASS", heaviest + 1.0);
    assertThrows(RuntimeException.class, () -> MissionFactory.fromWizardValues(values, type));
  }

  /** The same target composes with a payload that can take the apogee burn over. */
  @Test
  void mediumEarthOrbit_withAnApogeeKickMotor_composes() {
    Mission mission =
        MissionFactory.fromWizardValues(meoValues("FALCON_HEAVY", "GEO_SAT"), MissionType.LEO);
    assertInstanceOf(GEOMission.class, mission);
  }

  /**
   * The budget has to follow the plane, not the latitude: a polar launch loses the whole 463 m/s of
   * eastward entrainment the due-east one banks, so it is sized heavier. This is what makes the
   * single line of §14.1.3 enough — nothing downstream had to be told about the plane.
   */
  @Test
  void commandedPlane_reachesThePropellantBudget() {
    Map<String, Object> polarValues = baseValues();
    polarValues.put("TARGET_INCLINATION", 90.0);

    double dueEastLoad = earthOrbitSpec(baseValues()).configuration().propellantLoads()[2];
    double polarLoad = earthOrbitSpec(polarValues).configuration().propellantLoads()[2];

    assertTrue(
        polarLoad > dueEastLoad,
        () -> "polar S2 load " + polarLoad + " kg should exceed due-east " + dueEastLoad + " kg");
  }

  /** The azimuth {@code MissionFactory} derives for an uncommanded (due-east) LEO target. */
  private static double dueEastAzimuth(double latitudeDeg) {
    return LaunchPlane.dueEast(latitudeDeg).launchAzimuth(FastMath.toRadians(latitudeDeg));
  }

  /**
   * Independent of the {@code PayloadModel}-taking {@code loadsForLeo} overloads: the launcher
   * loads the factory produces with no key must match what the {@code Spacecraft}-taking form
   * computes for the same payload mass, by {@code sizeTopStage} on {@code getMass()} alone.
   */
  @Test
  void absentDeorbit_leavesThePayloadAndLoadsBitForBitUnchanged() {
    MissionSpec.EarthOrbit spec = earthOrbitSpec(baseValues());
    assertFalse(spec.deorbits());

    Spacecraft payload = spec.configuration().payload();
    assertEquals(
        Payloads.EARTH_OBSERVATION_SAT.toSpacecraft(10_000.0, payload.propellantLoad()), payload);

    double azimuth = dueEastAzimuth(5.23);
    double[] expected =
        PropellantBudget.loadsForLeo(
            Launchers.FALCON_HEAVY,
            Payloads.EARTH_OBSERVATION_SAT.toSpacecraft(10_000.0, payload.propellantLoad()),
            400_000.0,
            5.23,
            azimuth);

    assertArrayEquals(expected, spec.configuration().propellantLoads(), 0.0);
  }

  @Test
  void deorbitTrue_sizesTheReserveOnTheTargetAndAttachesATail() {
    Map<String, Object> values = baseValues();
    values.put("DEORBIT", Boolean.TRUE);
    MissionSpec.EarthOrbit spec = earthOrbitSpec(values);

    double expectedReserve =
        PropellantBudget.disposalReserveFor(
            Payloads.EARTH_OBSERVATION_SAT,
            10_000.0,
            400_000.0,
            DeorbitTail.REENTRY_PERIGEE_ALTITUDE_M);
    assertEquals(expectedReserve, spec.configuration().payload().disposalReserve(), 1e-9);
    assertTrue(spec.deorbits());

    double azimuth = dueEastAzimuth(5.23);
    PropellantBudget.SizedLoads expectedLoads =
        PropellantBudget.loadsForLeo(
            Launchers.FALCON_HEAVY,
            Payloads.EARTH_OBSERVATION_SAT,
            10_000.0,
            400_000.0,
            5.23,
            azimuth,
            expectedReserve);
    assertArrayEquals(expectedLoads.launcherLoads(), spec.configuration().propellantLoads(), 0.0);

    assertTrue(MissionComposer.compose(spec, OptimizationType.FAST).hasDisposalTail());
  }

  @Test
  void deorbitGivenAsText_behavesAsTrue() {
    Map<String, Object> values = baseValues();
    values.put("DEORBIT", "true");
    assertTrue(earthOrbitSpec(values).deorbits());
  }

  /** The three readers of this key (wizard, factory, workspace mapper) must agree on whitespace. */
  @Test
  void deorbitGivenAsPaddedText_behavesAsTrue() {
    Map<String, Object> values = baseValues();
    values.put("DEORBIT", " true ");
    assertTrue(earthOrbitSpec(values).deorbits());
  }

  @Test
  void deorbitFalse_behavesAsAbsent() {
    Map<String, Object> falseValues = baseValues();
    falseValues.put("DEORBIT", Boolean.FALSE);
    Map<String, Object> textFalseValues = baseValues();
    textFalseValues.put("DEORBIT", "false");

    assertFalse(earthOrbitSpec(falseValues).deorbits());
    assertFalse(earthOrbitSpec(textFalseValues).deorbits());
  }

  /**
   * The reserve is sized on the perigee — the circular-at-perigee convention {@code
   * PropellantBudget.disposalReserveFor} sizes on — not on the apogee that also describes an
   * elliptic target.
   */
  @Test
  void deorbit_onAnEllipse_sizesTheReserveOnThePerigee() {
    Map<String, Object> values = baseValues();
    values.put("LEO_PERIGEE_ALT", 300.0);
    values.put("LEO_APOGEE_ALT", 800.0);
    values.put("DEORBIT", Boolean.TRUE);

    double reserve = earthOrbitSpec(values).configuration().payload().disposalReserve();
    double atPerigee =
        PropellantBudget.disposalReserveFor(
            Payloads.EARTH_OBSERVATION_SAT,
            10_000.0,
            300_000.0,
            DeorbitTail.REENTRY_PERIGEE_ALTITUDE_M);
    double atApogee =
        PropellantBudget.disposalReserveFor(
            Payloads.EARTH_OBSERVATION_SAT,
            10_000.0,
            800_000.0,
            DeorbitTail.REENTRY_PERIGEE_ALTITUDE_M);

    assertEquals(atPerigee, reserve, 1e-9);
    assertNotEquals(atApogee, reserve);
  }

  /**
   * No nominal load means the upper stage is never dropped — {@code MissionComposer}'s own refusal.
   * The no-key counterpart composes on the very same values, which is what proves the key itself
   * triggers the refusal rather than something else about a GEO_SAT flown in LEO.
   */
  @Test
  void deorbit_onAGeoSatWithNoNominalLoad_isRefused() {
    Map<String, Object> values = baseValues();
    values.put("PAYLOAD_TYPE", "GEO_SAT");
    values.put("PAYLOAD_MASS", 2_000.0);

    assertInstanceOf(
        EarthOrbitMission.class, MissionFactory.fromWizardValues(values, MissionType.LEO));

    values.put("DEORBIT", Boolean.TRUE);
    OrbitlabException failure =
        assertThrows(
            OrbitlabException.class,
            () -> MissionFactory.fromWizardValues(values, MissionType.LEO));
    assertTrue(
        failure.getMessage().toLowerCase(Locale.ROOT).contains("upper stage"),
        () -> "the message must name the upper stage staying attached: " + failure.getMessage());
  }

  /** The parking chain carries no deorbit tail, so a reserve routed through it is refused. */
  @Test
  void deorbit_onAMeoTarget_carriesTheReserveButIsRefusedForTheParkingChain() {
    Map<String, Object> values = meoValues("ARIANE_64", "EARTH_OBS_SAT");
    values.put("DEORBIT", Boolean.TRUE);

    MissionSpec.EarthOrbit spec = earthOrbitSpec(values);
    assertTrue(spec.configuration().payload().hasDisposalReserve());

    OrbitlabException failure =
        assertThrows(
            OrbitlabException.class,
            () -> MissionFactory.fromWizardValues(values, MissionType.LEO));
    assertTrue(
        failure.getMessage().toLowerCase(Locale.ROOT).contains("parking"),
        () -> "the message must name the parking chain: " + failure.getMessage());
  }

  @Test
  void deorbit_onGeoValues_isIgnored() {
    Map<String, Object> values = baseValues();
    values.put("PAYLOAD_TYPE", "GEO_SAT");
    values.put("PAYLOAD_MASS", 2_000.0);
    values.put("DEORBIT", Boolean.TRUE);

    MissionSpec spec = MissionFactory.specFromWizardValues(values, MissionType.GEO);
    assertFalse(spec.configuration().payload().hasDisposalReserve());
  }
}
