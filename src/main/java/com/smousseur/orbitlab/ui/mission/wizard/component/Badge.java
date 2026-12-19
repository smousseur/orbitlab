package com.smousseur.orbitlab.ui.mission.wizard.component;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.InsetsComponent;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.form.FormStyles;

public class Badge {

  public enum Variant {
    SUCCESS,
    WARNING,
    MUTED
  }

  private static final float CHECK_SIZE = 10f;

  /**
   * Darkens the green skin, which lets the blue of a chosen card through: drawn as it is, the green
   * text has a contrast of 4.0 there, and of 4.7 with this shade.
   */
  private static final ColorRGBA SUCCESS_SHADE = new ColorRGBA(0.6f, 0.6f, 0.6f, 1f);

  private final Container root;

  public Badge(String text, Variant variant) {
    root = new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE);
    root.setInsetsComponent(new InsetsComponent(new Insets3f(3, 8, 3, 8)));

    String bgTex;
    ColorRGBA fg;
    switch (variant) {
      case SUCCESS -> {
        bgTex = "badge-ready";
        fg = FormStyles.SUCCESS;
      }
      case WARNING -> {
        bgTex = "badge-wip";
        fg = FormStyles.WARNING;
      }
      default -> {
        bgTex = "badge-ready";
        fg = FormStyles.TEXT_SECONDARY;
      }
    }

    TbtQuadBackgroundComponent skin = UiKit.wizardBg9(bgTex, 7);
    root.setBackground(skin);

    if (variant == Variant.SUCCESS) {
      skin.setColor(SUCCESS_SHADE);
      QuadBackgroundComponent drawing = UiKit.wizardFlat("icon-check-white");
      drawing.setColor(fg);
      Container check = new Container();
      check.setPreferredSize(new Vector3f(CHECK_SIZE, CHECK_SIZE, 0));
      check.setBackground(drawing);
      root.addChild(check);
      root.addChild(UiKit.hSpacer(4));
    }

    Label label = root.addChild(new Label(text, FormStyles.STYLE));
    label.setFont(UiKit.ibmPlexMono(11));
    label.setColor(fg);
    label.setPreferredSize(new Vector3f(label.getPreferredSize().x, label.getPreferredSize().y, 0));
  }

  public Container getNode() {
    return root;
  }
}
