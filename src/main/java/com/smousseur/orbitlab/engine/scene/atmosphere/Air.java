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
    AirTables tables = new AirTables(model);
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

  private float exposure(Vector3f eye, Vector3f towardsTheSun) {
    // Stretched along the pole as the shaders do, for the ground to be a sphere.
    Vector3f place = eye.mult(new Vector3f(1f, 1f + stretch, 1f));
    double radius = place.length();
    double sunHeight = Math.asin(Math.clamp(place.dot(towardsTheSun) / radius, -1.0, 1.0));
    return (float) AirExposure.seenFrom(radius - model.groundRadius(), Math.toDegrees(sunHeight));
  }

  private static Vector3f vector(AirModel.Rgb colour) {
    return new Vector3f((float) colour.red(), (float) colour.green(), (float) colour.blue());
  }

  private static Vector4f with(AirModel.Rgb colour, double last) {
    return new Vector4f(
        (float) colour.red(), (float) colour.green(), (float) colour.blue(), (float) last);
  }
}
