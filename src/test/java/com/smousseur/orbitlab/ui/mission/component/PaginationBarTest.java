package com.smousseur.orbitlab.ui.mission.component;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.scene.Spatial;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the two arrows show while the pages turn under the pointer. */
class PaginationBarTest {

  private static final int PAGES = 3;

  private static HeadlessInterface app;

  private Spatial previous;
  private Spatial next;
  private int page;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void openTheFirstOfThreePages() {
    PaginationBar bar = new PaginationBar(147f, 26f);
    bar.setOnPrev(() -> bar.refresh(--page, PAGES));
    bar.setOnNext(() -> bar.refresh(++page, PAGES));
    bar.refresh(page, PAGES);
    previous = SimulatedPointer.targets(bar.getNode()).getFirst();
    next = SimulatedPointer.targets(bar.getNode()).getLast();
  }

  @Test
  void offersTheArrowsThatLeadSomewhere() {
    assertEquals("icon-pager-prev-disabled", drawn(previous));
    assertEquals("icon-pager-next", drawn(next));
  }

  @Test
  void keepsAnArrowLitOnceItHasTurnedThePage() {
    SimulatedPointer.enter(next);
    assertEquals("icon-pager-next-hover", drawn(next));

    SimulatedPointer.click(next);

    assertEquals(1, page);
    assertEquals("icon-pager-next-hover", drawn(next));
  }

  @Test
  void putsTheArrowOutOnTheLastPage() {
    SimulatedPointer.enter(next);
    SimulatedPointer.click(next);
    SimulatedPointer.click(next);
    assertEquals("icon-pager-next-disabled", drawn(next));

    SimulatedPointer.click(next);

    assertEquals(PAGES - 1, page);
  }

  private static String drawn(Spatial arrow) {
    return HeadlessInterface.drawing(
        ((QuadBackgroundComponent) ((Panel) arrow).getBackground()).getTexture());
  }
}
