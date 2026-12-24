package com.smousseur.orbitlab.ui.mission.wizard;

import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.simulation.mission.MissionHorizon;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.hipparchus.util.FastMath;

/**
 * Turns a mission back into the wizard form values it came from, so the wizard can reopen on an
 * existing mission. The exact inverse of {@code MissionFactory.specFromWizardValues}: altitudes go
 * back to kilometers, catalog models back to their ids, and the launch date back to the text format
 * the parameters step accepts.
 *
 * <p>Only what the wizard owns is reproduced. Everything the spec derived on its own — propellant
 * loads sized by {@code PropellantBudget}, the payload load, the composed stages — is deliberately
 * left out: validating the edit sizes it all again from the values on screen.
 */
public final class WizardPrefill {

  private WizardPrefill() {}

  /**
   * Builds the prefill values for a mission.
   *
   * @param entry the mission entry to reopen the wizard on
   * @return the values keyed by {@link FormField#key()}, ready for {@link
   *     MissionWizardWidget#MissionWizardWidget(com.smousseur.orbitlab.app.ApplicationContext,
   *     Map)}
   * @throws IllegalArgumentException if the entry carries no spec — a legacy entry has no wizard
   *     values to go back to, which is why the roster does not offer to edit it
   */
  public static Map<String, Object> fromEntry(MissionEntry entry) {
    MissionSpec spec =
        entry
            .spec()
            .orElseThrow(
                () ->
                    new IllegalArgumentException(
                        "Mission ["
                            + entry.id().shortForm()
                            + "] carries no spec to prefill from"));

    Map<String, Object> values = new LinkedHashMap<>();
    values.put(FormField.MISSION_TYPE.key(), spec.type().name());
    // Derived, not read back: the profile is a way of offering parameters, so no spec component
    // carries it.
    values.put(FormField.MISSION_PROFILE.key(), MissionProfile.of(spec).name());
    values.put(FormField.MISSION_NAME.key(), spec.name());
    // Absent when the mission was never scheduled: the field then keeps its "now" default rather
    // than showing a date the mission does not have.
    entry
        .getScheduledDate()
        .ifPresent(date -> values.put(FormField.LAUNCH_DATE.key(), TimeConverter.formatDate(date)));

    if (spec.hasSiteName()) {
      values.put(FormField.LAUNCH_SITE_NAME.key(), spec.siteName());
    }
    values.put(FormField.LAUNCH_SITE_LAT.key(), spec.latitude());
    values.put(FormField.LAUNCH_SITE_LONG.key(), spec.longitude());
    values.put(FormField.LAUNCH_SITE_ALT.key(), spec.altitude());

    LaunchConfiguration configuration = spec.configuration();
    values.put(FormField.LAUNCHER_TYPE.key(), configuration.launcher().id());
    if (configuration.hasPayloadId()) {
      values.put(FormField.PAYLOAD_TYPE.key(), configuration.payloadId());
    }
    values.put(FormField.PAYLOAD_MASS.key(), configuration.payload().dryMass());

    putHorizonIfForced(values, spec);
    switch (spec) {
      case MissionSpec.EarthOrbit earthOrbit -> {
        values.put(FormField.LEO_PERIGEE_ALT.key(), toKilometers(earthOrbit.perigeeAltitude()));
        values.put(FormField.LEO_APOGEE_ALT.key(), toKilometers(earthOrbit.apogeeAltitude()));
        putInclinationIfChosen(values, earthOrbit);
        if (earthOrbit.deorbits()) {
          values.put(FormField.DEORBIT.key(), Boolean.TRUE);
        }
      }
      case MissionSpec.Geo geo ->
          values.put(FormField.GTO_PARKING_ALT.key(), toKilometers(geo.parkingAltitude()));
      // Never the parking altitude: it is the mission's own constant and no field carries it, so
      // writing it back would be a second truth about the same number.
      case MissionSpec.Lunar lunar -> {
        values.put(FormField.LUNAR_PERILUNE_ALT.key(), toKilometers(lunar.periluneAltitude()));
        if (lunar.hasPlane()) {
          putLunarPlane(values, lunar.plane());
        }
      }
      // Never the parking altitude either, on the flyby's reasoning.
      case MissionSpec.LunarOrbit lunarOrbit -> {
        values.put(FormField.LUNAR_ORBIT_ALT.key(), toKilometers(lunarOrbit.orbitAltitude()));
        if (lunarOrbit.hasPlane()) {
          putLunarPlane(values, lunarOrbit.plane());
        }
      }
    }
    return values;
  }

  /**
   * Writes the mission duration back — but only when it is not the one its type gives by default,
   * whose key is absent. Being a {@code FixedDuration} does not make it a choice: the default of a
   * flyby is one too.
   */
  private static void putHorizonIfForced(Map<String, Object> values, MissionSpec spec) {
    if (spec.horizon() instanceof MissionHorizon.FixedDuration(double seconds)
        && !spec.horizon().equals(MissionHorizon.defaultFor(spec.type()))) {
      values.put(
          FormField.MISSION_HORIZON_DAYS.key(),
          FormNumbers.typed(
              seconds,
              seconds / MissionHorizon.SECONDS_PER_DAY,
              days -> days * MissionHorizon.SECONDS_PER_DAY));
    }
  }

  /**
   * Writes back the plane a lunar window chose. Only when it chose one: a due-east mission comes
   * back with no key, for the reason {@link #putInclinationIfChosen} gives.
   */
  private static void putLunarPlane(Map<String, Object> values, LaunchPlane plane) {
    values.put(FormField.LUNAR_PLANE_INCLINATION.key(), plane.targetInclinationDeg());
    values.put(FormField.LUNAR_PLANE_BRANCH.key(), plane.nodeBranch().name());
  }

  /**
   * Writes the target inclination back — but only when the mission actually asked for one.
   *
   * <p>A mission left on its site's free plane must come back with <b>no</b> inclination key, so
   * that revalidating an untouched edit rebuilds {@code dueEast(latitude)} from the latitude rather
   * than from the degrees printed in a field: publishing the derived value would move the azimuth,
   * the launch assist and every propellant load.
   *
   * <p>The free plane is recognised to the bit, and not with the margin of {@code
   * LaunchPlane.commands}: within it the ascent makes no difference between the two planes, but the
   * mission still holds the inclination that was typed, and its loads are sized on it.
   */
  private static void putInclinationIfChosen(
      Map<String, Object> values, MissionSpec.EarthOrbit spec) {
    double inclination = spec.targetInclination();
    if (inclination != LaunchPlane.dueEast(spec.latitude()).targetInclination()) {
      values.put(
          FormField.TARGET_INCLINATION.key(),
          FormNumbers.typed(inclination, FastMath.toDegrees(inclination), FastMath::toRadians));
    }
    // The node has no derived form to be confused with, so it comes back whenever it was asked for.
    if (spec.hasTargetRaan()) {
      values.put(FormField.TARGET_RAAN.key(), spec.targetRaan());
    }
  }

  /** Specs hold altitudes in meters, every wizard altitude widget works in kilometers. */
  private static double toKilometers(double meters) {
    return meters / 1000.0;
  }
}
