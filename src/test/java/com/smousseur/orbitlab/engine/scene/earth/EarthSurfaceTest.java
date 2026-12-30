package com.smousseur.orbitlab.engine.scene.earth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.StreamAssetInfo;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.Vector2f;
import com.jme3.renderer.Caps;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.texture.Texture;
import com.jme3.util.BufferUtils;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The Earth has its surface, or keeps the one it came with, and the log says which and why. */
class EarthSurfaceTest {

  private static final Set<Caps> READS_THE_TEXTURES =
      EnumSet.of(Caps.TextureCompressionS3TC, Caps.TextureCompressionRGTC);
  private static final EarthSurface.Card LARGE = new EarthSurface.Card(READS_THE_TEXTURES, 32_768);
  private static final float BRIGHTNESS = 1.2f;

  private final CapturedLog log = new CapturedLog();
  private final Node earth = new Node("earth");
  private final Geometry globe = new Geometry("globe", new Mesh());
  private Material standIn;

  @BeforeEach
  void bringTheEarthAsItsModelComes() {
    log.start();
    surfaceLogger().addAppender(log);
    standIn = new Material(new DesktopAssetManager(true), "MatDefs/Light/WrapLighting.j3md");
    globe.setMaterial(standIn);
    earth.attachChild(globe);
  }

  @AfterEach
  void letGoOfTheLogAndOfTheTextures() {
    surfaceLogger().removeAppender(log);
    log.stop();
    for (String map : List.of("GroundMap", "CloudsAndWaterMap", "ReliefMap", "CitiesMap")) {
      if (globe.getMaterial().getParamValue(map) instanceof Texture texture) {
        BufferUtils.destroyDirectBuffer(texture.getImage().getData(0));
      }
    }
  }

  private static Logger surfaceLogger() {
    return (Logger) LogManager.getLogger(EarthSurface.class);
  }

  @Test
  void theGlobeIsDrawnFromItsFourTextures() {
    assertTrue(EarthSurface.dress(earth, new DesktopAssetManager(true), LARGE, BRIGHTNESS));

    Material surface = globe.getMaterial();
    assertEquals(EarthTextures.DIRECTORY + EarthTextures.GROUND, nameOf(surface, "GroundMap"));
    assertEquals(
        EarthTextures.DIRECTORY + EarthTextures.CLOUDS_AND_WATER,
        nameOf(surface, "CloudsAndWaterMap"));
    assertEquals(EarthTextures.DIRECTORY + EarthTextures.RELIEF, nameOf(surface, "ReliefMap"));
    assertEquals(EarthTextures.DIRECTORY + EarthTextures.CITIES, nameOf(surface, "CitiesMap"));
    assertEquals(EarthTextures.GROUND_WIDTH, widthOfTheGround());
    assertEquals(BRIGHTNESS, surface.<Float>getParamValue("SunBrightness"));
    assertTrue(log.events.isEmpty());
  }

  /** Every other setting has its value in the material: a missing one would be drawn as zero. */
  @Test
  void theMaterialLacksNoSetting() {
    EarthSurface.dress(earth, new DesktopAssetManager(true), LARGE, BRIGHTNESS);

    Material surface = globe.getMaterial();
    for (MatParam setting : surface.getMaterialDef().getMaterialParams()) {
      if (!setting.getName().startsWith("Air")) {
        assertNotNull(surface.getParam(setting.getName()), setting.getName());
      }
    }
  }

  /** What the shader reads and the material does not know stays at zero, without a word. */
  @ParameterizedTest
  @ValueSource(
      strings = {
        "MatDefs/Light/EarthSurface.frag",
        "MatDefs/Light/Eclipse.glsllib",
        "MatDefs/Fx/Air.glsllib"
      })
  void theMaterialKnowsAllTheShaderReads(String source) throws IOException {
    var surface = new Material(new DesktopAssetManager(true), "MatDefs/Light/EarthSurface.j3md");
    Matcher read = Pattern.compile("uniform \\w+ m_(\\w+);").matcher(textOf(source));

    assertTrue(read.find(), "reads no setting");
    do {
      assertNotNull(surface.getMaterialDef().getMaterialParam(read.group(1)), read.group(1));
    } while (read.find());
  }

  private static String textOf(String source) throws IOException {
    try (InputStream in = EarthSurface.class.getResourceAsStream("/" + source)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  @Test
  void theEarthFadesIntoItsNightAsTheOtherGlobesDo() {
    var surface = new Material(new DesktopAssetManager(true), "MatDefs/Light/EarthSurface.j3md");

    assertEquals(
        standIn.<Float>getParamValue("FallOffFactor"),
        surface.<Float>getParamValue("FallOffFactor"));
  }

  /** All off before the Sun is well up, all on only once it has set, and never the other way. */
  @Test
  void theCitiesLightUpWhileTheSunSets() {
    var surface = new Material(new DesktopAssetManager(true), "MatDefs/Light/EarthSurface.j3md");

    Vector2f dusk = surface.getParamValue("CityDusk");
    assertTrue(dusk.x < 0f, "all on at " + dusk.x);
    assertTrue(dusk.y > 0f && dusk.y < surface.<Float>getParamValue("FallOffFactor"), "" + dusk.y);
  }

  /** Read otherwise than they were written, the slopes would tilt the sea as well. */
  @Test
  void theSlopesAreReadAsTheyWereWritten() {
    EarthSurface.dress(earth, new DesktopAssetManager(true), LARGE, BRIGHTNESS);

    Material surface = globe.getMaterial();
    assertEquals(EarthTextures.SLOPE_RANGE, surface.<Float>getParamValue("SlopeRange"));
    assertEquals(EarthTextures.FLAT / 255f, surface.<Float>getParamValue("SlopeFlat"));
  }

  /** Exaggerated as they are, the mountains would shine well into the night. */
  @Test
  void noMountainCatchesASunThatHasLongSet() {
    var surface = new Material(new DesktopAssetManager(true), "MatDefs/Light/EarthSurface.j3md");

    Vector2f dusk = surface.getParamValue("ReliefDusk");
    assertTrue(dusk.x < dusk.y, dusk::toString);
    assertTrue(dusk.x > surface.<Vector2f>getParamValue("CityDusk").x, dusk::toString);
  }

  /** At 0 the sea would divide by zero, and from 1 on it would mirror nothing in particular. */
  @Test
  void theSeaIsARoughMirror() {
    var surface = new Material(new DesktopAssetManager(true), "MatDefs/Light/EarthSurface.j3md");

    float width = surface.getParamValue("GlintWidth");
    assertTrue(width > 0f && width < 1f, () -> "" + width);
  }

  @Test
  void aCardThatRefusesTheGroundDrawsItCoarser() {
    EarthSurface.Card small = new EarthSurface.Card(READS_THE_TEXTURES, 8_192);

    assertTrue(EarthSurface.dress(earth, new DesktopAssetManager(true), small, BRIGHTNESS));

    assertEquals(8_192, widthOfTheGround());
    assertEquals(Level.INFO, log.onlyEvent().getLevel());
  }

  @ParameterizedTest
  @EnumSource(
      value = Caps.class,
      names = {"TextureCompressionS3TC", "TextureCompressionRGTC"})
  void aCardThatCannotReadTheTexturesDrawsTheStandIn(Caps onlyOneOfThem) {
    EarthSurface.Card card = new EarthSurface.Card(EnumSet.of(onlyOneOfThem), 32_768);

    assertFalse(EarthSurface.dress(earth, new DesktopAssetManager(true), card, BRIGHTNESS));

    assertSame(standIn, globe.getMaterial());
    assertEquals(Level.WARN, log.onlyEvent().getLevel());
  }

  @Test
  void aMissingTextureLeavesTheStandInAndIsNamed() {
    assertFalse(
        EarthSurface.dress(earth, new Spoiled(EarthTextures.GROUND, null), LARGE, BRIGHTNESS));

    assertSame(standIn, globe.getMaterial());
    assertEquals(Level.WARN, log.onlyEvent().getLevel());
    Throwable cause = log.onlyEvent().getThrown();
    assertInstanceOf(FileNotFoundException.class, cause);
    assertTrue(cause.getMessage().contains(EarthTextures.GROUND), cause::getMessage);
  }

  /** The last one read: the three before it are whole, and are not drawn without it. */
  @Test
  void aDamagedTextureLeavesTheStandInAndIsNamed() {
    assertFalse(
        EarthSurface.dress(
            earth, new Spoiled(EarthTextures.CITIES, new byte[] {1, 2, 3, 4}), LARGE, BRIGHTNESS));

    assertSame(standIn, globe.getMaterial());
    assertEquals(Level.WARN, log.onlyEvent().getLevel());
    Throwable cause = log.onlyEvent().getThrown();
    assertInstanceOf(IOException.class, cause);
    assertTrue(cause.getMessage().contains(EarthTextures.CITIES), cause::getMessage);
  }

  private int widthOfTheGround() {
    return globe.getMaterial().<Texture>getParamValue("GroundMap").getImage().getWidth();
  }

  private static String nameOf(Material material, String map) {
    return material.<Texture>getParamValue(map).getName();
  }

  /** The application's assets, but for one file. */
  private static final class Spoiled extends DesktopAssetManager {

    private final String file;
    private final byte[] content;

    /**
     * @param content what the file holds, or {@code null} for a file that is not there
     */
    private Spoiled(String file, byte[] content) {
      super(true);
      this.file = file;
      this.content = content;
    }

    @Override
    public AssetInfo locateAsset(AssetKey<?> key) {
      if (!key.getName().endsWith(file)) {
        return super.locateAsset(key);
      }
      return content == null
          ? null
          : new StreamAssetInfo(this, key, new ByteArrayInputStream(content));
    }
  }

  private static final class CapturedLog extends AbstractAppender {

    private final List<LogEvent> events = new ArrayList<>();

    private CapturedLog() {
      super("earth-surface-capture", null, null, true, Property.EMPTY_ARRAY);
    }

    @Override
    public void append(LogEvent event) {
      events.add(event.toImmutable());
    }

    private LogEvent onlyEvent() {
      assertEquals(1, events.size());
      return events.getFirst();
    }
  }
}
