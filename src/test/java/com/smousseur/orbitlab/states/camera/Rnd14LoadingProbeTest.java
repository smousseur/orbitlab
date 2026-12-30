package com.smousseur.orbitlab.states.camera;

import com.jme3.app.SimpleApplication;
import com.jme3.asset.TextureKey;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ColorSpace;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.opengl.GL11;

/** Throwaway probe (RND-14): what the ground's textures cost to read and to upload. */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Rnd14LoadingProbeTest {

  @Test
  void theTextures() throws Exception {
    var done = new CompletableFuture<Void>();
    var probe =
        new SimpleApplication() {
          @Override
          public void handleError(String message, Throwable error) {
            done.completeExceptionally(new IllegalStateException(message, error));
            stop();
          }

          @Override
          public void simpleInitApp() {
            assetManager.registerLocator(
                System.getProperty("orbitlab.probe.textures"), FileLocator.class);
            System.out.printf(
                "CHARGE taille max %s, S3TC %s, RGTC %s, BPTC %s%n",
                renderer.getLimits().get(Limits.TextureSize),
                renderer.getCaps().contains(Caps.TextureCompressionS3TC),
                renderer.getCaps().contains(Caps.TextureCompressionRGTC),
                renderer.getCaps().contains(Caps.TextureCompressionBPTC));
            for (int round = 1; round <= 3; round++) {
              time(round, "models/planets/earth/textures/Material_002_diffuse.jpg", true);
              time(round, "sol16k.dds", true);
              time(round, "relief.dds", false);
              time(round, "nuages-eau.dds", false);
              time(round, "villes.dds", false);
            }
            done.complete(null);
            stop();
          }

          private void time(int round, String file, boolean colour) {
            assetManager.clearCache();
            long start = System.nanoTime();
            Texture texture = assetManager.loadTexture(new TextureKey(file, false));
            long read = System.nanoTime();
            Image image = texture.getImage();
            if (!colour) {
              image.setColorSpace(ColorSpace.Linear);
            }
            texture.setMinFilter(Texture.MinFilter.Trilinear);
            try {
              renderer.setTexture(0, texture);
            } catch (com.jme3.renderer.TextureUnitException refused) {
              throw new IllegalStateException(refused);
            }
            GL11.glFinish();
            long sent = System.nanoTime();
            long bytes = 0;
            for (var data : image.getData()) {
              bytes += data.capacity();
            }
            System.out.printf(
                Locale.ROOT,
                "CHARGE %d %-55s %s lecture %.0f ms, envoi %.0f ms, %.1f Mo cote processeur%n",
                round,
                file,
                image.getFormat(),
                (read - start) / 1e6,
                (sent - read) / 1e6,
                bytes / 1e6);
            image.dispose();
          }
        };
    var settings = new AppSettings(true);
    settings.setResolution(64, 64);
    settings.setGammaCorrection(true);
    probe.setSettings(settings);
    probe.setShowSettings(false);
    probe.start(JmeContext.Type.OffscreenSurface);
    done.get(90, TimeUnit.SECONDS);
  }
}
