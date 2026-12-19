package com.smousseur.orbitlab.ui.mission.wizard.component;

import com.jme3.math.Vector3f;
import com.simsilica.lemur.*;
import com.simsilica.lemur.component.BoxLayout;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.Hover;
import com.smousseur.orbitlab.ui.form.FormStyles;

public class SelectableCard {

  public enum State {
    IDLE,
    SELECTED,
    DISABLED
  }

  public enum Variant {
    MISSION,
    LAUNCHER
  }

  private static final float GAP_ICON_TITLE = 8f;
  private static final float GAP_TITLE_SUBTITLE = 2f;
  private static final float GAP_SUBTITLE_VALUE = 2f;
  private static final float GAP_VALUE_BADGE = 10f;

  private final Container root;
  private final Variant variant;
  private final Hover hover;
  private State state;

  public SelectableCard(
      float width,
      float height,
      String title,
      String subtitle,
      String value,
      Badge badge,
      State initial,
      String iconPath,
      float iconSize,
      Variant variant) {
    this.state = initial;
    this.variant = variant;

    root = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    root.setPreferredSize(new Vector3f(width, height, 0));

    Container content = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    content.setBackground(null);

    Container iconNode;
    if (iconPath != null) {
      iconNode = UiKit.iconPlaceholder(iconPath, iconSize, iconSize);
    } else {
      iconNode = new Container();
      iconNode.setPreferredSize(new Vector3f(iconSize, iconSize, 0));
      iconNode.setBackground(null);
    }
    content.addChild(centerH(iconNode, width));
    content.addChild(UiKit.vSpacer(GAP_ICON_TITLE));

    Label titleLabel = new Label(title, FormStyles.STYLE);
    titleLabel.setFont(UiKit.sora(13));
    titleLabel.setColor(FormStyles.TEXT_PRIMARY);
    titleLabel.setTextHAlignment(HAlignment.Center);
    titleLabel.setPreferredSize(new Vector3f(width, titleLabel.getPreferredSize().y, 0));
    content.addChild(titleLabel);
    content.addChild(UiKit.vSpacer(GAP_TITLE_SUBTITLE));

    Label subtitleLabel = new Label(subtitle, FormStyles.STYLE);
    subtitleLabel.setFont(UiKit.ibmPlexMono(11));
    subtitleLabel.setColor(FormStyles.TEXT_SECONDARY);
    subtitleLabel.setTextHAlignment(HAlignment.Center);
    subtitleLabel.setPreferredSize(new Vector3f(width, subtitleLabel.getPreferredSize().y, 0));
    content.addChild(subtitleLabel);

    if (value != null) {
      content.addChild(UiKit.vSpacer(GAP_SUBTITLE_VALUE));
      Label valueLabel = new Label(value, FormStyles.STYLE);
      valueLabel.setFont(UiKit.ibmPlexMono(11));
      valueLabel.setColor(FormStyles.TEXT_SECONDARY);
      valueLabel.setTextHAlignment(HAlignment.Center);
      valueLabel.setPreferredSize(new Vector3f(width, valueLabel.getPreferredSize().y, 0));
      content.addChild(valueLabel);
    }

    if (badge != null) {
      content.addChild(UiKit.vSpacer(GAP_VALUE_BADGE));
      content.addChild(centerH(badge.getNode(), width));
      root.addChild(UiKit.vSpacer(GAP_VALUE_BADGE));
    }

    float contentHeight = content.getPreferredSize().y;
    float vPad = Math.max(0f, (height - contentHeight - 40) / 2f);
    root.addChild(UiKit.vSpacer(vPad));
    root.addChild(content);
    root.addChild(UiKit.vSpacer(vPad));

    hover =
        initial == State.DISABLED
            ? Hover.inert(this::paint)
            : Hover.on(root, this::paint, () -> applyState(State.SELECTED));
  }

  public Container getNode() {
    return root;
  }

  private static Container centerH(Container child, float cardWidth) {
    Container row = new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE);
    row.setBackground(null);
    float childWidth = child.getPreferredSize().x;
    float pad = Math.max(0f, (cardWidth - childWidth - 24) / 2f);
    row.addChild(UiKit.hSpacer(pad));
    row.addChild(child);
    row.addChild(UiKit.hSpacer(pad));
    return row;
  }

  public final void applyState(State newState) {
    this.state = newState;
    hover.repaint();
  }

  private void paint(Hover.State pointer) {
    String base = variant == Variant.MISSION ? "card-mission" : "card-launcher";
    String skin =
        switch (state) {
          case IDLE -> pointer == Hover.State.HOVERED ? base + "-hover" : base;
          case SELECTED -> base + "-selected";
          case DISABLED -> variant == Variant.MISSION ? base + "-disabled" : base;
        };
    root.setBackground(UiKit.wizardBg9(skin, variant == Variant.MISSION ? 12 : 10));
  }
}
