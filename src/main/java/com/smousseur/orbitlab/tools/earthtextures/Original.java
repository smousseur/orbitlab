package com.smousseur.orbitlab.tools.earthtextures;

import com.smousseur.orbitlab.app.dataset.Sha256;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;

/**
 * The pictures of the NASA Earth Observatory the Earth's textures are made from. They stay out of
 * the repository: each carries where it comes from and the fingerprint of the file that was used.
 */
enum Original {
  /** Blue Marble Next Generation, August 2004, without painted relief: Reto Stöckli. */
  GROUND(
      "world.200408.3x21600x10800.jpg",
      "https://assets.science.nasa.gov/content/dam/science/esd/eo/images"
          + "/bmng/bmng-base/august/world.200408.3x21600x10800.jpg",
      "926be7253be90a1fd57071a33afbfe7a712a2dfe0d5b5b4602bc5dfbcfdc2c89"),

  /** Black Marble 2016: Joshua Stevens, Suomi NPP VIIRS data from Miguel Román, NASA GSFC. */
  CITIES(
      "BlackMarble_2016_3km_gray.jpg",
      "https://assets.science.nasa.gov/content/dam/science/esd/eo/images"
          + "/imagerecords/144000/144897/BlackMarble_2016_3km_gray.jpg",
      "3fbc8aae3529dc1ebfcf3aa9361bd3dfc11d19950a6af6d8ed2df61bd8b0134d"),

  /** Altitudes, 0 to 6400 m on 255 levels: Jesse Allen, GEBCO data from the BODC. */
  ELEVATION(
      "gebco_08_rev_elev_21600x10800.jpg",
      "https://assets.science.nasa.gov/content/dam/science/esd/eo/images"
          + "/bmng/topography/gebco_08_rev_elev_21600x10800.jpg",
      "aeecb1d0ae367f836e95f5fec8edcacf37df423f07f9ecaa1739debab8985b58"),

  /** Blue Marble clouds, 2002: Reto Stöckli. NASA no longer serves this size: an archived copy. */
  CLOUDS(
      "cloud_combined_8192.tif",
      "https://web.archive.org/web/20261018141030/https://eoimages.gsfc.nasa.gov/images"
          + "/imagerecords/57000/57747/cloud_combined_8192.tif",
      "d137775d8966ab8d443fd5126dc6e7ad72072bc1ed50555c5818d221735daf0f");

  private final String fileName;
  private final String address;
  private final String sha256;

  Original(String fileName, String address, String sha256) {
    this.fileName = fileName;
    this.address = address;
    this.sha256 = sha256;
  }

  /**
   * @param folder where the originals are
   * @return this one, once its content has been recognized
   * @throws IOException if it is not there, or is not the file the textures were designed on
   */
  Path verifiedIn(Path folder) throws IOException {
    Path file = folder.resolve(fileName);
    if (!Files.isRegularFile(file)) {
      throw new IOException("Missing " + file + ": download it from " + address);
    }
    MessageDigest digest = Sha256.newDigest();
    try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
      in.transferTo(OutputStream.nullOutputStream());
    }
    String found = Sha256.hex(digest);
    if (!sha256.equals(found)) {
      throw new IOException(
          file + " is not the expected file: SHA-256 " + found + " instead of " + sha256);
    }
    return file;
  }
}
