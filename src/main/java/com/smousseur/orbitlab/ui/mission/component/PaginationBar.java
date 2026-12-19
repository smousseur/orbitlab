package com.smousseur.orbitlab.ui.mission.component;

import com.jme3.math.Vector3f;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.InsetsComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.Hover;
import com.smousseur.orbitlab.ui.form.FormStyles;

/**
 * Compact pagination chip with previous/next chevrons and a "Page X/Y" label. Reused by both the
 * mission display HUD and the mission roster modal.
 */
public final class PaginationBar {

  private static final float SIDE_PAD = 8f;
  private static final float LABEL_GAP = 4f;

  private final Container root;
  private final Hover prev;
  private final Hover next;
  private final Label currentLabel;
  private final Label totalLabel;

  private Runnable onPrev = () -> {};
  private Runnable onNext = () -> {};

  public PaginationBar(float width, float height) {
    root = new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE);
    root.setPreferredSize(new Vector3f(width, height, 0));
    TbtQuadBackgroundComponent bg = UiKit.wizardBg9("input", 8);
    bg.setMargin(0, 0);
    root.setBackground(bg);
    root.setInsetsComponent(new InsetsComponent(new Insets3f(0, SIDE_PAD, 0, SIDE_PAD)));

    prev = addChevron(height, "icon-pager-prev", () -> onPrev.run());

    root.addChild(UiKit.hSpacer(LABEL_GAP));

    Label pageLabel = new Label("Page ", FormStyles.STYLE);
    pageLabel.setFont(UiKit.sora(12));
    pageLabel.setColor(FormStyles.TEXT_SECONDARY);
    pageLabel.setTextVAlignment(VAlignment.Center);
    pageLabel.setPreferredSize(new Vector3f(pageLabel.getPreferredSize().x, height, 0));
    root.addChild(pageLabel);
    root.addChild(UiKit.hSpacer(LABEL_GAP));

    currentLabel = new Label("1", FormStyles.STYLE);
    currentLabel.setFont(UiKit.sora(12));
    currentLabel.setColor(FormStyles.TEXT_PRIMARY);
    currentLabel.setTextHAlignment(HAlignment.Left);
    currentLabel.setTextVAlignment(VAlignment.Center);
    currentLabel.setPreferredSize(new Vector3f(10f, height, 0));
    root.addChild(currentLabel);

    totalLabel = new Label("/1", FormStyles.STYLE);
    totalLabel.setFont(UiKit.sora(12));
    totalLabel.setColor(FormStyles.TEXT_SECONDARY);
    totalLabel.setTextHAlignment(HAlignment.Left);
    totalLabel.setTextVAlignment(VAlignment.Center);
    totalLabel.setPreferredSize(new Vector3f(18f, height, 0));
    root.addChild(totalLabel);

    root.addChild(UiKit.hSpacer(LABEL_GAP));

    next = addChevron(height - 5, "icon-pager-next", () -> onNext.run());
    root.addChild(UiKit.hSpacer(SIDE_PAD));
  }

  public Container getNode() {
    return root;
  }

  public void setOnPrev(Runnable r) {
    this.onPrev = r != null ? r : () -> {};
  }

  public void setOnNext(Runnable r) {
    this.onNext = r != null ? r : () -> {};
  }

  /** Update the label and enable/disable chevrons based on the current page state. */
  public void refresh(int currentPage, int pageCount) {
    int total = Math.max(1, pageCount);
    int display = Math.min(Math.max(0, currentPage), total - 1) + 1;
    currentLabel.setText(String.valueOf(display));
    totalLabel.setText("/" + total);
    prev.setEnabled(currentPage > 0);
    next.setEnabled(currentPage < total - 1);
  }

  private Hover addChevron(float size, String glyph, Runnable onClick) {
    Container chevron = new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE);
    chevron.setPreferredSize(new Vector3f(size, size, 0));
    root.addChild(chevron);
    return Hover.on(
        chevron,
        state ->
            chevron.setBackground(
                UiKit.flat(
                    switch (state) {
                      case REST -> glyph;
                      case HOVERED -> glyph + "-hover";
                      case DISABLED -> glyph + "-disabled";
                    })),
        onClick);
  }
}
