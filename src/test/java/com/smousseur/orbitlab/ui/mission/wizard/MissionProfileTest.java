package com.smousseur.orbitlab.ui.mission.wizard;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import com.smousseur.orbitlab.simulation.mission.operation.MissionComposer;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.operation.NodeBranch;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import java.util.EnumSet;
import java.util.Set;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * <b>MIS-7 / P2.a</b> — the mapping between a mission spec and the wizard card it came from.
 *
 * <p>The profile is <em>derived</em> from the spec rather than stored on it, so this fixture is
 * what stands between a polar mission and reopening as a LEO one. It is also the reason {@code
 * MissionProfile} carries no Lemur type: a wizard step could not be built headless, this can.
 */
class MissionProfileTest {

  private static final double KOUROU_LAT = 5.236;

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  /** A spec at the given altitudes and inclination, on a vehicle none of these assertions read. */
  private static MissionSpec.EarthOrbit spec(
      double perigeeAlt, double apogeeAlt, double inclinationDeg) {
    Spacecraft payload = Payloads.byId("EARTH_OBS_SAT").toSpacecraft(8_000.0, 0.0);
    LaunchConfiguration configuration =
        new LaunchConfiguration(
            Launchers.byId("FALCON_HEAVY"),
            new double[] {266_666.0, 133_334.0, 90_000.0},
            payload,
            "EARTH_OBS_SAT");
    return new MissionSpec.EarthOrbit(
        "fixture",
        configuration,
        perigeeAlt,
        apogeeAlt,
        FastMath.toRadians(inclinationDeg),
        NodeBranch.ASCENDING,
        "Kourou",
        KOUROU_LAT,
        -52.769,
        14.0,
        null);
  }

  @Test
  void dueEastLowOrbit_readsAsLeo() {
    assertEquals(MissionProfile.LEO, MissionProfile.of(spec(400_000, 550_000, KOUROU_LAT)));
  }

  @Test
  void inclinedLowOrbit_stillReadsAsLeo() {
    assertEquals(MissionProfile.LEO, MissionProfile.of(spec(400_000, 400_000, 51.6)));
  }

  @Test
  void ninetyDegrees_readsAsPolar() {
    assertEquals(MissionProfile.POLAR, MissionProfile.of(spec(550_000, 550_000, 90.0)));
  }

  /** The inclination the card publishes at each altitude, with the three decimals it shows. */
  @ParameterizedTest
  @CsvSource({"600, 97.788", "700, 98.188", "800, 98.603"})
  void sunSynchronousInclinationAtItsOwnAltitude_readsAsSso(double km, double inclinationDeg) {
    assertEquals(
        inclinationDeg, MissionProfile.SSO.initialInclinationDeg(KOUROU_LAT, km * 1_000.0), 0.0005);

    assertEquals(
        MissionProfile.SSO, MissionProfile.of(spec(km * 1_000.0, km * 1_000.0, inclinationDeg)));
  }

  /** The card would replace the first by 98.188, and the second by an altitude of 600 km. */
  @ParameterizedTest
  @CsvSource({"700, 98.187", "550, 97.593"})
  void aTargetTheSunSynchronousCardCouldNotGiveBack_readsAsLeo(double km, double inclinationDeg) {
    assertEquals(
        MissionProfile.LEO, MissionProfile.of(spec(km * 1_000.0, km * 1_000.0, inclinationDeg)));
  }

  /**
   * The same inclination flown at another altitude is no longer sun-synchronous, and must not be
   * labelled so — this is the one assertion that keeps the SSO test from being a test of
   * "retrograde enough".
   */
  @Test
  void sunSynchronousInclinationAtAnotherAltitude_readsAsLeo() {
    double inclinationDeg =
        FastMath.toDegrees(LaunchPlane.sunSynchronous(700_000.0).targetInclination());
    assertEquals(MissionProfile.LEO, MissionProfile.of(spec(300_000, 300_000, inclinationDeg)));
  }

  /** An ellipse has no single altitude for the formula to work on, so it can never be an SSO. */
  @Test
  void ellipticTargetIsNeverSso() {
    double inclinationDeg =
        FastMath.toDegrees(LaunchPlane.sunSynchronous(700_000.0).targetInclination());
    assertEquals(MissionProfile.LEO, MissionProfile.of(spec(600_000, 800_000, inclinationDeg)));
  }

  /**
   * Past the direct-chain ceiling the profile is MEO whatever the inclination — the ceiling is what
   * {@code MissionComposer} itself routes on, so reading it first is what keeps a 55° MEO from
   * being shown as an ordinary inclined low orbit.
   */
  @Test
  void mediumEarthOrbit_readsAsMeo() {
    assertEquals(MissionProfile.MEO, MissionProfile.of(spec(20_200_000, 20_200_000, 55.0)));
  }

  @Test
  void geoSpec_readsAsGeo() {
    Spacecraft payload = Payloads.byId("GEO_SAT").toSpacecraft(2_000.0, 1_500.0);
    MissionSpec.Geo geo =
        new MissionSpec.Geo(
            "fixture",
            new LaunchConfiguration(
                Launchers.byId("FALCON_HEAVY"),
                new double[] {266_666.0, 133_334.0, 90_000.0},
                payload,
                "GEO_SAT"),
            300_000.0,
            35_786_000.0,
            0.0,
            "Kourou",
            KOUROU_LAT,
            -52.769,
            14.0,
            null);
    assertEquals(MissionProfile.GEO, MissionProfile.of(geo));
  }

  /**
   * Three cards carry a type of their own; the other four are one and the same spec record.
   *
   * <p><b>The count stays at four, and that is the point</b>. {@code earthOrbitProfiles()} used to
   * filter by excluding GEO <em>by name</em>, so the sixth constant would have fallen through it
   * and been handed a perigee/apogee panel. Repairing the filter to read the mission type leaves
   * this number where it was, which is what says the repair is right — and the seventh constant,
   * added by MIS-5 / L7, leaves it there again.
   */
  @Test
  void onlyTheThreeOwnTypedProfilesCarryTheirOwnType() {
    for (MissionProfile profile : MissionProfile.values()) {
      MissionType expected =
          switch (profile) {
            case GEO -> MissionType.GEO;
            case LUNAR -> MissionType.LUNAR_FLYBY;
            case LUNAR_ORBIT -> MissionType.LUNAR_ORBIT;
            default -> MissionType.LEO;
          };
      assertEquals(expected, profile.missionType(), profile.name());
    }
    assertEquals(4, MissionProfile.earthOrbitProfiles().size());
    assertFalse(MissionProfile.earthOrbitProfiles().contains(MissionProfile.GEO));
    assertFalse(MissionProfile.earthOrbitProfiles().contains(MissionProfile.LUNAR));
    assertFalse(MissionProfile.earthOrbitProfiles().contains(MissionProfile.LUNAR_ORBIT));
  }

  /** MIS-4 / L5 §2.1 — the sixth card, and the one aimed at another body. */
  @Test
  void lunarProfileIsFlownAsALunarFlyby() {
    assertEquals(MissionType.LUNAR_FLYBY, MissionProfile.LUNAR.missionType());
    assertEquals(MissionProfile.Availability.WINDOWED, MissionProfile.LUNAR.availability());
    assertEquals(MissionProfile.InclinationMode.NONE, MissionProfile.LUNAR.inclinationMode());
    // i = phi: the chain flies the plane the pad reaches, and NONE means the panel offers no field.
    assertEquals(28.562, MissionProfile.LUNAR.initialInclinationDeg(28.562, 400_000.0), 1e-9);
  }

  /**
   * MIS-4 / L5 §1.3 — the defect the sixth constant makes visible. {@code of} answered GEO for a
   * lunar spec, and the verdict of L4 §1.2 only held because {@code WizardPrefill} threw before
   * reaching it. Now that the prefill fills, the wrong card would light in silence.
   */
  @Test
  void lunarSpecLightsTheLunarCard() {
    MissionSpec.Lunar lunar =
        new MissionSpec.Lunar(
            "fixture",
            LaunchConfiguration.fullyLoaded(
                Launchers.FALCON_HEAVY, Payloads.LUNAR_PROBE.toSpacecraft(2_000.0, 0.0)),
            400_000.0,
            100_000.0,
            "Cape Canaveral",
            28.562,
            -80.577,
            3.0,
            null,
            null);
    assertEquals(MissionProfile.LUNAR, MissionProfile.of(lunar));
  }

  /** A profile's default altitude has to be one its own sliders can show. */
  @Test
  void everyProfileDefaultSitsInsideItsBand() {
    for (MissionProfile profile : MissionProfile.values()) {
      MissionProfile.AltitudeRange band = profile.altitudes();
      assertTrue(band.minKm() < band.maxKm(), profile + " band");
      assertTrue(
          band.defaultKm() >= band.minKm() && band.defaultKm() <= band.maxKm(),
          profile + " default altitude outside its own band");
    }
  }

  /** The geostationary card asks for its parking orbit: every other mission is given that one. */
  @Test
  void theGeostationaryCardOpensOnTheParkingAltitudeOfTheOtherMissions() {
    assertEquals(
        MissionComposer.parkingAltitudeFor(20_200_000.0) / 1_000.0,
        MissionProfile.GEO.altitudes().defaultKm());
  }

  /** AUTO means "the site's free plane", which is the whole of the non-regression rule of §2.0. */
  @Test
  void autoProfileStartsOnTheSitesFreePlane() {
    assertEquals(
        MissionProfile.InclinationMode.AUTO, MissionProfile.LEO.inclinationMode(), "LEO mode");
    assertEquals(KOUROU_LAT, MissionProfile.LEO.initialInclinationDeg(KOUROU_LAT, 550_000.0), 1e-9);
    // Southern sites reach the same planes as their northern mirrors: an inclination is positive.
    assertEquals(34.632, MissionProfile.LEO.initialInclinationDeg(-34.632, 550_000.0), 1e-9);
  }

  @Test
  void explicitProfilesStartOnTheirOwnDefault() {
    assertEquals(90.0, MissionProfile.POLAR.initialInclinationDeg(KOUROU_LAT, 550_000.0), 1e-9);
    assertEquals(55.0, MissionProfile.MEO.initialInclinationDeg(KOUROU_LAT, 20_200_000.0), 1e-9);
  }

  /** The derived one ignores the site entirely: only the altitude decides. */
  @Test
  void ssoInclinationFollowsTheAltitude() {
    double at600 = MissionProfile.SSO.initialInclinationDeg(KOUROU_LAT, 600_000.0);
    double at800 = MissionProfile.SSO.initialInclinationDeg(KOUROU_LAT, 800_000.0);
    assertEquals(97.79, at600, 0.02, "600 km");
    assertEquals(98.61, at800, 0.02, "800 km");
    assertEquals(at600, MissionProfile.SSO.initialInclinationDeg(45.965, 600_000.0), 1e-12);
  }

  /**
   * MIS-5 / L5 §5.1 — a lunar orbit spec has no card yet, and {@code of} says so rather than
   * inventing one.
   *
   * <p>It answered {@code LUNAR} before the switch replaced the fallback, and then refused by name
   * for two lots. MIS-5 / L7 gives it the card, and the answer is neither the flyby's nor an
   * exception.
   */
  @Test
  void lunarOrbitSpecResolvesToItsOwnCard() {
    MissionSpec.LunarOrbit lunarOrbit =
        new MissionSpec.LunarOrbit(
            "fixture",
            LaunchConfiguration.fullyLoaded(
                Launchers.FALCON_HEAVY, Payloads.LUNAR_ORBITER.toSpacecraft(2_000.0, 657.7)),
            400_000.0,
            100_000.0,
            "Cape Canaveral",
            28.562,
            -80.577,
            3.0,
            null,
            null);

    assertEquals(MissionProfile.LUNAR_ORBIT, MissionProfile.of(lunarOrbit));
    assertNotEquals(MissionProfile.LUNAR, MissionProfile.of(lunarOrbit), "the flyby card lit up");
  }

  /**
   * MIS-5 / L6 §6 — the card a blank wizard opens on, which since L6 also decides which tab opens.
   *
   * <p>The ternary this replaced answered {@link MissionProfile#LEO} for a lunar type, so reopening
   * the wizard after a lunar mission would have shown the Earth tab.
   */
  @Test
  void defaultForAnswersACardOfTheRightDomain() {
    assertEquals(MissionProfile.LEO, MissionProfile.defaultFor(MissionType.LEO));
    assertEquals(MissionProfile.GEO, MissionProfile.defaultFor(MissionType.GEO));
    assertEquals(MissionProfile.LUNAR, MissionProfile.defaultFor(MissionType.LUNAR_FLYBY));
    assertEquals(MissionProfile.LUNAR_ORBIT, MissionProfile.defaultFor(MissionType.LUNAR_ORBIT));
    for (MissionType type : MissionType.values()) {
      assertEquals(
          type, MissionProfile.defaultFor(type).missionType(), "defaultFor changed the type");
    }
  }

  /** MIS-5 / L7 §2 — the seventh card, and the two values L3's catalogue sizing depends on. */
  @Test
  void theLunarOrbitCardDeclaresItsTabItsBandAndItsWindow() {
    MissionProfile card = MissionProfile.LUNAR_ORBIT;
    assertEquals(MissionType.LUNAR_ORBIT, card.missionType());
    assertEquals(MissionDomain.LUNAR, card.domain());
    assertEquals(MissionProfile.Availability.WINDOWED, card.availability());
    // The floor is what Payloads.LUNAR_ORBITER was sized against: 800 kg of capacity cover the
    // 664 kg the insertion costs at 50 km, and 5 500 N hold the burn at 5.08 % of a revolution
    // there. Moving it down invalidates a catalogue entry rather than widening a slider.
    assertEquals(50.0, card.altitudes().minKm());
    assertEquals(500.0, card.altitudes().maxKm());
    assertEquals(100.0, card.altitudes().defaultKm());
    assertEquals("interface/wizard/icon-mission-lunar-orbit.png", card.iconPath());
  }

  /**
   * The toggle is offered exactly where the composer and the propellant budget agree the whole band
   * flies direct and reenters: the three low-orbit cards. GEO's band is a parking altitude rather
   * than a target (see {@link MissionProfile#offersDeorbit()}), and it happens to equal LEO's and
   * POLAR's band exactly (200-2 000 km) — so it must not pass by sharing their numbers.
   */
  @Test
  void offersDeorbitOnlyOnTheThreeLowOrbitCards() {
    Set<MissionProfile> expected =
        EnumSet.of(MissionProfile.LEO, MissionProfile.POLAR, MissionProfile.SSO);
    for (MissionProfile profile : MissionProfile.values()) {
      assertEquals(expected.contains(profile), profile.offersDeorbit(), profile.name());
    }
  }
}
