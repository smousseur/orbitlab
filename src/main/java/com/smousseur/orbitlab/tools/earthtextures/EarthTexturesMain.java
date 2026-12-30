package com.smousseur.orbitlab.tools.earthtextures;

import com.smousseur.orbitlab.engine.scene.earth.EarthTextures;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Makes the textures of the Earth from the pictures NASA publishes.
 *
 * <p>Run through the Gradle task, with the folder the four originals were downloaded to:
 *
 * <pre>
 *   ./gradlew earthTextures -PearthOriginals=&lt;folder&gt;
 * </pre>
 *
 * <p>It names the address of an original that is missing, and refuses one that is not the file the
 * textures were designed on. The same originals always give the same files.
 */
public final class EarthTexturesMain {

  private static final Logger LOGGER = LogManager.getLogger(EarthTexturesMain.class);

  /** The finest ground a texture can hold on nearly every graphics card. */
  private static final int GROUND_WIDTH = 16384;

  private static final int LAYER_WIDTH = 8192;
  private static final int FALLBACK_WIDTH = 2048;
  private static final float FALLBACK_QUALITY = 0.88f;

  /** Ground and clouds in one small picture, for a card that refuses the textures. */
  static final String FALLBACK = "fallback.jpg";

  private EarthTexturesMain() {}

  /**
   * Entry point.
   *
   * @param args {@code <originalsDir> <outputDir>}
   * @throws IOException if an original is missing or not the expected one, or if writing fails
   */
  public static void main(String[] args) throws IOException {
    if (args.length != 2) {
      throw new IllegalArgumentException(
          "Usage: EarthTexturesMain <originalsDir> <outputDir> (run ./gradlew earthTextures"
              + " -PearthOriginals=<folder>)");
    }
    Path folder = Path.of(args[0]);
    Path output = Path.of(args[1]);
    Map<Original, Path> originals = new EnumMap<>(Original.class);
    for (Original original : Original.values()) {
      originals.put(original, original.verifiedIn(folder));
    }
    Files.createDirectories(output);

    Raster elevation = Raster.readNorthFirst(originals.get(Original.ELEVATION), 1);
    Raster fine = Raster.readNorthFirst(originals.get(Original.GROUND), 3);
    Raster fineWater = SurfaceRecipe.water(fine, elevation);
    SurfaceRecipe.paint(fine, fineWater);
    LOGGER.info("Ground painted at {}x{}", fine.width(), fine.height());

    Raster water = layer(fineWater);
    Raster clouds =
        layer(SurfaceRecipe.clouds(Raster.readNorthFirst(originals.get(Original.CLOUDS), 1)));
    write(output, EarthTextures.CLOUDS_AND_WATER, SurfaceRecipe.paired(clouds, water));
    write(output, EarthTextures.RELIEF, SurfaceRecipe.slopes(elevation, water));
    write(
        output,
        EarthTextures.CITIES,
        layer(Raster.readNorthFirst(originals.get(Original.CITIES), 1)));

    Raster ground = Resampling.SHARP.reduce(fine, GROUND_WIDTH, GROUND_WIDTH / 2);
    write(output, EarthTextures.GROUND, ground);
    Path fallback = output.resolve(FALLBACK);
    writeJpeg(
        SurfaceRecipe.cloudsOver(
            Resampling.MEAN.reduce(ground, FALLBACK_WIDTH, FALLBACK_WIDTH / 2),
            Resampling.MEAN.reduce(clouds, FALLBACK_WIDTH, FALLBACK_WIDTH / 2)),
        fallback);
    LOGGER.info("{}: {} bytes", FALLBACK, Files.size(fallback));
  }

  private static Raster layer(Raster map) {
    return Resampling.MEAN.reduce(map, LAYER_WIDTH, LAYER_WIDTH / 2);
  }

  private static void write(Path output, String name, Raster map) throws IOException {
    Path file = output.resolve(name);
    List<Raster> levels = DdsPicture.levels(map);
    DdsPicture.write(levels, file);
    LOGGER.info(
        "{}: {}x{}, {} levels, {} bytes",
        name,
        map.width(),
        map.height(),
        levels.size(),
        Files.size(file));
  }

  private static void writeJpeg(Raster picture, Path file) throws IOException {
    BufferedImage image =
        new BufferedImage(picture.width(), picture.height(), BufferedImage.TYPE_3BYTE_BGR);
    byte[] pixels = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
    for (int i = 0; i < pixels.length; i += 3) {
      pixels[i] = picture.data()[i + 2];
      pixels[i + 1] = picture.data()[i + 1];
      pixels[i + 2] = picture.data()[i];
    }
    ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
    Files.deleteIfExists(file);
    try (ImageOutputStream out = ImageIO.createImageOutputStream(file.toFile())) {
      ImageWriteParam quality = writer.getDefaultWriteParam();
      quality.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      quality.setCompressionQuality(FALLBACK_QUALITY);
      writer.setOutput(out);
      writer.write(null, new IIOImage(image, null, null), quality);
    } finally {
      writer.dispose();
    }
  }
}
