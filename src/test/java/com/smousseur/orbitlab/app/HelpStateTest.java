package com.smousseur.orbitlab.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What the help is about, from the windows the user touches and the modals that open. */
class HelpStateTest {

  private static final ScreenRect MODAL_AREA = new ScreenRect(200f, 20f, 1080f, 700f);

  private final HudWindows windows = new HudWindows(new HudSurfaces());
  private final HelpState help = new HelpState(windows);
  private final Map<String, Boolean> open = new HashMap<>();
  private HelpTopic step = HelpTopic.WIZARD_MISSION;
  private ScreenRect helpArea = new ScreenRect(900f, 100f, 1300f, 600f);
  private AutoCloseable wizard;
  private AutoCloseable browser;

  @BeforeEach
  void registerTheFreeWindows() {
    for (String name :
        new String[] {
          HudWindow.MISSION_MANAGEMENT,
          HudWindow.MISSION_PANEL,
          HudWindow.TELEMETRY,
          HudWindow.MISSION_TIMELINE,
          HudWindow.TIMELINE
        }) {
      open.put(name, true);
      windows.register(
          new HudWindow(
              name,
              () -> open.get(name),
              () -> areaOf(name),
              () -> {},
              depth -> {},
              () -> close(name)));
    }
    windows.register(
        new HudWindow(
            HudWindow.HELP,
            help::isOpen,
            () -> helpArea,
            () -> {},
            depth -> {},
            help::close,
            true));
  }

  private void close(String name) {
    open.put(name, false);
    windows.sendToBack(name);
  }

  private static ScreenRect areaOf(String name) {
    return new ScreenRect(0f, 0f, name.length(), 1f);
  }

  private AutoCloseable openWizard() {
    return help.explain(() -> step, () -> MODAL_AREA);
  }

  @ParameterizedTest
  @CsvSource({
    HudWindow.MISSION_MANAGEMENT + ",MISSION_MANAGEMENT",
    HudWindow.MISSION_PANEL + ",MISSIONS_PANEL",
    HudWindow.TELEMETRY + ",TELEMETRY",
    HudWindow.MISSION_TIMELINE + ",MISSION_TIMELINE",
    HudWindow.TIMELINE + ",TIME_CAPSULE"
  })
  void everyWindowGivesItsTopicOnceClicked(String window, HelpTopic expected) {
    windows.bringToFront(window);

    assertEquals(expected, help.subject());
    assertEquals(areaOf(window), help.subjectArea());
  }

  @Test
  void withoutAClickedWindowTheSubjectIsTheGeneralHelp() {
    assertEquals(HelpTopic.GENERAL, help.subject());
    assertEquals(ScreenRect.EMPTY, help.subjectArea());
  }

  @Test
  void closingTheLastClickedWindowReturnsToThePreviousOne() {
    windows.bringToFront(HudWindow.TELEMETRY);
    windows.bringToFront(HudWindow.MISSION_TIMELINE);

    close(HudWindow.MISSION_TIMELINE);
    assertEquals(HelpTopic.TELEMETRY, help.subject());

    close(HudWindow.TELEMETRY);
    assertEquals(HelpTopic.GENERAL, help.subject());
  }

  @Test
  void anOpenModalSpeaksForItselfAndFollowsItsSteps() throws Exception {
    windows.bringToFront(HudWindow.TELEMETRY);

    wizard = openWizard();
    assertEquals(HelpTopic.WIZARD_MISSION, help.subject());
    assertEquals(MODAL_AREA, help.subjectArea());

    step = HelpTopic.WIZARD_SITE;
    assertEquals(HelpTopic.WIZARD_SITE, help.subject());

    wizard.close();
    assertEquals(HelpTopic.TELEMETRY, help.subject());
  }

  /** The wizard's owner withdraws its topic whatever the order in which modals come and go. */
  @Test
  void theLastModalOpenedWins() throws Exception {
    wizard = openWizard();
    browser = help.explain(() -> HelpTopic.WORKSPACES, () -> MODAL_AREA);
    assertEquals(HelpTopic.WORKSPACES, help.subject());

    wizard.close();
    assertEquals(HelpTopic.WORKSPACES, help.subject());

    browser.close();
    assertEquals(HelpTopic.GENERAL, help.subject());
  }

  @Test
  void theHelpNeverOpensByItself() {
    windows.bringToFront(HudWindow.TELEMETRY);
    help.update();

    assertFalse(help.isOpen());
  }

  @Test
  void theMarkOpensAndClosesTheHelp() {
    help.toggle();
    assertTrue(help.isOpen());

    help.toggle();
    assertFalse(help.isOpen());
  }

  /** Hidden, it would be closed by a user who asks to see it. */
  @Test
  void theMarkBringsBackAHelpThatAWindowHides() {
    helpArea = areaOf(HudWindow.TELEMETRY);
    help.toggle();
    windows.bringToFront(HudWindow.TELEMETRY);

    help.toggle();
    assertTrue(help.isOpen());
    assertFalse(windows.isCovered(HudWindow.HELP));

    help.toggle();
    assertFalse(help.isOpen());
  }

  @Test
  void theMarkOfTheWizardBringsBackAHelpThatTheWizardHides() {
    help.toggle();
    openWizard();

    help.toggle();
    assertTrue(help.isOpen());
    assertFalse(windows.isCovered(HudWindow.HELP));

    help.toggle();
    assertFalse(help.isOpen());
  }

  @Test
  void theMarkOfTheWizardClosesAHelpThatStandsBesideIt() {
    helpArea = new ScreenRect(1100f, 100f, 1500f, 600f);
    help.toggle();
    openWizard();

    help.toggle();

    assertFalse(help.isOpen());
  }

  /** The mark is on the wizard: what it is asked for is the wizard's own page. */
  @Test
  void theMarkBringsBackTheHelpOnItsSubject() {
    openWizard();
    help.toggle();
    help.askGeneral();
    windows.pressModal(300f, 300f);

    help.toggle();

    assertTrue(help.isOpen());
    assertFalse(help.isGeneralAsked());
  }

  /** The wizard is up for as long as it speaks, and the help is a window like the others after. */
  @Test
  void aModalThatClosesNoLongerHidesTheHelp() throws Exception {
    help.toggle();
    wizard = openWizard();
    assertTrue(windows.isCovered(HudWindow.HELP));

    wizard.close();

    assertFalse(windows.isCovered(HudWindow.HELP));
  }

  @Test
  void theLinkShowsTheGeneralHelpAndComesBack() {
    windows.bringToFront(HudWindow.MISSION_TIMELINE);
    help.toggle();

    help.askGeneral();
    help.update();
    assertTrue(help.isGeneralAsked());
    assertEquals(HelpTopic.MISSION_TIMELINE, help.subject());

    help.backToSubject();
    assertFalse(help.isGeneralAsked());
  }

  @Test
  void touchingAnotherWindowLeavesTheGeneralHelp() {
    windows.bringToFront(HudWindow.MISSION_TIMELINE);
    help.toggle();
    help.askGeneral();

    windows.bringToFront(HudWindow.TELEMETRY);
    help.update();

    assertFalse(help.isGeneralAsked());
  }

  /** The subject stays the same, and the click still says the user is back to it. */
  @Test
  void touchingTheSameWindowLeavesTheGeneralHelpToo() {
    windows.bringToFront(HudWindow.MISSION_TIMELINE);
    help.toggle();
    help.askGeneral();

    windows.bringToFront(HudWindow.MISSION_TIMELINE);
    help.update();

    assertFalse(help.isGeneralAsked());
  }

  @Test
  void anotherStepOfTheWizardLeavesTheGeneralHelp() {
    openWizard();
    help.toggle();
    help.askGeneral();

    step = HelpTopic.WIZARD_LAUNCHER;
    help.update();

    assertFalse(help.isGeneralAsked());
  }

  @Test
  void reopeningTheHelpStartsFromTheSubject() {
    windows.bringToFront(HudWindow.MISSION_TIMELINE);
    help.toggle();
    help.askGeneral();
    help.close();

    help.toggle();

    assertFalse(help.isGeneralAsked());
  }
}
