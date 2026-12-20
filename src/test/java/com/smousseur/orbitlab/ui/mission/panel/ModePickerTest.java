package com.smousseur.orbitlab.ui.mission.panel;

import static com.smousseur.orbitlab.simulation.mission.OptimizationType.BALANCED;
import static com.smousseur.orbitlab.simulation.mission.OptimizationType.FAST;
import static com.smousseur.orbitlab.simulation.mission.OptimizationType.PRECISE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** When the modes a mission is not in are offered, and what choosing one of them tells. */
class ModePickerTest {

  private static HeadlessInterface app;

  private final List<OptimizationType> chosen = new ArrayList<>();

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @Test
  void showsTheCurrentModeAloneUntilThePointerIsOnIt() {
    ModePicker picker = new ModePicker(BALANCED, true, true, chosen::add);

    assertEquals(List.of(BALANCED), shown(picker));
    assertEquals(FormStyles.WARNING, tint(picker, BALANCED));
    assertEquals(ModePicker.CELL_WIDTH, frameWidth(picker));
  }

  @Test
  void offersTheOtherModesToTheRightOfTheCurrentOne() {
    ModePicker picker = new ModePicker(BALANCED, true, true, chosen::add);

    SimulatedPointer.enter(cell(picker, BALANCED));

    assertEquals(List.of(BALANCED, FAST, PRECISE), shown(picker));
    assertEquals(FormStyles.WARNING, tint(picker, BALANCED));
    assertEquals(FormStyles.TEXT_SECONDARY, tint(picker, FAST));
    assertEquals(FormStyles.TEXT_SECONDARY, tint(picker, PRECISE));
    assertEquals(ModePicker.WIDTH, frameWidth(picker));
  }

  @Test
  void staysOpenFromOneModeToTheNext() {
    ModePicker picker = new ModePicker(FAST, true, true, chosen::add);
    Spatial fast = cell(picker, FAST);
    SimulatedPointer.enter(fast);
    Spatial balanced = cell(picker, BALANCED);
    Spatial precise = cell(picker, PRECISE);

    SimulatedPointer.leave(fast);
    SimulatedPointer.enter(balanced);
    assertEquals(List.of(FAST, BALANCED, PRECISE), shown(picker));
    assertEquals(FormStyles.ACCENT_BRIGHT, tint(picker, BALANCED));

    SimulatedPointer.leave(balanced);
    SimulatedPointer.enter(precise);
    assertEquals(List.of(FAST, BALANCED, PRECISE), shown(picker));
    assertEquals(FormStyles.TEXT_SECONDARY, tint(picker, BALANCED));
    assertEquals(FormStyles.ACCENT_BRIGHT, tint(picker, PRECISE));
  }

  @Test
  void closesWhenThePointerLeaves() {
    ModePicker picker = new ModePicker(FAST, true, true, chosen::add);
    Spatial fast = cell(picker, FAST);

    SimulatedPointer.enter(fast);
    SimulatedPointer.leave(fast);

    assertEquals(List.of(FAST), shown(picker));
    assertEquals(ModePicker.CELL_WIDTH, frameWidth(picker));
  }

  @Test
  void saysWhatTheModeThePointerIsOnIsFor() {
    ModePicker picker = new ModePicker(FAST, true, true, chosen::add);
    SimulatedPointer.enter(cell(picker, FAST));
    Panel balanced = cell(picker, BALANCED);
    Panel precise = cell(picker, PRECISE);

    assertEquals(List.of("Fast", "Quickest to compute"), ShownTooltips.saidBy(cell(picker, FAST)));
    assertEquals(
        List.of("Balanced", "Optimizes the transfer, low Earth orbits only"),
        ShownTooltips.saidBy(balanced));
    assertEquals(
        List.of("Precise", "Slowest, minimizes the propellant load"),
        ShownTooltips.saidBy(precise));
    assertEquals(List.of(), ShownTooltips.under(picker.getNode()));
  }

  @Test
  void tellsTheModeThatIsClicked() {
    ModePicker picker = new ModePicker(FAST, true, true, chosen::add);
    SimulatedPointer.enter(cell(picker, FAST));

    SimulatedPointer.click(cell(picker, PRECISE));

    assertEquals(List.of(PRECISE), chosen);
  }

  @Test
  void keepsAClickOnTheCurrentModeToItselfAndTellsNothing() {
    ModePicker picker = new ModePicker(FAST, true, true, chosen::add);

    assertTrue(SimulatedPointer.click(cell(picker, FAST)));

    assertEquals(List.of(), chosen);
  }

  @Test
  void isGreyAndLeavesThePointerToTheRowWhenItCannotBeUsed() {
    ModePicker picker = new ModePicker(PRECISE, false, true, chosen::add);

    assertEquals(List.of(PRECISE), shown(picker));
    assertEquals(FormStyles.DISABLED_ICON, tint(picker, PRECISE));
    assertEquals(List.of(), SimulatedPointer.targets(picker.getNode()));
  }

  @Test
  void greysBalancedWhereItGivesTheResultOfFastAndLetsPreciseBeReached() {
    ModePicker picker = new ModePicker(FAST, true, false, chosen::add);
    Spatial fast = cell(picker, FAST);
    SimulatedPointer.enter(fast);
    Panel balanced = cell(picker, BALANCED);
    assertEquals(FormStyles.DISABLED_ICON, tint(picker, BALANCED));

    SimulatedPointer.leave(fast);
    SimulatedPointer.enter(balanced);

    assertEquals(List.of(FAST, BALANCED, PRECISE), shown(picker));
    assertEquals(FormStyles.DISABLED_ICON, tint(picker, BALANCED));
    assertEquals(
        List.of("Balanced", "Same result as Fast on this mission"), ShownTooltips.saidBy(balanced));
  }

  @Test
  void keepsAClickOnAGreyModeToItselfAndTellsNothing() {
    ModePicker picker = new ModePicker(FAST, true, false, chosen::add);
    SimulatedPointer.enter(cell(picker, FAST));

    assertTrue(SimulatedPointer.click(cell(picker, BALANCED)));

    assertEquals(List.of(), chosen);
  }

  @Test
  void showsAMissionAlreadyInBalancedAsItIsEvenWhereFastGivesTheSame() {
    ModePicker picker = new ModePicker(BALANCED, true, false, chosen::add);

    assertEquals(FormStyles.WARNING, tint(picker, BALANCED));
    assertEquals(
        List.of("Balanced", "Same result as Fast on this mission"),
        ShownTooltips.saidBy(cell(picker, BALANCED)));
    SimulatedPointer.enter(cell(picker, BALANCED));
    SimulatedPointer.click(cell(picker, FAST));
    assertEquals(List.of(FAST), chosen);
  }

  @Test
  void takesTheSameRoomOpenOrClosed() {
    ModePicker picker = new ModePicker(FAST, true, true, chosen::add);
    Vector3f closed = picker.getNode().getPreferredSize().clone();
    assertEquals(ModePicker.WIDTH, closed.x);

    SimulatedPointer.enter(cell(picker, FAST));

    assertEquals(closed, picker.getNode().getPreferredSize());
  }

  /** The modes on screen, from left to right. */
  private static List<OptimizationType> shown(ModePicker picker) {
    picker.getNode().updateGeometricState();
    return List.of(OptimizationType.values()).stream()
        .filter(mode -> !icons(picker, mode).isEmpty())
        .sorted(Comparator.comparing(mode -> icon(picker, mode).getWorldTranslation().x))
        .toList();
  }

  private static ColorRGBA tint(ModePicker picker, OptimizationType mode) {
    return ((QuadBackgroundComponent) icon(picker, mode).getBackground()).getColor();
  }

  private static Panel cell(ModePicker picker, OptimizationType mode) {
    return (Panel) icon(picker, mode).getParent();
  }

  private static Panel icon(ModePicker picker, OptimizationType mode) {
    return icons(picker, mode).getFirst();
  }

  private static List<Panel> icons(ModePicker picker, OptimizationType mode) {
    String name = "mode-" + mode.name().toLowerCase(Locale.ROOT) + "-white";
    return picker.getNode().descendantMatches(Panel.class).stream()
        .filter(
            panel ->
                panel.getBackground() instanceof QuadBackgroundComponent skin
                    && skin.getTexture() != null
                    && name.equals(HeadlessInterface.drawing(skin.getTexture())))
        .toList();
  }

  private static float frameWidth(ModePicker picker) {
    return ((Panel) picker.getNode().getChild(ModePicker.FRAME)).getSize().x;
  }
}
