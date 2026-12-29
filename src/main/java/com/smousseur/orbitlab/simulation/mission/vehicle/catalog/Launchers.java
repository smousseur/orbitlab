package com.smousseur.orbitlab.simulation.mission.vehicle.catalog;

import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AerodynamicProperties;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.CoreThrottle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.Fairing;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrustCurve;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.*;
import java.util.List;

/** Catalog of named launcher models, resolvable by id for the mission wizard. */
public final class Launchers {
  private Launchers() {}

  /**
   * Dynamic pressure a Falcon Heavy may climb through (Pa). None is published for it: this is the
   * top of what a Saturn V met, 30 to 37 kPa. At full thrust it cannot be held, the best ascents
   * peaking at 54 to 56 kPa; it takes the reduction of {@link #FALCON_HEAVY_THROTTLE}.
   */
  private static final double FALCON_HEAVY_MAX_PRESSURE = 37_000.0;

  /**
   * Dynamic pressure an Ariane 64 may climb through (Pa). None is published for it either, and it
   * is a high figure, half again what a Saturn V met: the lowest round one every mission flew at
   * while its boosters were given a constant thrust. On their real curve most ascents peak under
   * it, and it could come down: the missions launched from Kourou still reach their orbit at 45
   * kPa, for one to five hundredths of the propellant of the upper stage.
   */
  private static final double ARIANE_64_MAX_PRESSURE = 55_000.0;

  /**
   * Side load an Ariane 64 may climb through (Pa·rad). None is published: this is the round figure
   * at which it climbs like flight VA267, which dropped its boosters at 87 km and its core at 265.
   * It drops them there at 87 and 253 km, where it did at 76 and 209 without a limit. A Falcon
   * Heavy declares none: held to this one, it does not reach 200 km with its published 63.8 t.
   */
  private static final double ARIANE_64_MAX_SIDE_LOAD = 2_000.0;

  /**
   * How a Falcon Heavy holds its boosters back through the dense air, and its three cores as they
   * empty. The load factor is the axial limit the Falcon user's guide gives a standard payload, 6
   * g.
   *
   * <p>The window opens before the peak of pressure, and the level keeps that peak under {@link
   * #FALCON_HEAVY_MAX_PRESSURE} on the 36 missions flown. It comes 61 to 77 s after lift-off, half
   * of them before 67.5 s, where the press kits of two flights date it 66 and 69 s; the heaviest
   * payload meets it last.
   *
   * <p>The window stays open long after the peak because the boosters of Europa Clipper, none of
   * which was to be recovered, burnt for 183 s. They would run dry at 152 s if nothing held them
   * back, and do at 177 here. At 68 % they would last 1.6 s more, and 63.8 t to 200 km would leave
   * 2.0 t in the upper stage instead of 2.8.
   */
  private static final ThrottleProgram FALCON_HEAVY_THROTTLE =
      new ThrottleProgram(0.70, 40.0, 125.0, 6.0);

  /**
   * How a Falcon Heavy holds its centre core back, to have propellant left once its boosters are
   * gone: 51 % is the lowest thrust published for a Merlin at the ground, 419 kN of 816.
   *
   * <p>SpaceX only says that the core throttles down shortly after lift-off. The sooner it does,
   * the later it runs dry, but the later too the vehicle meets its peak of pressure. From 15 s the
   * core cuts off 231 s after lift-off, where the one of Europa Clipper did at 242, and 10 t to 400
   * km meet the peak at 71 s; from 10 s that is 233 and 75.
   */
  private static final CoreThrottle FALCON_HEAVY_CORE_THROTTLE = new CoreThrottle(0.51, 15.0);

  /**
   * The nine Merlin engines of one Falcon core, on the figures published for them in vacuum: 311 s
   * and 8 227 kN. The exit area is the one that gives back the 7 607 kN published at the ground;
   * nine nozzles of 0.92 m, the published diameter of the engine, make 5.98 m².
   */
  private static final PropulsionSystem FALCON_CORE_ENGINES =
      new PropulsionSystem(311, 8_227_000, 6.12);

  /**
   * The fairing of a Falcon, given at 1.7 t by Wikipedia for want of a figure from SpaceX. Europa
   * Clipper dropped it 25 s after its core, the closest separation to that date.
   */
  private static final Fairing FALCON_FAIRING = new Fairing(1_700, StageRole.CORE);

  /**
   * Falcon Heavy (expendable): two strap-on cores burning in parallel with a third, identical
   * central one, then the Merlin Vacuum upper stage. The upper stage max coast (2 h) exceeds any
   * parking coast but not a GTO coast to apogee (~5 h 15), which delegates distant circularization
   * to the payload's kick motor.
   *
   * <p><b>Why the three cores are two entries and not one</b>. They are physically identical and
   * lit together, so a single {@code S1} would lift off just the same — but it could not express
   * the side cores being dropped while the centre one keeps firing, which is what the vehicle
   * actually does. At full thrust the two entries would run dry together and leave together: {@link
   * #FALCON_HEAVY_CORE_THROTTLE} is what makes the centre core outlive the others.
   *
   * <p>Figures are <b>per exemplar</b> — one core is a third of the block: 22 t dry, 411 t of
   * kerolox, 8.2 MN in vacuum, 10.5 m². The aggregate reads 66 t / 1 233 t / 24.7 MN, the 22.8 MN
   * of a Falcon Heavy once the air at the ground has taken its part.
   *
   * <p><b>70 m is checked against the mesh, not just asserted.</b> The fairing spans 0.1878 of the
   * normalized stack, which at this height is 13.1 m — the fairing's quoted length to the decimetre
   * — and the side booster's diameter comes out within 1 % of the centre core's, as three identical
   * cores require. {@code LauncherMeshProportionTest} holds that second check.
   */
  public static final LauncherModel FALCON_HEAVY =
      new LauncherModel(
          "FALCON_HEAVY",
          "Falcon Heavy",
          List.of(
              new StageModel(
                  "Boosters (2 side cores)",
                  22_000,
                  411_000,
                  FALCON_CORE_ENGINES,
                  new StageCapabilities(
                      IgnitionMode.GROUND,
                      0,
                      ShutdownMode.COMMANDED,
                      // Kerolox, not solid: the load stays mission-sizable, as it was on the
                      // aggregate.
                      PropellantType.CRYOGENIC,
                      0.0,
                      StageRole.BOOSTER),
                  // π·1.83² for one 3.66 m core (diameter verified 2026-08-20). Declared per
                  // exemplar, the three cores now total 31.5 m² where the aggregate rounded to
                  // 31.6; the exact value is 31.56, so this is the closer of the two. The fairing
                  // adds no area: it does not exceed the section. Cd 0.4 is the middle of the
                  // usual 0.3–0.5 bracket for a slender launcher in continuum flow, referred to
                  // that same area; NO transonic peak is represented.
                  new AerodynamicProperties(10.5, 0.4),
                  2),
              new StageModel(
                  "Core",
                  22_000,
                  411_000,
                  FALCON_CORE_ENGINES,
                  new StageCapabilities(
                      IgnitionMode.GROUND,
                      0,
                      ShutdownMode.COMMANDED,
                      PropellantType.CRYOGENIC,
                      0.0,
                      StageRole.CORE),
                  new AerodynamicProperties(10.5, 0.4)),
              new StageModel(
                  "S2 (Merlin Vacuum)",
                  4_000,
                  107_500,
                  new PropulsionSystem(348, 981_000),
                  new StageCapabilities(
                      IgnitionMode.AIRSTART,
                      2,
                      ShutdownMode.COMMANDED,
                      PropellantType.CRYOGENIC,
                      7_200.0,
                      StageRole.UPPER),
                  // π·1.83² for the single 3.66 m core. Cd 2.2 is the standard satellite-drag
                  // value, correct for this stage's real domain — its orbital life, in
                  // free-molecular flow. It is knowingly out of domain at ignition: PHY-2 / L3
                  // measured the S2 becoming the active surface at ~35 km, in continuous flow,
                  // where 2.2 over-estimates the drag by ~5.5 and the capacity holds anyway, so
                  // DT-15 closed without escalating to a per-regime Cd.
                  new AerodynamicProperties(10.5, 2.2))),
          new AscentProfile(
              7.0,
              3.0,
              2.0,
              FALCON_HEAVY_CORE_THROTTLE,
              FALCON_HEAVY_MAX_PRESSURE,
              FALCON_HEAVY_THROTTLE),
          70.0,
          FALCON_FAIRING);

  /**
   * Thrust of a P120C in vacuum, in kilonewtons over seconds. Read off figure 6 of the paper
   * Europropulsion gave at EUCASS 2023 (EUCASS2023-096), whose axes are not graduated: the time
   * scale is the 140 s of the burn, the thrust scale the 4 500 kN the motor peaks at. Read that
   * way, the area under the curve gives the published propellant a specific impulse within 0.6 % of
   * the published one. The last ten seconds are the tail-off of the figure, brought to nothing at
   * the end of the burn.
   */
  private static final ThrustCurve P120C_THRUST =
      new ThrustCurve(
          new double[][] {
            {0, 3880},
            {1, 4006},
            {3, 4274},
            {5, 4516},
            {8, 4489},
            {10, 4515},
            {13, 4443},
            {16, 4254},
            {20, 3880},
            {25, 3367},
            {30, 3012},
            {35, 2814},
            {40, 2738},
            {45, 2699},
            {50, 2741},
            {55, 2826},
            {60, 2918},
            {65, 3004},
            {70, 3087},
            {75, 3151},
            {80, 3207},
            {85, 3251},
            {90, 3281},
            {95, 3317},
            {97, 3336},
            {100, 3224},
            {103, 2989},
            {105, 2866},
            {108, 2768},
            {111, 2741},
            {113.2, 2718},
            {114, 2624},
            {115, 2310},
            {116, 1962},
            {117, 1650},
            {118, 1401},
            {120, 1097},
            {122, 859},
            {125, 588},
            {128, 387},
            {132, 199},
            {136, 110},
            {140, 0}
          });

  /**
   * The 20 m fairing of Ariane 6, given at 2.6 t by ESA. Flight VA267 drops it 191 s after
   * lift-off, 46 s after its boosters and more than four minutes before its core.
   */
  private static final Fairing ARIANE_LONG_FAIRING = new Fairing(2_600, StageRole.BOOSTER);

  /**
   * Ariane 64: four P120C strap-on boosters, a Vulcain 2.1 core, a Vinci upper stage.
   *
   * <p><b>Every figure is a published one, for the vehicle in vacuum.</b> The masses are those of
   * ESA for the core and of DLR for the upper stage; a P120C is given at 153 t in all, 141 of them
   * propellant. The engines are given their vacuum thrust and specific impulse, and the air takes
   * its part on their nozzles, so nothing here stands in for a loss of the ascent.
   *
   * <p><b>These figures hold together, and not one by one.</b> The entry they replace had a core 9
   * t too light behind an engine 18 % too weak, and each error hid the other: with the right engine
   * alone the vehicle lifts far more than the 21.6 t it is given to a low orbit, and with the
   * thrust curve alone it no longer lifts them.
   *
   * <p><b>A P120C does not hold its thrust</b>, and that is most of the ascent: {@link
   * #P120C_THRUST} sags to 60 % of its peak while the air is thickest, then dies out over the last
   * 25 s, when the vehicle is at its lightest. At a constant thrust, the peak acceleration reaches
   * 6.4 g where the vehicle's manual gives at most 4.6. The thrust itself is not declared: 141 t
   * burnt over that curve at that specific impulse leave only one mean.
   *
   * <p><b>63 m is the long-fairing configuration, and the mesh agrees.</b> The fairing spans 0.3264
   * of the normalized stack, which at this height is 20.6 m against the 20 m of Ariane 6's long
   * fairing; the core's 0.0925 gives 5.83 m against the 5.40 m its own 22.9 m2 declares, the excess
   * being the bounding box of what hangs off it. The boosters of the mesh do <em>not</em> agree.
   * The fairing is {@link #ARIANE_LONG_FAIRING}.
   */
  public static final LauncherModel ARIANE_64 =
      new LauncherModel(
          "ARIANE_64",
          "Ariane 64",
          List.of(
              new StageModel(
                  "EAP (4 P120C)",
                  12_000,
                  141_000,
                  // The exit area is not published. 4.5 m2 is what brings the thrust of the curve
                  // just after ignition down to the 3 500 kN a booster gives on the pad.
                  PropulsionSystem.solid(278.5, 141_000, 4.5, P120C_THRUST),
                  new StageCapabilities(
                      IgnitionMode.GROUND,
                      0,
                      // A solid at last: variableLoad() finally returns false on a stage that is
                      // one, which is all the lambda sweep needed.
                      ShutdownMode.BURN_TO_DEPLETION,
                      PropellantType.SOLID,
                      0.0,
                      StageRole.BOOSTER),
                  // pi*1.7^2 for one 3.4 m booster; four of them make 36.3 m2 of the 59.2 m2 the
                  // vehicle presents at lift-off. Cd 0.4, continuum, same rule as every other
                  // atmospheric stage of this catalog.
                  new AerodynamicProperties(9.08, 0.4),
                  4),
              new StageModel(
                  "LLPM (Vulcain 2.1)",
                  23_000,
                  // Of the 154 t loaded, what is left at lift-off: the Vulcain is lit 7 s earlier.
                  152_000,
                  // Not published: deduced from flight VA267, whose core separates 463 s after
                  // lift-off, 6 s after its cut-off. Burning the 152 t would take it 12 s longer.
                  3_800,
                  // pi*1.05^2 for a nozzle 2.1 m across.
                  new PropulsionSystem(431, 1_371_000, 3.46),
                  new StageCapabilities(
                      IgnitionMode.GROUND,
                      0,
                      ShutdownMode.COMMANDED,
                      PropellantType.CRYOGENIC,
                      0.0,
                      StageRole.CORE),
                  new AerodynamicProperties(22.9, 0.4),
                  1),
              new StageModel(
                  "S2 (ULPM, Vinci)",
                  7_000,
                  31_000,
                  new PropulsionSystem(457, 180_000),
                  new StageCapabilities(
                      IgnitionMode.AIRSTART,
                      4,
                      ShutdownMode.COMMANDED,
                      PropellantType.CRYOGENIC,
                      21_600.0,
                      StageRole.UPPER),
                  // pi*2.7^2 for the 5.4 m ULPM, and the free-molecular Cd of the Falcon Heavy S2
                  // -- same regime, same reason.
                  new AerodynamicProperties(22.9, 2.2))),
          // The core is not throttled: burning twelve times slower than the boosters, it outlives
          // them by more than five minutes, and the block splits on its own.
          new AscentProfile(
              6.0,
              3.0,
              5.0,
              CoreThrottle.FULL_THRUST,
              ARIANE_64_MAX_PRESSURE,
              ARIANE_64_MAX_SIDE_LOAD,
              ThrottleProgram.FULL_THRUST),
          63.0,
          ARIANE_LONG_FAIRING);

  private static final List<LauncherModel> CATALOG = List.of(FALCON_HEAVY, ARIANE_64);

  /**
   * Resolves a launcher model by its catalog id.
   *
   * @param id the catalog key (e.g. "FALCON_HEAVY")
   * @return the launcher model
   * @throws IllegalArgumentException if no model has this id
   */
  public static LauncherModel byId(String id) {
    return CATALOG.stream()
        .filter(model -> model.id().equals(id))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unknown launcher id: " + id));
  }

  /** Returns every launcher model of the catalog. */
  public static List<LauncherModel> all() {
    return CATALOG;
  }
}
