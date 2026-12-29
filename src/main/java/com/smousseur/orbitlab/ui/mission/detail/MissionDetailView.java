package com.smousseur.orbitlab.ui.mission.detail;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.InsetsComponent;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.component.OneLineName;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.MissionStatusColor;
import com.smousseur.orbitlab.ui.mission.report.MissionOutcome;
import com.smousseur.orbitlab.ui.mission.report.ReportSource;

/**
 * The detail screen of one mission: whether it reached its objective, and otherwise why it has no
 * answer to give. Occupies the panel's content area in place of the mission list.
 *
 * <p>Rebuilt from scratch on every display — like the footer, it holds no state beyond its
 * containers, and the panel owns the refresh cadence.
 *
 * <p>ASCII only, same constraint as the rest of the mission panel: the bundled bitmap fonts carry
 * glyphs 32-127.
 */
public final class MissionDetailView {

  private static final float PAD_X = 32f;
  private static final float PAD_Y = 20f;
  private static final float BACK_BTN_W = 60f;
  private static final float REPORT_BTN_W = 90f;
  private static final float HEADER_H = ActionButton.COMPACT_HEIGHT;

  private static final float HEADER_GAP = 16f;
  private static final float ITEM_GAP = 12f;
  private static final float LINE_GAP = 4f;
  private static final int ERROR_WRAP_CHARS = 78;

  private static final String NO_RESULT =
      "This mission has not produced a result yet - run Compute.";

  private final Container root;

  private Runnable onBack = () -> {};
  private Runnable onReport = () -> {};

  /**
   * Builds the detail view of one mission.
   *
   * @param entry the mission to detail
   * @param width the panel width
   * @param height the content area height
   */
  public MissionDetailView(MissionEntry entry, float width, float height) {
    root = new Container(new BoxLayout(Axis.Y, FillMode.None));
    root.setBackground(null);
    root.setPreferredSize(new Vector3f(width, height, 0));
    root.setInsetsComponent(new InsetsComponent(new Insets3f(PAD_Y, PAD_X, PAD_Y, PAD_X)));

    addHeader(entry, width - 2 * PAD_X);
    root.addChild(UiKit.vSpacer(HEADER_GAP));

    switch (entry.mission().getStatus()) {
      case FAILED -> addError(entry);
      case READY ->
          MissionOutcome.of(entry)
              .ifPresentOrElse(
                  outcome -> root.addChild(new OutcomeView(outcome, width - 2 * PAD_X).getNode()),
                  () -> addLine(MissionOutcome.UNREADABLE, FormStyles.TEXT_SECONDARY));
      default -> addLine(NO_RESULT, FormStyles.TEXT_LO);
    }
  }

  public Container getNode() {
    return root;
  }

  /**
   * Sets the action run when the user leaves the detail view.
   *
   * @param action the action
   */
  public void setOnBack(Runnable action) {
    this.onBack = action != null ? action : () -> {};
  }

  /**
   * Sets the action run when the user asks for the report of the flight.
   *
   * @param action the action
   */
  public void setOnReport(Runnable action) {
    this.onReport = action != null ? action : () -> {};
  }

  /**
   * The name gives way to the status and to the report button, which have to stay in the window.
   * The button is only there when it has a flight to report.
   */
  private void addHeader(MissionEntry entry, float innerWidth) {
    Container row = root.addChild(newRow());

    Button back = new ActionButton("< Back", Look.TEXT, BACK_BTN_W, HEADER_H);
    back.setTextHAlignment(HAlignment.Left);
    back.addClickCommands(src -> onBack.run());
    row.addChild(back);

    row.addChild(UiKit.hSpacer(ITEM_GAP));

    MissionStatus status = entry.mission().getStatus();
    Label statusLabel = new Label("[ " + status.name() + " ]", FormStyles.STYLE);
    statusLabel.setFont(UiKit.ibmPlexMono(11));
    statusLabel.setColor(MissionStatusColor.forStatus(status));
    centerOnButtonHeight(statusLabel);

    Label name = row.addChild(new Label("", FormStyles.STYLE));
    name.setFont(UiKit.sora(13));
    name.setColor(FormStyles.TEXT_PRIMARY);
    boolean reportable = ReportSource.of(entry).isPresent();
    float room = innerWidth - BACK_BTN_W - 2 * ITEM_GAP - statusLabel.getPreferredSize().x;
    if (reportable) {
      room -= ITEM_GAP + REPORT_BTN_W;
    }
    OneLineName.write(name, entry.mission().getName(), room);
    centerOnButtonHeight(name);

    row.addChild(UiKit.hSpacer(ITEM_GAP));
    row.addChild(statusLabel);

    if (reportable) {
      row.addChild(UiKit.hSpacer(ITEM_GAP + room - name.getPreferredSize().x));
      Button report = new ActionButton("Report", Look.OUTLINE, REPORT_BTN_W, HEADER_H);
      report.addClickCommands(src -> onReport.run());
      row.addChild(report);
    }
  }

  /**
   * Grows a header label's box to the height of the buttons and centres its text in it, so that all
   * sit on the same baseline. {@code BoxLayout} on the X axis aligns the top edges of its children,
   * and the buttons are taller than a line of text, so without this the caption is drawn a few
   * pixels low. Same idiom as {@code MissionRow}, which centres its cells over the row height.
   *
   * @param label the label to grow, already carrying its final font
   */
  private static void centerOnButtonHeight(Label label) {
    // Read after the font and the text are set: the preferred width is measured from the glyphs.
    label.setPreferredSize(new Vector3f(label.getPreferredSize().x, HEADER_H, 0));
    label.setTextVAlignment(VAlignment.Center);
  }

  /**
   * The raw failure, wrapped rather than clipped: this is the only place it can be read in full.
   */
  private void addError(MissionEntry entry) {
    addLine("ERROR", FormStyles.DANGER);
    root.addChild(UiKit.vSpacer(LINE_GAP));
    String message = entry.getLastError().orElse("computation failed, no detail recorded");
    for (int i = 0; i < message.length(); i += ERROR_WRAP_CHARS) {
      addLine(
          message.substring(i, Math.min(message.length(), i + ERROR_WRAP_CHARS)),
          FormStyles.TEXT_SECONDARY);
    }
  }

  private void addLine(String text, ColorRGBA color) {
    Label label = root.addChild(new Label(text, FormStyles.STYLE));
    label.setFont(UiKit.ibmPlexMono(11));
    label.setColor(color);
    root.addChild(UiKit.vSpacer(LINE_GAP));
  }

  private static Container newRow() {
    Container row = new Container(new BoxLayout(Axis.X, FillMode.None));
    row.setBackground(null);
    return row;
  }
}
