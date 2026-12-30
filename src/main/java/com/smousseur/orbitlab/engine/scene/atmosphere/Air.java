package com.smousseur.orbitlab.engine.scene.atmosphere;

import com.jme3.material.Material;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.texture.Texture2D;
import com.smousseur.orbitlab.engine.scene.GlobeShape;
import com.smousseur.orbitlab.engine.scene.body.Sunlight;
import java.util.Objects;

/**
 * A planet's air, ready to be drawn: what {@code MatDefs/Fx/Air.glsllib} is told of it, by the sky
 * and by the globe alike. One and the same for both, so that they meet at the horizon.
 */
public final class Air {

  /**
   * How many steps a ray takes through the air. Measured against 128 on views from the ground to
   * the whole globe, 16 are at most 12 levels out of 255 away, 0.8 on average; 8 are up to 39 away.
   */
  private static final int STEPS = 16;

  /** The parameter that gives a globe its air: WrapLighting draws none without it. */
  private static final String SUNLIGHT = "AirSunlight";

  private final AirModel model;
  private final AirTables tables;
  private final float stretch;
  private final float coverRadius;
  private final float sunBrightness;
  private final Texture2D sunlight;
  private final Texture2D bounced;

  /**
   * Gathers what an air is drawn from. Makes its textures: not on the render thread.
   *
   * @param model what the air does to light
   * @param globe the shape of the planet, in the units of the model
   * @param sunBrightness how bright the Sun lights the scene
   */
  public Air(AirModel model, GlobeShape globe, float sunBrightness) {
    this.model = Objects.requireNonNull(model, "model");
    this.stretch = (float) globe.stretch();
    this.coverRadius = (float) globe.coverRadius();
    this.sunBrightness = sunBrightness;
    this.tables = new AirTables(model);
    this.sunlight = tables.sunlightTexture();
    this.bounced = tables.bouncedTexture();
  }

  /**
   * Whether a material can draw an air: only the globes' and the sky's can.
   *
   * @param material the material
   * @return {@code true} when {@link #wear} can be called on it
   */
  public static boolean fits(Material material) {
    return material.getMaterialDef().getMaterialParam(SUNLIGHT) != null;
  }

  /**
   * Gives a material this air, or moves the one it has.
   *
   * @param material a material that {@link #fits}
   * @param centre the centre of the planet, in world space
   * @param light the light the planet is under
   * @param eye where it is seen from, in world space
   */
  public void wear(Material material, Vector3f centre, Sunlight light, Vector3f eye) {
    material.setVector3("AirCentre", centre);
    material.setFloat("AirExposure", exposure(eye.subtract(centre), light.direction()));
    if (material.getParam(SUNLIGHT) != null) {
      return;
    }
    material.setFloat("AirStretch", stretch);
    material.setVector3(
        "AirRadii",
        new Vector3f((float) model.groundRadius(), (float) model.topRadius(), coverRadius));
    material.setVector4("AirMolecules", with(model.molecules(), model.moleculesHeight()));
    material.setVector4(
        "AirHaze",
        new Vector4f(
            (float) model.hazeScattering(),
            (float) model.hazeExtinction(),
            (float) model.hazeHeight(),
            (float) model.hazeAsymmetry()));
    material.setVector3("AirOzone", vector(model.ozone()));
    material.setVector2(
        "AirOzoneLayer", new Vector2f((float) model.ozoneHeight(), (float) model.ozoneHalfWidth()));
    material.setVector3("AirNoonGain", vector(model.noonGain()));
    // A white ground lit by L is drawn at L, where physics has L / pi leaving it.
    material.setFloat("AirSunBrightness", (float) (Math.PI * sunBrightness));
    material.setInt("AirSteps", STEPS);
    material.setTexture("AirBounced", bounced);
    material.setTexture(SUNLIGHT, sunlight);
  }

  /**
   * The colour of the Sun where a craft is, against the white it has on the ground at noon: golden
   * then red as it comes down to the horizon, and less and less so with the height. What the ground
   * hides of the Sun is not in it: that is the shadow of the planet, which the craft has already.
   *
   * <p>Never bluer than it is green, unlike the light itself: with three colours for the whole
   * spectrum, the ozone takes far more green than blue from a ray that grazes it, and a satellite
   * would be pink for the few seconds of each of its sunrises.
   *
   * @param place where the craft is, from the centre of the planet, in the axes and the units of
   *     the near view
   * @param towardsTheSun unit vector toward the Sun
   * @return that colour, never brighter than white: the scene draws a craft in space as it would on
   *     the ground at noon
   */
  public Vector3f sunColour(Vector3f place, Vector3f towardsTheSun) {
    Vector3f stretched = stretched(place);
    double radius = stretched.length();
    double sunCosine = sunCosine(stretched, towardsTheSun);
    double top = model.topRadius();
    if (radius > top) {
      double closest = radius * Math.sqrt(1.0 - sunCosine * sunCosine);
      if (sunCosine >= 0.0 || closest >= top) {
        return new Vector3f(1f, 1f, 1f);
      }
      radius = top;
      sunCosine = -Math.sqrt(1.0 - closest * closest / (top * top));
    }
    double[] left = tables.leftByTheAir(radius, sunCosine);
    AirModel.Rgb gain = model.noonGain();
    double red = Math.min(1.0, left[0] * gain.red());
    double green = Math.min(red, left[1] * gain.green());
    double blue = Math.min(green, left[2] * gain.blue());
    return new Vector3f((float) red, (float) green, (float) blue);
  }

  private float exposure(Vector3f eye, Vector3f towardsTheSun) {
    Vector3f place = stretched(eye);
    double height = place.length() - model.groundRadius();
    double sunHeight = Math.toDegrees(Math.asin(sunCosine(place, towardsTheSun)));
    return (float) AirExposure.seenFrom(height, sunHeight);
  }

  /** A place as the shaders have it: stretched along the pole, for the ground to be a sphere. */
  private Vector3f stretched(Vector3f place) {
    return place.mult(new Vector3f(1f, 1f + stretch, 1f));
  }

  private static double sunCosine(Vector3f place, Vector3f towardsTheSun) {
    return Math.clamp((double) place.dot(towardsTheSun) / place.length(), -1.0, 1.0);
  }

  private static Vector3f vector(AirModel.Rgb colour) {
    return new Vector3f((float) colour.red(), (float) colour.green(), (float) colour.blue());
  }

  private static Vector4f with(AirModel.Rgb colour, double last) {
    return new Vector4f(
        (float) colour.red(), (float) colour.green(), (float) colour.blue(), (float) last);
  }
}
