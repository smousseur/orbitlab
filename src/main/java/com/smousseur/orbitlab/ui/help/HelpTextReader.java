package com.smousseur.orbitlab.ui.help;

import com.smousseur.orbitlab.app.HelpTopic;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeSet;

/**
 * Reads the file of the help texts, whose format is told at its top.
 *
 * <p>A properties file lets a slip through in silence: the second of two equal keys replaces the
 * first, and a key nobody asks for is ignored. Here either would take a gesture off the screen, so
 * both are refused, and every message names the key to look for.
 */
final class HelpTextReader {

  private static final String SEPARATOR = " | ";

  /** Refuses a key given twice, which {@link Properties} would keep the last value of. */
  private static final class UniqueKeys extends Properties {

    private static final long serialVersionUID = 1L;

    @Override
    public synchronized Object put(Object key, Object value) {
      if (containsKey(key)) {
        throw new IllegalArgumentException("Help text given twice: " + key);
      }
      return super.put(key, value);
    }
  }

  /** What has not been read yet: a text is taken out as it is read. */
  private final Properties left;

  private HelpTextReader(Properties left) {
    this.left = left;
  }

  /**
   * @param file the texts
   * @return the page of each topic that has one
   * @throws IOException if the file cannot be read
   * @throws IllegalArgumentException if a text is missing, given twice, misspelt or out of sequence
   */
  static Map<HelpTopic, HelpText> read(Reader file) throws IOException {
    Properties texts = new UniqueKeys();
    texts.load(file);
    return new HelpTextReader(texts).pages();
  }

  private Map<HelpTopic, HelpText> pages() {
    Map<HelpTopic, HelpText> pages = new EnumMap<>(HelpTopic.class);
    for (HelpTopic topic : HelpTopic.values()) {
      if (left.containsKey(topic + ".name")) {
        pages.put(topic, page(topic.name()));
      }
    }
    if (!left.isEmpty()) {
      throw new IllegalArgumentException(
          "Help texts of no page, or after a missing number: "
              + new TreeSet<>(left.stringPropertyNames()));
    }
    return pages;
  }

  private HelpText page(String page) {
    String name = take(page + ".name");
    String purpose = take(page + ".purpose");
    List<HelpText.Section> sections = new ArrayList<>();
    for (int number = 1; left.containsKey(page + "." + number); number++) {
      sections.add(section(page + "." + number));
    }
    return new HelpText(name, purpose, sections);
  }

  private HelpText.Section section(String key) {
    String heading = take(key);
    List<HelpText.Row> rows = new ArrayList<>();
    int number = 1;
    do {
      rows.add(row(key + "." + number));
      number++;
    } while (left.containsKey(key + "." + number));
    return new HelpText.Section(heading, rows);
  }

  private HelpText.Row row(String key) {
    String text = take(key);
    int separator = text.indexOf(SEPARATOR);
    if (separator < 0) {
      throw new IllegalArgumentException(
          "Help text without a gesture and an effect around \"" + SEPARATOR + "\": " + key);
    }
    return new HelpText.Row(
        text.substring(0, separator).strip(),
        text.substring(separator + SEPARATOR.length()).strip());
  }

  private String take(String key) {
    String text = left.getProperty(key, "").strip();
    if (text.isEmpty()) {
      throw new IllegalArgumentException("Missing help text: " + key);
    }
    left.remove(key);
    return text;
  }
}
