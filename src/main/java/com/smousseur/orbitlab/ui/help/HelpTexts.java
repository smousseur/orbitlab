package com.smousseur.orbitlab.ui.help;

import com.smousseur.orbitlab.app.HelpTopic;
import com.smousseur.orbitlab.core.OrbitlabException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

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
   * @return its text
   */
  public static HelpText of(HelpTopic topic) {
    return Objects.requireNonNull(TEXTS.get(topic), () -> "No help text for " + topic);
  }

  public static HelpText general() {
    return of(HelpTopic.GENERAL);
  }
}
