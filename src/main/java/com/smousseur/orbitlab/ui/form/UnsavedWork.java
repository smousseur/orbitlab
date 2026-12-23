package com.smousseur.orbitlab.ui.form;

import com.smousseur.orbitlab.ui.component.TextFit;
import java.util.List;
import java.util.Objects;
import java.util.function.ToDoubleFunction;

/**
 * What would be lost by leaving the missions of the session, and how it is said.
 *
 * <p>Nothing limits the names the user gives, so they are what gives way when a line is too long:
 * the question and the count of the computations are always whole.
 *
 * @param workspace the open workspace, or {@code null} when none is
 * @param opening the workspace about to be opened, or {@code null} when it is the application that
 *     closes
 * @param missions the names of the missions a save would change
 * @param computations how many computations would stop
 */
public record UnsavedWork(
    String workspace, String opening, List<String> missions, int computations) {

  public UnsavedWork {
    missions = List.copyOf(Objects.requireNonNull(missions, "missions"));
  }

  /**
   * @return whether the missions can be left without a word
   */
  public boolean isNone() {
    return missions.isEmpty() && computations == 0;
  }

  /**
   * @param room the width available, in pixels
   * @param width the width a text takes, in pixels
   * @return what is asked, on one line
   */
  String question(float room, ToDoubleFunction<String> width) {
    if (opening == null) {
      return workspace == null
          ? "Save your missions before quitting?"
          : TextFit.around("Save \"", workspace, "\" before quitting?", room, width);
    }
    return TextFit.around(
        "Save " + left(room, width) + " before opening \"", opening, "\"?", room, width);
  }

  /** The workspace left, cut only as far as the name of the other one needs its share. */
  private String left(float room, ToDoubleFunction<String> width) {
    if (workspace == null) {
      return "your missions";
    }
    double names = room - width.applyAsDouble("Save \"\" before opening \"\"?");
    double leftByTheOther = names - width.applyAsDouble(opening);
    return '"'
        + TextFit.line(workspace, (float) Math.max(names / 2.0, leftByTheOther), width)
        + '"';
  }

  /**
   * @param room the width available, in pixels
   * @param width the width a text takes, in pixels
   * @return what would be lost, on one line
   */
  String detail(float room, ToDoubleFunction<String> width) {
    if (missions.isEmpty()) {
      return stopping();
    }
    return TextFit.around(
        "Not saved: ",
        String.join(", ", missions),
        computations == 0 ? "" : " - " + stopping(),
        room,
        width);
  }

  private String stopping() {
    return computations + (computations == 1 ? " computation" : " computations") + " will stop";
  }
}
