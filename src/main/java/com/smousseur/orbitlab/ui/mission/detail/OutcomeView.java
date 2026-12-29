package com.smousseur.orbitlab.ui.mission.detail;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.MissionToneColor;
import com.smousseur.orbitlab.ui.mission.report.MissionOutcome;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Cell;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Row;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import com.smousseur.orbitlab.ui.mission.report.ReportPage.Verdict;
import java.util.List;
import java.util.Locale;

/**
 * Whether a mission reached its objective: a banner with the answer and its reasons, the table of
 * what it is held against, then the main figures of its flight on one row.
 */
final class OutcomeView {

  private static final float BLOCK_GAP = 14f;
  private static final float TEXT_LINE = 16f;

  /** The banner is barely tinted: any stronger, its colour drowns the one of its text. */
  private static final float BANNER_ALPHA = 0.045f;

  private static final float BANNER_PAD_X = 16f;
  private static final float BANNER_PAD_Y = 11f;
  private static final float BANNER_TITLE = 18f;

  private static final float HEAD_HEIGHT = 20f;
  private static final float ROW_HEIGHT = 24f;

  /** As many as the criteria have columns, for a content of 656 px; each holds its widest text. */
  private static final float[] COLUMN_WIDTHS = {140f, 110f, 110f, 106f, 98f, 92f};

  /** The most figures a flight has: fewer leave the end of the row empty. */
  private static final int FIGURES = 4;

  private static final float FIGURE_GAP = 12f;
  private static final float FIGURE_HEIGHT = 54f;

  private final Container root = box(Axis.Y);
  private final float width;

  /**
   * @param outcome what to show
   * @param width the width available
   */
  OutcomeView(MissionOutcome outcome, float width) {
    this.width = width;
    root.addChild(banner(outcome.verdict()));
    root.addChild(UiKit.vSpacer(BLOCK_GAP));
    addCriteria(outcome);
    root.addChild(UiKit.vSpacer(BLOCK_GAP));
    root.addChild(figures(outcome.figures()));
  }

  Container getNode() {
    return root;
  }

  private Container banner(Verdict verdict) {
    ColorRGBA color = MissionToneColor.of(verdict.tone());
    TbtQuadBackgroundComponent fill = UiKit.commonBg9("button-fill", 8);
    fill.setMargin(BANNER_PAD_X, BANNER_PAD_Y);
    fill.setColor(FormStyles.withAlpha(color, BANNER_ALPHA));

    Container banner = box(Axis.Y);
    banner.setBackground(fill);
    banner.setPreferredSize(
        new Vector3f(
            width, 2 * BANNER_PAD_Y + BANNER_TITLE + TEXT_LINE * verdict.reasons().size(), 0));
    float inside = width - 2 * BANNER_PAD_X;
    Label title = cell(verdict.text(), inside, BANNER_TITLE, color);
    title.setFont(UiKit.sora(13));
    banner.addChild(title);
    for (String reason : verdict.reasons()) {
      banner.addChild(cell(reason, inside, TEXT_LINE, FormStyles.TEXT_PRIMARY));
    }
    return banner;
  }

  private void addCriteria(MissionOutcome outcome) {
    Container head = root.addChild(box(Axis.X));
    List<String> columns = outcome.columns();
    for (int i = 0; i < columns.size(); i++) {
      String title = columns.get(i).toUpperCase(Locale.ROOT);
      head.addChild(cell(title, COLUMN_WIDTHS[i], HEAD_HEIGHT, FormStyles.TEXT_LO));
    }
    root.addChild(rule());
    for (Row criterion : outcome.criteria()) {
      Container row = root.addChild(box(Axis.X));
      List<Cell> cells = criterion.cells();
      for (int i = 0; i < cells.size(); i++) {
        Cell cell = cells.get(i);
        row.addChild(cell(cell.text(), COLUMN_WIDTHS[i], ROW_HEIGHT, colorOf(cell, i == 0)));
      }
    }
    root.addChild(rule());
  }

  private static ColorRGBA colorOf(Cell cell, boolean name) {
    if (cell.tone() != null) {
      return MissionToneColor.of(cell.tone());
    }
    return name ? FormStyles.TEXT_PRIMARY : FormStyles.TEXT_SECONDARY;
  }

  private Container figures(List<Tile> figures) {
    float figureWidth = (width - (FIGURES - 1) * FIGURE_GAP) / FIGURES;
    Container row = box(Axis.X);
    for (Tile figure : figures) {
      if (figure != figures.getFirst()) {
        row.addChild(UiKit.hSpacer(FIGURE_GAP));
      }
      row.addChild(figure(figure, figureWidth));
    }
    return row;
  }

  private static Container figure(Tile figure, float width) {
    String value = figure.unit() == null ? figure.value() : figure.value() + " " + figure.unit();
    Container box = box(Axis.Y);
    box.setPreferredSize(new Vector3f(width, FIGURE_HEIGHT, 0));
    box.addChild(cell(figure.label(), width, TEXT_LINE, FormStyles.TEXT_LO));
    Label shown = cell(value, width, FIGURE_HEIGHT - 2 * TEXT_LINE, FormStyles.TEXT_PRIMARY);
    shown.setFont(UiKit.ibmPlexMono(13));
    box.addChild(shown);
    if (figure.note() != null) {
      box.addChild(cell(figure.note(), width, TEXT_LINE, FormStyles.TEXT_LO));
    }
    return box;
  }

  private Container rule() {
    Container rule = box(Axis.X);
    rule.setBackground(new QuadBackgroundComponent(FormStyles.BORDER));
    rule.setPreferredSize(new Vector3f(width, 1f, 0));
    return rule;
  }

  private static Label cell(String text, float width, float height, ColorRGBA color) {
    Label label = new Label(text, FormStyles.STYLE);
    label.setFont(UiKit.ibmPlexMono(11));
    label.setColor(color);
    label.setTextVAlignment(VAlignment.Center);
    label.setPreferredSize(new Vector3f(width, height, 0));
    return label;
  }

  private static Container box(Axis axis) {
    Container box = new Container(new BoxLayout(axis, FillMode.None));
    box.setBackground(null);
    return box;
  }
}
