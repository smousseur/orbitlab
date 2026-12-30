package com.smousseur.orbitlab.states.camera;

import com.jme3.app.SimpleApplication;
import com.jme3.asset.TextureKey;
import com.jme3.renderer.Limits;
import com.jme3.renderer.TextureUnitException;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.Texture;
import com.jme3.util.BufferUtils;
import com.smousseur.orbitlab.engine.scene.earth.EarthTextures;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.opengl.GL11;

/**
 * Throwaway probe (RND-14): what the Earth's textures cost to read and to send to the graphics
 * card, the delivered ones against the one they replace.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Rnd14LoadingProbeTest {

  private static final int FREE_VIDEO_MEMORY = 0x9049;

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
            int maxSide = renderer.getLimits().get(Limits.TextureSize);
            System.out.println("CHARGE taille max " + maxSide);
            for (int round = 1; round <= 5; round++) {
              assetManager.clearCache();
              long start = System.nanoTime();
              Texture today =
                  assetManager.loadTexture(
                      new TextureKey(
                          "models/planets/earth/textures/Material_002_diffuse.jpg", false));
              send(round, "actuelle", start, List.of(today));
              start = System.nanoTime();
              send(round, "nouvelles 16K", start, all(maxSide));
              start = System.nanoTime();
              send(round, "nouvelles repli 8K", start, all(8192));
            }
            done.complete(null);
            stop();
          }

          private List<Texture> all(int maxSide) {
            try {
              EarthTextures read = EarthTextures.read(assetManager, maxSide);
              return List.of(read.ground(), read.cloudsAndWater(), read.relief(), read.cities());
            } catch (IOException damaged) {
              throw new IllegalStateException(damaged);
            }
          }

          private void send(int round, String what, long start, List<Texture> textures) {
            long read = System.nanoTime();
            int before = GL11.glGetInteger(FREE_VIDEO_MEMORY);
            long bytes = 0;
            for (Texture texture : textures) {
              texture.setMinFilter(Texture.MinFilter.Trilinear);
              bytes += texture.getImage().getData(0).capacity();
              try {
                renderer.setTexture(0, texture);
              } catch (TextureUnitException refused) {
                throw new IllegalStateException(refused);
              }
            }
            GL11.glFinish();
            long sent = System.nanoTime();
            System.out.printf(
                Locale.ROOT,
                "CHARGE %d %-20s lecture %.0f ms, envoi %.0f ms, %.1f Mo cote processeur,"
                    + " %.0f Mo sur la carte, erreur GL %d%n",
                round,
                what,
                (read - start) / 1e6,
                (sent - read) / 1e6,
                bytes / 1e6,
                (before - GL11.glGetInteger(FREE_VIDEO_MEMORY)) * 1024 / 1e6,
                GL11.glGetError());
            for (Texture texture : textures) {
              renderer.deleteImage(texture.getImage());
              BufferUtils.destroyDirectBuffer(texture.getImage().getData(0));
            }
            GL11.glFinish();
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
