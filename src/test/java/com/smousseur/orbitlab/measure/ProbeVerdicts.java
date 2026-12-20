package com.smousseur.orbitlab.measure;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The questions a probe asks of the interface, with what it answers today and what it should.
 *
 * <p>An answer that is not the wanted one is <b>reported</b>, not failed: the probe is run before
 * the work as well as after it.
 */
final class ProbeVerdicts {

  /**
   * @param situation the name of the image that shows it
   * @param question what is asked
   * @param found what the interface answers
   * @param wanted what it should answer
   * @param lot the part of the work that is to bring it there
   */
  private record Verdict(
      String situation, String question, String found, String wanted, String lot) {

    boolean met() {
      return found.equals(wanted);
    }
  }

  private final List<Verdict> verdicts = new ArrayList<>();
  private final List<String> notes = new ArrayList<>();

  void ask(String situation, String question, String found, String wanted, String lot) {
    verdicts.add(new Verdict(situation, question, found, wanted, lot));
  }

  void ask(String situation, String question, boolean found, boolean wanted, String lot) {
    ask(situation, question, yesNo(found), yesNo(wanted), lot);
  }

  /** Writes down what a verdict was drawn from. */
  void note(String situation, String what) {
    notes.add(situation + ": " + what);
  }

  String report() {
    StringBuilder report = new StringBuilder();
    long met = verdicts.stream().filter(Verdict::met).count();
    report.append(
        String.format(Locale.ROOT, "%d of %d answers as wanted%n%n", met, verdicts.size()));
    for (Verdict verdict : verdicts) {
      report.append(
          String.format(
              Locale.ROOT,
              "%-4s %-30s %s %s (wanted: %s, %s)%n",
              verdict.met() ? "ok" : "GAP",
              verdict.situation(),
              verdict.question(),
              verdict.found(),
              verdict.wanted(),
              verdict.lot()));
    }
    report.append(System.lineSeparator());
    notes.forEach(note -> report.append(note).append(System.lineSeparator()));
    return report.toString();
  }

  private static String yesNo(boolean answer) {
    return answer ? "yes" : "no";
  }
}
