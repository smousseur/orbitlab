package com.smousseur.orbitlab.engine.scene.body.lod;

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.bounding.BoundingVolume;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.scene.atmosphere.Air;
import com.smousseur.orbitlab.engine.scene.body.BodyRenderConfig;
import com.smousseur.orbitlab.engine.scene.body.ShellSpin;
import com.smousseur.orbitlab.engine.scene.body.Sunlight;
import com.smousseur.orbitlab.engine.scene.mesh.ModelNodes;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Manages the 3D model representation of a body (planet or spacecraft), including asynchronous
 * model loading, attachment to the scene graph, and visibility control. The model is loaded from a
 * GLTF asset and scaled according to the body's render configuration.
 */
public class Model3dView {
  private static final Logger logger = LogManager.getLogger(Model3dView.class);

  private final Node modelBucket;
  private final BodyRenderConfig config;
  private final Model3dAttacher model3dAttacher;
  private ShellSpin shellSpin;

  /**
   * The rings of the model being loaded, as {@link #isolateRing} found them. They may still wear
   * the loader's own material, so only the loading chain reads this.
   */
  private List<Geometry> isolatedRing = List.of();

  /**
   * The rings the render thread lights: empty until {@link #onModelLoaded} hands over a model in
   * its final materials. Volatile because the loading thread writes it.
   */
  private volatile List<Geometry> ringGeometries = List.of();

  private volatile float groundClearanceUnits;

  /** The light of the frame, null until an occulter is first pushed. */
  private Sunlight sunlight;

  /**
   * Creates a new 3D view for a body and attaches a model bucket node to the given anchor.
   *
   * @param anchor3d the parent anchor node in the scene graph
   * @param config the render configuration defining model path, radius, and scale
   */
  public Model3dView(Model3dAttacher model3dAttacher, Node anchor3d, BodyRenderConfig config) {
    this.model3dAttacher = model3dAttacher;
    this.modelBucket = new Node("ModelBucket-" + config.displayName());
    this.config = config;
    anchor3d.attachChild(modelBucket);
  }

  /**
   * Loads the body's 3D GLTF model from the asset manager, scaled to the body's physical radius in
   * render units. This method may be called from a background thread.
   *
   * @return the loaded and scaled spatial
   */
  public Spatial loadModel() {
    return loadModel(config.modelPath());
  }

  /**
   * Loads a specific GLTF model at this body's scale, for a live mesh swap (PHY-5 / L3): the
   * primary object's silhouette changes to a shorter stack as it sheds pieces. May be called from a
   * background thread.
   *
   * @param path the asset path to load, at {@code config.radiusMeters()}'s scale
   * @return the loaded and scaled spatial
   */
  public Spatial loadModel(String path) {
    logger.info("Loading model {} for {}", path, config.displayName());
    return AssetFactory.get().loadModel(path, 2 * drawnRadiusUnits());
  }

  /**
   * Loads a model at a given real-world size rather than at this body's radius, by normalizing the
   * mesh's own bounding box — for the primary shrinking to its payload, a third-party mesh with no
   * shared scale convention. May be called from a background thread.
   *
   * @param path the asset path to load
   * @param targetSizeMeters the size, in metres, the model's largest dimension should span
   * @return the loaded and scaled spatial
   */
  public Spatial loadModelNormalized(String path, double targetSizeMeters) {
    logger.info(
        "Loading payload model {} at {} m for {}", path, targetSizeMeters, config.displayName());
    float targetUnits = (float) (targetSizeMeters / RenderContext.PLANET_METERS_PER_UNIT);
    return AssetFactory.get().loadModelNormalized(path, targetUnits);
  }

  /**
   * Radius of this body's globe as it is actually drawn, in near-view units.
   *
   * <p><b>This is the model's scale, halved — the two must not be written twice.</b> {@link
   * #loadModel} sizes the asset by the diameter this returns, and {@link #setRingSunlight} hands
   * the same number to the shader as the radius of the sphere casting the ring's shadow. A shadow
   * band computed from any other radius would overhang or undercut the silhouette that casts it,
   * which is the one comparison the eye makes on this effect (`FX-5`).
   *
   * <p>Deliberately not {@code config.renderContext().unitsPerMeter()}: a planet's render config
   * carries the <em>solar</em> context, one unit to 10<sup>9</sup> m, while its model is drawn in
   * the near viewport at one unit to the kilometre. That expression is right where {@code
   * LodView.updateScreen} uses it, against the far camera, and wrong by a factor of a million here.
   */
  private float drawnRadiusUnits() {
    return (float) (config.radiusMeters() / RenderContext.PLANET_METERS_PER_UNIT);
  }

  /**
   * Callback invoked when the 3D model has been loaded, in its final materials. Enqueues attachment
   * of the model to the model bucket on the JME3 render thread, and lets {@link #setRingSunlight}
   * reach its rings from here on.
   *
   * @param model3d the loaded 3D model spatial
   */
  public void onModelLoaded(Spatial model3d) {
    logger.info("Loaded model for {}", config.displayName());
    groundClearanceUnits = groundClearanceUnits(model3d);
    ringGeometries = isolatedRing;
    model3dAttacher.attach(modelBucket, model3d);
  }

  /**
   * How far the current model reaches below its axis once lying on the ground, in metres — the lift
   * that rests a landed piece on the surface instead of half-burying it. Zero until a model has
   * loaded; follows a mesh swap.
   *
   * @return the ground clearance, in metres
   */
  public double groundClearanceMeters() {
    return groundClearanceUnits * RenderContext.PLANET_METERS_PER_UNIT;
  }

  /**
   * The extent of a loaded model on its own {@code +Z}, scale included: the side {@code
   * SpacecraftPresenter} turns to the ground when the roll reference is the local vertical (its
   * forward correction maps model {@code +Y} to the nose and model {@code +Z} to down). Safe on the
   * loading thread: the model is detached.
   *
   * @param model the loaded model, not yet attached
   * @return the clearance, in render units
   */
  static float groundClearanceUnits(Spatial model) {
    model.updateGeometricState();
    BoundingVolume bound = model.getWorldBound();
    if (bound instanceof BoundingBox box) {
      return box.getCenter().z + box.getZExtent();
    }
    if (bound instanceof BoundingSphere sphere) {
      return sphere.getCenter().z + sphere.getRadius();
    }
    return 0f;
  }

  /**
   * Splices a pivot above the named shell of a freshly loaded model so it can be turned
   * independently of the model as a whole — Venus's cloud deck, which laps its ground every four
   * days.
   *
   * <p>Call from the loading thread, before {@link #onModelLoaded}: the axis conversion inside
   * needs the model to still be its own root. A model that carries no such shell is left alone and
   * {@link #setShellSpin} stays a no-op.
   *
   * @param model the loaded model, not yet attached
   * @param nodeNamePrefix prefix of the shell node's name in the asset
   * @param axisInModelAxes the spin axis in the model's own axes
   */
  public void isolateShell(Spatial model, String nodeNamePrefix, Vector3f axisInModelAxes) {
    shellSpin = ShellSpin.isolate(model, nodeNamePrefix, axisInModelAxes).orElse(null);
  }

  /**
   * Remembers the geometries of a freshly loaded model's ring system, so the planet's own shadow
   * can be cast on them and on nothing else (`FX-5`).
   *
   * <p>Call from the loading thread, before {@link #onModelLoaded}, alongside {@link
   * #isolateShell}. What is kept is the geometries and not their materials: {@code
   * AssetFactory.applyLambert} runs later in the same chain and replaces every material in the
   * model, so a material captured here would be silently orphaned.
   *
   * <p><b>The rings are not lit from here, but from {@link #onModelLoaded}.</b> The render thread
   * calls {@link #setRingSunlight} on every frame, those of the load included, and the material a
   * ring wears before that replacement declares none of the occulter's parameters: a write to it
   * throws on the render thread and stops the application.
   *
   * <p>A model that carries no such node is left alone and {@link #setRingSunlight} stays a no-op.
   *
   * @param model the loaded model, not yet attached
   * @param nodeNamePrefix prefix of the ring node's name in the asset
   */
  public void isolateRing(Spatial model, String nodeNamePrefix) {
    isolatedRing =
        ModelNodes.firstNamed(model, nodeNamePrefix)
            .map(ModelNodes::geometriesUnder)
            .orElseGet(List::of);
  }

  /**
   * Turns this model's independently spinning shell, if it has one.
   *
   * @param angleRad the angle in radians about the axis it was isolated on
   */
  public void setShellSpin(float angleRad) {
    if (shellSpin != null) {
      shellSpin.setAngle(angleRad);
    }
  }

  /**
   * Casts this body's own globe as the occulter of its ring system, for the frame the given Sun
   * direction describes. A model with no ring does nothing, nor does one still loading.
   *
   * <p><b>The caller supplies only what it alone knows.</b> Where the Sun is takes an ephemeris;
   * the other two uniforms do not leave this object. The occulter is the model bucket's own world
   * translation, which is what {@code vPosWorld} is measured against, so the pair is exact without
   * assuming the body's anchor sits on the origin. Its radius is {@link #drawnRadiusUnits()}, the
   * globe as drawn.
   *
   * @param sunDirectionWorld unit vector toward the Sun, in this body's world space
   * @param sunApparentRadiusRadians the Sun's angular radius as seen from this body, in radians
   */
  public void setRingSunlight(Vector3f sunDirectionWorld, float sunApparentRadiusRadians) {
    if (ringGeometries.isEmpty()) {
      return;
    }
    Vector3f globeCentreWorld = modelBucket.getWorldTranslation();
    float globeRadiusWorld = drawnRadiusUnits();
    for (Geometry ring : ringGeometries) {
      Material material = ring.getMaterial();
      material.setVector3("OccluderPosition", globeCentreWorld);
      material.setFloat("OccluderRadius", globeRadiusWorld);
      material.setVector3("SunDirection", sunDirectionWorld);
      material.setFloat("SunApparentRadius", sunApparentRadiusRadians);
    }
  }

  /**
   * Sets the visibility of the 3D model.
   *
   * @param visible {@code true} to show the model, {@code false} to hide it
   */
  public void setVisible(boolean visible) {
    modelBucket.setCullHint(visible ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
  }

  /**
   * Whether the model is drawn this frame: what {@link #setVisible} was last told, by the LOD
   * switch or by an owner hiding the whole body. Anything drawn beside the model rather than in its
   * bucket reads this to show and hide with it.
   *
   * @return {@code false} once hidden, {@code true} otherwise
   */
  public boolean isVisible() {
    return modelBucket.getLocalCullHint() != Spatial.CullHint.Always;
  }

  /**
   * Returns the model bucket node that holds the loaded 3D model.
   *
   * @return the model bucket node
   */
  public Node getModelBucket() {
    return modelBucket;
  }

  /**
   * Pushes the current occulter onto every material that tests for it, for the per-fragment eclipse
   * test in {@code Eclipse.glsllib}. Walks the bucket every call rather than caching materials: the
   * bucket is empty until the async load completes, so the walk is a no-op until then, and is
   * otherwise a handful of geometries per body.
   *
   * <p><b>Ring geometries are skipped.</b> They carry their own occulter — their planet, pushed by
   * {@link #setRingSunlight} — and there is one set of occulter uniforms per material. No body in
   * this application is both eclipsed and ringed today, so nothing currently collides; the guard is
   * what keeps the two mechanisms from silently overwriting each other the day one does.
   *
   * <p><b>The occulter comes relative to this body and is pushed in the scene's world space</b>,
   * where the shader has its fragments. The two are the same only while the body sits on the
   * origin. Followed from a spacecraft, the Earth's globe stands a whole Earth radius away from it:
   * left as it came, the Moon's shadow would fall as far from its place on the ground.
   *
   * @param occluderPositionWorld the occulting body's centre, relative to this body's own anchor
   * @param occluderRadiusWorld the occulting body's radius, in world units
   * @param sunDirectionWorld unit vector toward the Sun, in this body's world space
   * @param sunApparentRadiusRadians the Sun's angular radius as seen from this body, in radians
   */
  public void setOccluder(
      Vector3f occluderPositionWorld,
      float occluderRadiusWorld,
      Vector3f sunDirectionWorld,
      float sunApparentRadiusRadians) {
    sunlight =
        new Sunlight(
            occluderPositionWorld.add(modelBucket.getWorldTranslation()),
            occluderRadiusWorld,
            sunDirectionWorld,
            sunApparentRadiusRadians);
    modelBucket.depthFirstTraversal(
        new SceneGraphVisitorAdapter() {
          @Override
          public void visit(Geometry geom) {
            if (!ringGeometries.contains(geom) && Sunlight.fits(geom.getMaterial())) {
              sunlight.shineOn(geom.getMaterial());
            }
          }
        });
  }

  /**
   * Gives every geometry the colour of the Sun where this body is. Walks the bucket every call, as
   * {@link #setOccluder} does.
   *
   * @param colour that colour, 1 for white
   */
  public void setSunColour(Vector3f colour) {
    modelBucket.depthFirstTraversal(
        new SceneGraphVisitorAdapter() {
          @Override
          public void visit(Geometry geom) {
            geom.getMaterial().setVector3("SunColour", colour);
          }
        });
  }

  /**
   * The light this body is under.
   *
   * @return what {@link #setOccluder} last gave it, or empty before that
   */
  public Optional<Sunlight> sunlight() {
    return Optional.ofNullable(sunlight);
  }

  /**
   * Draws this body's globe through its air. Walks the bucket every call, as {@link #setOccluder}
   * does: the globe arrives when it is loaded.
   *
   * @param air the air
   * @param eye where the globe is seen from, in world space
   * @return the light the globe is drawn under, or empty while there is no globe or no light yet
   */
  public Optional<Sunlight> wearAir(Air air, Vector3f eye) {
    if (sunlight == null) {
      return Optional.empty();
    }
    Vector3f centre = modelBucket.getWorldTranslation();
    AtomicBoolean worn = new AtomicBoolean();
    modelBucket.depthFirstTraversal(
        new SceneGraphVisitorAdapter() {
          @Override
          public void visit(Geometry geom) {
            if (Air.fits(geom.getMaterial())) {
              air.wear(geom.getMaterial(), centre, sunlight, eye);
              worn.set(true);
            }
          }
        });
    return worn.get() ? Optional.of(sunlight) : Optional.empty();
  }
}
