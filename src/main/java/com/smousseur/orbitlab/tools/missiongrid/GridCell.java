package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.simulation.mission.operation.GEOMission;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * One mission of the grid, stated the way the wizard states it.
 *
 * @param id what names it in the table, the CSV and the filters
 * @param launcher the launcher
 * @param site the launch site
 * @param profile the mission type, as the wizard offers it
 * @param altitudeKm the altitude the profile asks for (km): the orbit, the parking orbit of a
 *     geostationary mission, or the height above the Moon
 * @param payloadKg the dry mass of the payload (kg)
 * @param deorbit whether the payload is deorbited at the end of the mission
 * @param inclinationDeg the inclination asked for (degrees), or {@code NaN} for the one the profile
 *     gives by itself
 * @param atCapacity whether the payload is the heaviest the launcher is published to carry there
 * @param realFlight the real flight the mission redoes, or {@code null} for none; {@link
 *     #isRealFlight()} tells
 */
public record GridCell(
    String id,
    Launcher launcher,
    Site site,
    MissionProfile profile,
    double altitudeKm,
    double payloadKg,
    boolean deorbit,
    double inclinationDeg,
    boolean atCapacity,
    RealFlight realFlight) {

  /** The payload of the low orbits (kg), the one the reference measurements were flown with. */
  private static final double LOW_ORBIT_PAYLOAD_KG = 10_000.0;

  /** The payload of every mission that goes further (kg). */
  private static final double HIGH_ORBIT_PAYLOAD_KG = 2_000.0;

  /** The launchers of the grid, under the short names the table uses. */
  public enum Launcher {
    FH(Launchers.FALCON_HEAVY.id()),
    A64(Launchers.ARIANE_64.id());

    private final String catalogId;

    Launcher(String catalogId) {
      this.catalogId = catalogId;
    }

    String catalogId() {
      return catalogId;
    }
  }

  /** The launch sites the wizard offers, with its coordinates. */
  public enum Site {
    KOUROU("Kourou", 5.236, -52.769, 14.0),
    CANAVERAL("Canaveral", 28.562, -80.577, 3.0),
    TANEGASHIMA("Tanegashima", 30.400, 130.970, 16.0),
    VANDENBERG("Vandenberg", 34.632, -120.611, 112.0),
    BAIKONUR("Baikonur", 45.965, 63.305, 105.0);

    private final String label;
    private final double latitudeDeg;
    private final double longitudeDeg;
    private final double altitudeMeters;

    Site(String label, double latitudeDeg, double longitudeDeg, double altitudeMeters) {
      this.label = label;
      this.latitudeDeg = latitudeDeg;
      this.longitudeDeg = longitudeDeg;
      this.altitudeMeters = altitudeMeters;
    }

    String label() {
      return label;
    }

    double latitudeDeg() {
      return latitudeDeg;
    }

    double longitudeDeg() {
      return longitudeDeg;
    }

    double altitudeMeters() {
      return altitudeMeters;
    }
  }

  public GridCell {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(launcher, "launcher");
    Objects.requireNonNull(site, "site");
    Objects.requireNonNull(profile, "profile");
  }

  /**
   * The base grid: every launcher from every site on every mission type, at the altitude the wizard
   * opens the type on.
   *
   * @return the 70 missions
   */
  public static List<GridCell> base() {
    List<GridCell> cells = new ArrayList<>();
    for (Launcher launcher : Launcher.values()) {
      for (Site site : Site.values()) {
        for (MissionProfile profile : MissionProfile.values()) {
          cells.add(standard(launcher, site, profile));
        }
      }
    }
    return List.copyOf(cells);
  }

  /**
   * The variants: the low orbit from Kourou with one input moved at a time.
   *
   * @return the 14 missions, 7 per launcher
   */
  public static List<GridCell> variants() {
    List<GridCell> cells = new ArrayList<>();
    for (Launcher launcher : Launcher.values()) {
      GridCell reference = standard(launcher, Site.KOUROU, MissionProfile.LEO);
      for (int altitude : new int[] {200, 400, 1_000, 2_000}) {
        cells.add(reference.variant(altitude + "km", altitude, false));
      }
      for (int tonnes : new int[] {2, 15}) {
        cells.add(reference.loaded(tonnes));
      }
      cells.add(reference.variant("DEORBIT", reference.altitudeKm(), true));
    }
    return List.copyOf(cells);
  }

  /**
   * The published capacities: the heaviest payload a launcher is said to carry, on the orbit it is
   * said for. Such a flight judges the whole launcher at once, its thrusts, its masses and its
   * losses: it has to reach the orbit, and with little propellant left.
   *
   * <p>Only those whose orbit is published are here. The 21.6 t of an Ariane 64 in low orbit are
   * not: neither their altitude nor their inclination is, and both would decide of the outcome. The
   * 63.8 t of a Falcon Heavy are published for 28.5° without an altitude, and fly to the lowest one
   * the wizard offers. The four others come from the Ariane 6 user's manual, section 2.4.
   *
   * @return the 5 missions
   */
  public static List<GridCell> capacities() {
    return List.of(
        standard(Launcher.FH, Site.CANAVERAL, MissionProfile.LEO)
            .atCapacity("200km_63.8t", 200.0, 63_800.0, Double.NaN),
        standard(Launcher.A64, Site.KOUROU, MissionProfile.LEO)
            .atCapacity("250km_51.6deg_20t", 250.0, 20_000.0, 51.6),
        standard(Launcher.A64, Site.KOUROU, MissionProfile.POLAR)
            .atCapacity("900km_15.4t", 900.0, 15_400.0, Double.NaN),
        standard(Launcher.A64, Site.KOUROU, MissionProfile.SSO)
            .atCapacity("500km_15.5t", 500.0, 15_500.0, Double.NaN),
        standard(Launcher.A64, Site.KOUROU, MissionProfile.LUNAR)
            .atCapacity("100km_8.6t", 100.0, 8_600.0, Double.NaN));
  }

  /**
   * The real flights redone here, each with the load and the orbit it had.
   *
   * <p>Europa Clipper left for Jupiter from a parking orbit whose altitude was not published. It
   * flies to the lowest one the wizard offers, and only its climb is compared.
   *
   * @return the 2 missions
   */
  public static List<GridCell> realFlights() {
    return List.of(
        standard(Launcher.A64, Site.KOUROU, MissionProfile.LEO)
            .flownAs(RealFlight.VA267, "VA267", 465.0, 20_000.0, 51.9),
        standard(Launcher.FH, Site.CANAVERAL, MissionProfile.LEO)
            .flownAs(RealFlight.EUROPA_CLIPPER, "Europa_Clipper", 200.0, 5_800.0, Double.NaN));
  }

  /**
   * What a grid flies unless it is told otherwise: the base missions, the published capacities and
   * the real flights.
   *
   * @return the 77 missions
   */
  public static List<GridCell> full() {
    return Stream.of(base(), capacities(), realFlights()).flatMap(List::stream).toList();
  }

  /**
   * Every mission the tool knows.
   *
   * @return the 91 missions
   */
  public static List<GridCell> all() {
    return Stream.concat(full().stream(), variants().stream()).toList();
  }

  private static GridCell standard(Launcher launcher, Site site, MissionProfile profile) {
    boolean low =
        switch (profile) {
          case LEO, POLAR, SSO -> true;
          case MEO, GEO, LUNAR, LUNAR_ORBIT -> false;
        };
    return new GridCell(
        launcher.name() + "_" + site.label() + "_" + profile.name(),
        launcher,
        site,
        profile,
        profile.altitudes().defaultKm(),
        low ? LOW_ORBIT_PAYLOAD_KG : HIGH_ORBIT_PAYLOAD_KG,
        false,
        Double.NaN,
        false,
        null);
  }

  private GridCell variant(String suffix, double altitude, boolean withDeorbit) {
    return new GridCell(
        id + "_" + suffix,
        launcher,
        site,
        profile,
        altitude,
        payloadKg,
        withDeorbit,
        inclinationDeg,
        atCapacity,
        realFlight);
  }

  private GridCell loaded(int tonnes) {
    return new GridCell(
        id + "_" + tonnes + "t",
        launcher,
        site,
        profile,
        altitudeKm,
        tonnes * 1_000.0,
        deorbit,
        inclinationDeg,
        atCapacity,
        realFlight);
  }

  private GridCell atCapacity(String suffix, double altitude, double payload, double inclination) {
    return new GridCell(
        id + "_" + suffix,
        launcher,
        site,
        profile,
        altitude,
        payload,
        deorbit,
        inclination,
        true,
        realFlight);
  }

  private GridCell flownAs(
      RealFlight flight, String name, double altitude, double payload, double inclination) {
    return new GridCell(
        id + "_" + name,
        launcher,
        site,
        profile,
        altitude,
        payload,
        deorbit,
        inclination,
        atCapacity,
        flight);
  }

  /**
   * Whether the mission redoes a flight that was really made.
   *
   * @return {@code false} when {@link #realFlight()} is {@code null}
   */
  public boolean isRealFlight() {
    return realFlight != null;
  }

  /**
   * Whether the mission ends in orbit, rather than flying by its target.
   *
   * @return {@code false} for a lunar flyby
   */
  public boolean endsInOrbit() {
    return profile != MissionProfile.LUNAR;
  }

  /**
   * The altitude the mission is judged on (m): the geostationary one for a geostationary mission,
   * whose own altitude is that of its parking orbit.
   *
   * @return the target altitude
   */
  public double targetAltitudeMeters() {
    return profile == MissionProfile.GEO ? GEOMission.GEO_ALTITUDE : altitudeKm * 1_000.0;
  }

  /**
   * The values the wizard would hand over for this mission.
   *
   * @return a fresh map, under the keys {@code MissionFactory} reads
   */
  public Map<String, Object> wizardValues() {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("MISSION_NAME", id);
    values.put("LAUNCH_SITE_NAME", site.label());
    values.put("LAUNCH_SITE_LAT", site.latitudeDeg());
    values.put("LAUNCH_SITE_LONG", site.longitudeDeg());
    values.put("LAUNCH_SITE_ALT", site.altitudeMeters());
    values.put("LAUNCHER_TYPE", launcher.catalogId());
    values.put("PAYLOAD_TYPE", payloadId());
    values.put("PAYLOAD_MASS", payloadKg);
    switch (profile) {
      case GEO -> values.put("GTO_PARKING_ALT", altitudeKm);
      case LUNAR -> values.put("LUNAR_PERILUNE_ALT", altitudeKm);
      case LUNAR_ORBIT -> values.put("LUNAR_ORBIT_ALT", altitudeKm);
      case LEO, POLAR, SSO, MEO -> {
        values.put("LEO_PERIGEE_ALT", altitudeKm);
        values.put("LEO_APOGEE_ALT", altitudeKm);
        values.put("DEORBIT", deorbit);
        if (!Double.isNaN(inclinationDeg)) {
          values.put("TARGET_INCLINATION", inclinationDeg);
        } else if (profile.inclinationMode() != MissionProfile.InclinationMode.AUTO) {
          values.put(
              "TARGET_INCLINATION",
              profile.initialInclinationDeg(site.latitudeDeg(), altitudeKm * 1_000.0));
        }
      }
    }
    return values;
  }

  private String payloadId() {
    return switch (profile) {
      case LEO, POLAR, SSO -> Payloads.EARTH_OBSERVATION_SAT.id();
      case MEO, GEO -> Payloads.GEO_SAT.id();
      case LUNAR -> Payloads.LUNAR_PROBE.id();
      case LUNAR_ORBIT -> Payloads.LUNAR_ORBITER.id();
    };
  }
}
