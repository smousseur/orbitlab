package com.smousseur.orbitlab.ui.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.simsilica.lemur.Label;
import com.smousseur.orbitlab.ui.CutName;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.form.FormStyles;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A name of any length takes one line, in the room it is given. */
class OneLineNameTest {

  private static final float ROOM = 184f;

  private static HeadlessInterface app;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  /** Letter by letter, so that one of them falls just short of the room, and others on a space. */
  @Test
  void everyLengthTakesOneLine() {
    for (int length = 1; length <= CutName.LONG.length(); length++) {
      String name = CutName.LONG.substring(0, length);
      Label label = written(name);

      assertEquals(1, CutName.linesOf(label), () -> "lines of \"" + label.getText() + '"');
      assertTrue(CutName.rightOf(label) <= ROOM, () -> "too wide: " + label.getText());
    }
  }

  /** Lemur measures it two pixels short, and would break it over two lines. */
  @Test
  void aSpaceAtTheEndDoesNotCount() {
    assertEquals("LEO-001", written("LEO-001 ").getText());
  }

  private static Label written(String name) {
    Label label = new Label("", FormStyles.STYLE);
    label.setFont(UiKit.sora(13));
    OneLineName.write(label, name, ROOM);
    label.setPreferredSize(new Vector3f(ROOM, 34f, 0));
    label.updateLogicalState(0.016f);
    label.updateGeometricState();
    return label;
  }
}
