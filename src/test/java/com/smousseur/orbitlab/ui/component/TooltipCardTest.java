package com.smousseur.orbitlab.ui.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.TooltipCard.Line;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The card a tooltip is drawn on: as large as its text, and nothing to the pointer. */
class TooltipCardTest {

  private static HeadlessInterface app;

  private final TooltipCard card = new TooltipCard();

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @Test
  void holdsEveryLineInsideItsEdges() {
    card.write(List.of(title("Precise"), detail("Slowest, minimizes the propellant load")));

    List<Label> lines = lines();
    assertEquals(2, lines.size());
    float bottomOfTheLineAbove = 0f;
    for (Label line : lines) {
      Vector3f at = line.getLocalTranslation();
      Vector3f size = line.getSize();
      assertTrue(at.x >= TooltipCard.PAD_X);
      assertTrue(at.x + size.x <= card.getSize().x - TooltipCard.PAD_X);
      assertTrue(at.y <= bottomOfTheLineAbove - 1f);
      bottomOfTheLineAbove = at.y - size.y;
    }
    assertTrue(card.getSize().y >= TooltipCard.PAD_Y - bottomOfTheLineAbove);
  }

  @Test
  void replacesWhatItSaidAndFitsTheNewText() {
    card.write(List.of(title("Precise"), detail("Slowest, minimizes the propellant load")));
    Vector3f before = card.getSize().clone();

    card.write(List.of(title("Edit")));

    assertEquals(List.of("Edit"), lines().stream().map(Label::getText).toList());
    assertTrue(card.getSize().x < before.x);
    assertTrue(card.getSize().y < before.y);
  }

  /** It is written again on every frame it is open. */
  @Test
  void buildsNothingAgainForTheSameText() {
    card.write(List.of(title("Pause")));
    List<Label> before = lines();

    card.write(List.of(title("Pause")));

    assertEquals(before, lines());
  }

  @Test
  void letsThePointerReachWhatItCovers() {
    Node screen = new Node("screen");
    Panel row = new Panel(200f, 100f);
    row.setBackground(new QuadBackgroundComponent(ColorRGBA.DarkGray));
    row.setSize(row.getPreferredSize());
    row.setLocalTranslation(0f, 100f, 1f);
    screen.attachChild(row);
    card.write(List.of(title("Delete")));
    card.setLocalTranslation(50f, 80f, 10f);
    screen.attachChild(card);
    screen.updateLogicalState(0f);
    screen.updateGeometricState();

    Vector3f center = card.getWorldBound().getCenter();
    CollisionResults hits = new CollisionResults();
    screen.collideWith(new Ray(center.setZ(100f), Vector3f.UNIT_Z.negate()), hits);

    assertTrue(hits.size() > 0);
    for (CollisionResult hit : hits) {
      assertTrue(isUnder(row, hit.getGeometry()), hit.getGeometry().toString());
    }
  }

  private static boolean isUnder(Spatial parent, Spatial child) {
    for (Spatial at = child; at != null; at = at.getParent()) {
      if (at == parent) {
        return true;
      }
    }
    return false;
  }

  private List<Label> lines() {
    return card.descendantMatches(Label.class);
  }

  private static Line title(String text) {
    return new Line(text, UiKit.sora(12), FormStyles.TEXT_PRIMARY);
  }

  private static Line detail(String text) {
    return new Line(text, UiKit.ibmPlexMono(11), FormStyles.TEXT_SECONDARY);
  }
}
