package com.smousseur.orbitlab.ui.help;

import com.smousseur.orbitlab.app.HelpTopic;
import com.smousseur.orbitlab.core.OrbitlabException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** The texts of the help, written in {@value #RESOURCE}. */
public final class HelpTexts {

  private static final String RESOURCE = "/interface/help.properties";

  private static final Map<HelpTopic, HelpText> TEXTS = load();

  private HelpTexts() {}

  private static Map<HelpTopic, HelpText> load() {
    try (InputStream in = HelpTexts.class.getResourceAsStream(RESOURCE)) {
      if (in == null) {
        throw new OrbitlabException("No help text is embedded in this build (" + RESOURCE + ")");
      }
      return HelpTextReader.read(new InputStreamReader(in, StandardCharsets.UTF_8));
    } catch (IOException e) {
      throw new OrbitlabException("Cannot read the help texts: " + e.getMessage(), e);
    }
  }

  /**
   * @param topic what to explain
   * @return its text, or empty for a topic that has none yet, for which {@link #general} stands in
   */
  public static Optional<HelpText> of(HelpTopic topic) {
    return Optional.ofNullable(TEXTS.get(Objects.requireNonNull(topic, "topic")));
  }

  public static HelpText general() {
    return of(HelpTopic.GENERAL).orElseThrow();
  }
}
