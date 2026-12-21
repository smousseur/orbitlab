package com.smousseur.orbitlab.ui.mission.panel;

import com.jme3.font.BitmapFont;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.InsetsComponent;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.simulation.OrbitElements;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgress;
import com.smousseur.orbitlab.simulation.mission.runtime.AchievedOrbit;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.MissionProgressText;
import com.smousseur.orbitlab.ui.mission.MissionResultText;
import com.smousseur.orbitlab.ui.mission.MissionStatusColor;
import com.smousseur.orbitlab.ui.mission.MissionTargetOrbit;
import com.smousseur.orbitlab.ui.mission.component.SpinnerIcon;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Details strip at the bottom of the mission panel, showing the selected mission on three lines:
 * identity (name, status, chosen optimization mode), attributes (type, scheduled launch date,
 * launch site), then its result. Rebuilt from scratch on every selection or roster change — the
 * panel owns the refresh cadence, this view holds no state beyond its containers.
 *
 * <p>The next step for the mission, "Compute" then "Watch", is a button at the top right, beside
 * the first two lines: the result line runs under it, and the name is cut short of it.
 *
 * <p>All text here is plain ASCII on purpose: the bundled bitmap fonts only carry glyphs 32-127, so
 * typographic separators ({@code bullet}, {@code em dash}) and the degree sign would render as
 * missing glyphs.
 */
public class PanelFooter {

  static final float HEIGHT = 100f;

  private static final float PAD_X = 32f;
  private static final float PAD_Y = 16f;

  /** Vertical gap between the identity line and the attribute line. */
  private static final float LINE_GAP = 8f;

  /** Horizontal gap between the identity line's items. */
  private static final float ITEM_GAP = 12f;

  /** What the identity line leaves the main button: the button itself and a gap before it. */
  private static final float MAIN_BUTTON_ROOM = ActionButton.WIDTH + ITEM_GAP;

  /**
   * The main button is attached outside the footer's layout, so it is stacked by hand in front of
   * the footer's background.
   */
  private static final float MAIN_BUTTON_Z = 3f;

  /** Horizontal gap on each side of an attribute separator. */
  private static final float FIELD_GAP = 10f;

  /** Horizontal gap between an attribute key and its value. */
  private static final float KEY_VALUE_GAP = 6f;

  /**
   * Characters the result line may occupy before the {@code Details} button. IBM Plex Mono at 11 px
   * measures ~6.6 px per glyph over the 656 px of inner width, less the button's own box.
   */
  private static final int RESULT_MAX_CHARS = 72;

  private static final float DETAILS_BTN_W = 70f;
  private static final float DETAILS_BTN_H = 20f;

  private static final String SEPARATOR = "|";
  private static final String UNKNOWN = "-";
  private static final String UNSCHEDULED = "unscheduled";
  private static final String NO_RESULT = "No result yet - run Compute";
  private static final String COMPUTING_TEXT = "Computing...";
  private static final String DETAILS_LABEL = "Details >";

  /**
   * Width the result line is pinned to while something runs. {@code centerOnButtonHeight} otherwise
   * sizes the label from its own glyphs, which would make the row reflow every time the evaluation
   * counter gained a digit.
   */
  private static final float RESULT_RUNNING_W = 470f;

  /** Same reason as {@code MissionRow}: rewriting a label's text remeasures its glyphs. */
  private static final float TEXT_REFRESH_SECONDS = 0.25f;

  /**
   * The spinner is drawn smaller here than in the list: the result line is only {@code
   * DETAILS_BTN_H} tall, and an icon wider than its line would be the one thing setting the row's
   * height.
   */
  private static final float FOOTER_SPINNER_SIZE = 18f;

  private final float innerWidth;
  private final Container root;
  private final Container summary;
  private final ActionButton mainButton;
  private Consumer<MissionEntry> onShowDetails = entry -> {};
  private Consumer<MissionEntry> onCompute = entry -> {};
  private Consumer<MissionEntry> onWatch = entry -> {};

  /** The mission the footer shows, and the step its main button takes; null when none is shown. */
  private MissionEntry selected;

  private FooterAction mainAction;

  /** Set only while something runs for the selected mission, or waits to; null otherwise. */
  private MissionEntry runningEntry;

  private SpinnerIcon spinner;
  private Label resultLabel;
  private String resultTextValue;
  private float sinceTextRefresh;

  public PanelFooter(float width) {
    innerWidth = width - 2 * PAD_X;

    root = new Container(new BoxLayout(Axis.Y, FillMode.None));
    root.setBackground(FormStyles.footerBg());
    root.setPreferredSize(new Vector3f(width, HEIGHT, 0));
    root.setInsetsComponent(new InsetsComponent(new Insets3f(PAD_Y, PAD_X, PAD_Y, PAD_X)));

    summary = root.addChild(new Container(new BoxLayout(Axis.Y, FillMode.None)));
    summary.setBackground(null);
    summary.setPreferredSize(new Vector3f(innerWidth, HEIGHT - 2 * PAD_Y, 0));

    mainButton = new ActionButton(FooterAction.COMPUTE.text(), Look.PRIMARY);
    mainButton.setLocalTranslation(PAD_X + innerWidth - ActionButton.WIDTH, -PAD_Y, MAIN_BUTTON_Z);
    mainButton.addClickCommands(src -> takeMainStep());
  }

  public Container getNode() {
    return root;
  }

  /**
   * Sets the action run when the user opens the detail view from this footer.
   *
   * @param action the action, receiving the selected entry
   */
  public void setOnShowDetails(Consumer<MissionEntry> action) {
    this.onShowDetails = action != null ? action : entry -> {};
  }

  /**
   * Sets the action run when the user asks for the selected mission to be computed.
   *
   * @param action the action, receiving the selected entry
   */
  public void setOnCompute(Consumer<MissionEntry> action) {
    this.onCompute = action != null ? action : entry -> {};
  }

  /**
   * Sets the action run when the user asks to watch the selected mission fly.
   *
   * @param action the action, receiving the selected entry
   */
  public void setOnWatch(Consumer<MissionEntry> action) {
    this.onWatch = action != null ? action : entry -> {};
  }

  /**
   * Renders the details for the selected mission, or the idle hint when nothing is selected.
   *
   * @param entry the selected mission entry, or {@code null} when the selection was cleared
   */
  public void setSelectedMission(MissionEntry entry) {
    clear();

    if (entry == null) {
      Label hint = summary.addChild(new Label("Select a mission to see details", FormStyles.STYLE));
      hint.setFont(UiKit.ibmPlexMono(11));
      hint.setColor(FormStyles.TEXT_LO);
      return;
    }

    addIdentityLine(entry);
    summary.addChild(UiKit.vSpacer(LINE_GAP));
    addAttributeLine(entry);
    summary.addChild(UiKit.vSpacer(LINE_GAP));
    addResultLine(entry);
    showMainStep(entry);
  }

  /** Leaves the footer empty, for a session without a mission to select. */
  public void clear() {
    summary.clearChildren();
    mainButton.removeFromParent();
    selected = null;
    mainAction = null;
    runningEntry = null;
    spinner = null;
    resultLabel = null;
    sinceTextRefresh = 0f;
  }

  /**
   * Name, status and chosen optimization mode, and the mode the trajectory comes from when it is
   * another one. The name is cut when the rest does not leave it enough room.
   */
  private void addIdentityLine(MissionEntry entry) {
    MissionStatus status = entry.mission().getStatus();
    List<Panel> beside = new ArrayList<>();
    beside.add(tag("[ " + status.name() + " ]", MissionStatusColor.forStatus(status)));
    beside.add(modeChip(entry.getChosenOptimizationType()));
    if (entry.getEphemeris().isPresent()
        && entry.getOptimizationType() != entry.getChosenOptimizationType()) {
      String mode = ModePicker.title(entry.getOptimizationType());
      beside.add(tag("Result computed in " + mode, FormStyles.WARNING));
    }
    float room = innerWidth - MAIN_BUTTON_ROOM;
    for (Panel element : beside) {
      room -= ITEM_GAP + element.getPreferredSize().x;
    }

    Container row = summary.addChild(newRow());
    row.addChild(nameLabel(entry.mission().getName(), room));
    for (Panel element : beside) {
      row.addChild(UiKit.hSpacer(ITEM_GAP));
      row.addChild(element);
    }
  }

  private static Label nameLabel(String name, float room) {
    BitmapFont font = UiKit.sora(13);
    Label label =
        new Label(MissionResultText.fit(name, room, font::getLineWidth), FormStyles.STYLE);
    label.setFont(font);
    label.setColor(FormStyles.TEXT_PRIMARY);
    return label;
  }

  private static Label tag(String text, ColorRGBA color) {
    Label label = new Label(text, FormStyles.STYLE);
    label.setInsetsComponent(new InsetsComponent(new Insets3f(2, 8, 2, 8)));
    label.setFont(UiKit.ibmPlexMono(11));
    label.setColor(color);
    return label;
  }

  /**
   * Mission type, planned launch date and launch site, as dim-key / bright-value pairs. The line
   * runs beside the bottom of the main button, so the site, last on it, is cut when the line would
   * reach the button: a lunar mission whose window is searched, from the longest site name.
   */
  private void addAttributeLine(MissionEntry entry) {
    Container row = summary.addChild(newRow());

    addField(row, "TYPE", MissionTypes.label(entry), true);
    addField(row, "LAUNCH", scheduleLabel(entry), false);
    String site = siteLabel(entry);
    Label siteValue = addField(row, "SITE", site, false);
    float overflow = row.getPreferredSize().x - (innerWidth - MAIN_BUTTON_ROOM);
    if (overflow > 0) {
      BitmapFont font = siteValue.getFont();
      siteValue.setText(
          MissionResultText.fit(site, font.getLineWidth(site) - overflow, font::getLineWidth));
    }
  }

  /**
   * The one line of result the footer can hold: what the mission achieved, or why it failed. The
   * osculating convention is the one shown here - it is the launcher accuracy convention, the one
   * that demonstrates targeting quality. The mean orbit differs from it by kilometres through J2
   * short-period terms alone, so a single line showing the mean orbit would make a perfect
   * insertion look like a miss; both conventions live side by side in the detail view instead.
   */
  private void addResultLine(MissionEntry entry) {
    Container row = summary.addChild(newRow());

    MissionStatus status = entry.mission().getStatus();
    boolean running = status == MissionStatus.COMPUTING || status.isSearchingWindow();
    if (running) {
      runningEntry = entry;
      spinner = new SpinnerIcon(FOOTER_SPINNER_SIZE, DETAILS_BTN_H, FormStyles.WARNING);
      row.addChild(spinner.getNode());
      row.addChild(UiKit.hSpacer(KEY_VALUE_GAP));
    }

    Label text = row.addChild(new Label(resultText(entry), FormStyles.STYLE));
    text.setFont(UiKit.ibmPlexMono(11));
    text.setColor(status == MissionStatus.FAILED ? FormStyles.DANGER : FormStyles.TEXT_SECONDARY);
    centerOnButtonHeight(text, DETAILS_BTN_H);
    if (running) {
      resultLabel = text;
      resultTextValue = text.getText();
      text.setPreferredSize(new Vector3f(RESULT_RUNNING_W, DETAILS_BTN_H, 0));
    }

    if (hasDetailsToShow(entry)) {
      row.addChild(UiKit.hSpacer(FIELD_GAP + 50));
      row.addChild(detailsButton(entry));
    }
  }

  /**
   * Advances what the footer animates. A no-op unless something runs for the selected mission.
   *
   * @param tpf the frame time in seconds
   */
  public void update(float tpf) {
    if (spinner == null) {
      return;
    }
    MissionProgress progress = runningEntry.getProgress().orElse(null);
    spinner.setTint(
        progress != null && progress.state() == MissionProgress.State.QUEUED
            ? FormStyles.TEXT_LO
            : FormStyles.WARNING);
    spinner.update(tpf);

    sinceTextRefresh += tpf;
    if (sinceTextRefresh < TEXT_REFRESH_SECONDS) {
      return;
    }
    sinceTextRefresh = 0f;
    String text = resultText(runningEntry);
    if (!text.equals(resultTextValue)) {
      resultTextValue = text;
      resultLabel.setText(text);
    }
  }

  private static void centerOnButtonHeight(Label label, float buttonHeight) {
    // Read after the font is set: the preferred width is measured from the glyphs.
    label.setPreferredSize(new Vector3f(label.getPreferredSize().x, buttonHeight, 0));
    label.setTextVAlignment(VAlignment.Center);
  }

  private String resultText(MissionEntry entry) {
    if (entry.mission().getStatus() == MissionStatus.FAILED) {
      return MissionResultText.truncate(
          "ERROR  " + entry.getLastError().orElse("computation failed"), RESULT_MAX_CHARS);
    }
    if (entry.mission().getStatus() == MissionStatus.COMPUTING) {
      return entry.getProgress().map(MissionProgressText::detailLine).orElse(COMPUTING_TEXT);
    }
    if (entry.mission().getStatus().isSearchingWindow()) {
      return entry
          .getProgress()
          .map(MissionProgressText::searchLine)
          .orElse(MissionProgressText.SEARCHING);
    }
    return achievedSummary(entry).orElse(NO_RESULT);
  }

  /** {@code "ORBIT 400000 x 400114 m i=51.60 deg MISS +0 / +114 m +0.0012 deg"}. */
  private static Optional<String> achievedSummary(MissionEntry entry) {
    Optional<AchievedOrbit> achieved = entry.getAchievedOrbit();
    if (achieved.isEmpty() || !achieved.get().hasOsculating()) {
      return Optional.empty();
    }
    OrbitElements osculating = achieved.get().osculating();
    StringBuilder line =
        new StringBuilder("ORBIT ")
            .append(MissionResultText.formatAltitudes(osculating))
            .append(' ')
            .append(MissionResultText.formatInclination(osculating.inclination()));
    MissionTargetOrbit.forEntry(entry)
        .ifPresent(
            target -> line.append("   ").append(MissionResultText.formatMiss(osculating, target)));
    return Optional.of(MissionResultText.truncate(line.toString(), RESULT_MAX_CHARS));
  }

  /** Whether the detail view would have anything to show beyond what this line already says. */
  private static boolean hasDetailsToShow(MissionEntry entry) {
    return entry.getAchievedOrbit().isPresent()
        || entry.getPerformanceReport().isPresent()
        || entry.getLastError().isPresent();
  }

  private void showMainStep(MissionEntry entry) {
    selected = entry;
    mainAction = FooterAction.of(entry);
    mainButton.setText(mainAction.text());
    mainButton.setEnabled(mainAction.isEnabled());
    root.attachChild(mainButton);
    // Lemur sizes a panel only when its parent lays it out, and nothing lays this one out.
    mainButton.setSize(new Vector3f(ActionButton.WIDTH, ActionButton.HEIGHT, 0));
  }

  /** Lemur runs no click command on a disabled button: a greyed step never gets here. */
  private void takeMainStep() {
    if (selected == null) {
      return;
    }
    if (mainAction.isWatch()) {
      onWatch.accept(selected);
    } else {
      onCompute.accept(selected);
    }
  }

  private Button detailsButton(MissionEntry entry) {
    Button btn = new ActionButton(DETAILS_LABEL, Look.TEXT, DETAILS_BTN_W, DETAILS_BTN_H);
    btn.addClickCommands(src -> onShowDetails.accept(entry));
    return btn;
  }

  private Label addField(Container row, String key, String value, boolean first) {
    if (!first) {
      row.addChild(UiKit.hSpacer(FIELD_GAP));
      Label separator = row.addChild(new Label(SEPARATOR, FormStyles.STYLE));
      separator.setFont(UiKit.ibmPlexMono(11));
      separator.setColor(FormStyles.BORDER);
      row.addChild(UiKit.hSpacer(FIELD_GAP));
    }

    Label keyLabel = row.addChild(new Label(key, FormStyles.STYLE));
    keyLabel.setFont(UiKit.ibmPlexMono(11));
    keyLabel.setColor(FormStyles.TEXT_LO);

    row.addChild(UiKit.hSpacer(KEY_VALUE_GAP));

    Label valueLabel = row.addChild(new Label(value, FormStyles.STYLE));
    valueLabel.setFont(UiKit.ibmPlexMono(11));
    valueLabel.setColor(FormStyles.TEXT_SECONDARY);
    return valueLabel;
  }

  /**
   * Small pill giving in letters the mode the row shows as an icon, so what the mission would be
   * recomputed in is readable without decoding it.
   */
  private static Container modeChip(OptimizationType type) {
    Container chip = new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE);
    chip.setInsetsComponent(new InsetsComponent(new Insets3f(2, 8, 2, 8)));

    Label label = chip.addChild(new Label(type.name(), FormStyles.STYLE));
    label.setFont(UiKit.ibmPlexMono(11));
    label.setColor(FormStyles.ACCENT_BRIGHT);
    return chip;
  }

  /** The launch date, worded as the earliest one while its window is searched. */
  private static String scheduleLabel(MissionEntry entry) {
    String earliest = entry.mission().getStatus().isSearchingWindow() ? "from " : "";
    return entry
        .getScheduledDate()
        .map(date -> earliest + TimeConverter.formatDate(date))
        .orElse(UNSCHEDULED);
  }

  /**
   * The cosmodrome name picked in the wizard, falling back to the site's coordinates for a spec
   * built outside it. Legacy entries wrapping a pre-built mission carry no {@link MissionSpec} at
   * all and have nothing to show.
   */
  private static String siteLabel(MissionEntry entry) {
    return entry
        .spec()
        .map(
            spec ->
                spec.hasSiteName()
                    ? spec.siteName()
                    : formatCoordinates(spec.latitude(), spec.longitude()))
        .orElse(UNKNOWN);
  }

  private static String formatCoordinates(double latitude, double longitude) {
    return String.format(
        Locale.ROOT,
        "%.2f%s %.2f%s",
        Math.abs(latitude),
        latitude >= 0 ? "N" : "S",
        Math.abs(longitude),
        longitude >= 0 ? "E" : "W");
  }

  private static Container newRow() {
    Container row = new Container(new BoxLayout(Axis.X, FillMode.None));
    row.setBackground(null);
    return row;
  }
}
