package com.smousseur.orbitlab.engine.scene.hover;

import com.smousseur.orbitlab.engine.HoverConfig;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The hover fade of every subject on screen, one each, all moved together toward the one target of
 * the hover.
 *
 * <p>Holding the same target while the camera turns or flies is all it takes to freeze them: what
 * was lit runs on to fully lit, and nothing else lights up. A subject that is no longer there — a
 * mission deleted, a piece gone with a recomputation — is forgotten, and starts from rest if it
 * comes back.
 */
public final class HoverFades {

  private final HoverConfig config;
  private final Map<HoverSubject, HoverFade> fades = new HashMap<>();

  /**
   * @param config the hover configuration, for the pace of the fades
   */
  public HoverFades(HoverConfig config) {
    this.config = Objects.requireNonNull(config, "config");
  }

  /**
   * Moves every fade one frame.
   *
   * @param present the subjects there are this frame; any other is forgotten
   * @param lit the one the hover designates, or {@code null} when it designates none
   * @param tpf the frame time, in seconds
   */
  public void advance(Set<HoverSubject> present, HoverSubject lit, float tpf) {
    for (HoverSubject subject : present) {
      fades.computeIfAbsent(subject, key -> HoverFade.of(config)).advance(subject.equals(lit), tpf);
    }
    if (fades.size() > present.size()) {
      fades.keySet().retainAll(present);
    }
  }

  /**
   * @param subject a subject
   * @return its hover intensity, in {@code [0,1]}; 0 when it was not there last frame
   */
  public float intensity(HoverSubject subject) {
    HoverFade fade = fades.get(subject);
    return fade == null ? 0f : fade.intensity();
  }

  /**
   * @return the highest hover intensity among all the subjects, in {@code [0,1]}
   */
  public float strongest() {
    float strongest = 0f;
    for (HoverFade fade : fades.values()) {
      strongest = Math.max(strongest, fade.intensity());
    }
    return strongest;
  }
}
