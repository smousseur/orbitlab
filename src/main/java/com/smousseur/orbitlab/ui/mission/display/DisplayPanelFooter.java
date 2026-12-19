package com.smousseur.orbitlab.ui.mission.display;

import com.jme3.math.Vector3f;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.InsetsComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.component.PaginationBar;

final class DisplayPanelFooter {

  static final float HEIGHT = 30f;
  private static final float PAGINATION_WIDTH = 147f;
  private static final float HIDE_ALL_WIDTH = 60f;
  private static final float SIDE_INSET = 5f;

  private final Container root;
  private final Container paginationSlot;
  private final PaginationBar pagination;
  private final ActionButton hideAll;
  private Runnable onHideAll = () -> {};

  DisplayPanelFooter(float totalWidth) {
    root = new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE);
    root.setPreferredSize(new Vector3f(totalWidth, HEIGHT, 0));
    root.setInsetsComponent(new InsetsComponent(new Insets3f(0, SIDE_INSET, 0, SIDE_INSET)));
    root.setBackground(null);

    paginationSlot = new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE);
    paginationSlot.setBackground(null);
    paginationSlot.setPreferredSize(new Vector3f(PAGINATION_WIDTH, HEIGHT, 0));
    root.addChild(paginationSlot);

    pagination = new PaginationBar(PAGINATION_WIDTH, HEIGHT);

    float spacerWidth = totalWidth - 2 * SIDE_INSET - PAGINATION_WIDTH - HIDE_ALL_WIDTH;
    root.addChild(UiKit.hSpacer(Math.max(0, spacerWidth - 20)));

    hideAll = new ActionButton("Hide all", Look.TEXT, HIDE_ALL_WIDTH, HEIGHT);
    hideAll.addClickCommands(src -> onHideAll.run());
    // The panel refreshes its footer when its list changes, and an empty list never does.
    hideAll.setEnabled(false);
    root.addChild(hideAll);
  }

  void setOnHideAll(Runnable r) {
    this.onHideAll = r != null ? r : () -> {};
  }

  void setOnPrev(Runnable r) {
    pagination.setOnPrev(r);
  }

  void setOnNext(Runnable r) {
    pagination.setOnNext(r);
  }

  void refresh(int visibleCount, int pageIndex, int pageCount) {
    hideAll.setEnabled(visibleCount > 0);

    boolean showPagination = pageCount > 1;
    boolean attached = pagination.getNode().getParent() != null;
    if (showPagination) {
      if (!attached) paginationSlot.addChild(pagination.getNode());
      pagination.refresh(pageIndex, pageCount);
    } else if (attached) {
      paginationSlot.clearChildren();
    }
  }

  Container getNode() {
    return root;
  }
}
