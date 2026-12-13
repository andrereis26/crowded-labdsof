package com.crowded.core.ticket.infrastructure.config;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Optional;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * Turns the bytes of a ticket picture (PNG or JPEG) into an image small enough to work on: a
 * picture over {@link #MAX_PIXELS} is refused from its header, a large one is decoded at a lower
 * resolution, and a phone photo is turned upright as its EXIF orientation says.
 */
final class TicketPictures {

  /** The most pixels a picture may have: a small file can declare a huge picture. */
  static final long MAX_PIXELS = 16_000_000;

  /** The most pixels kept once decoded, which bounds the memory of each picture. */
  static final long DECODED_PIXELS = 6_000_000;

  private static final int EXIF_ORIENTATION = 0x0112;

  private TicketPictures() {}

  /**
   * The picture, decoded at most at {@link #DECODED_PIXELS} pixels and turned upright, or empty
   * when it is damaged or has more than {@link #MAX_PIXELS} pixels.
   */
  static Optional<BufferedImage> decode(byte[] file) {
    try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(file))) {
      Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
      if (!readers.hasNext()) {
        return Optional.empty();
      }
      ImageReader reader = readers.next();
      try {
        reader.setInput(input);
        // The size comes from the header, before any pixel is decoded.
        long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
        if (pixels > MAX_PIXELS) {
          return Optional.empty();
        }
        ImageReadParam param = reader.getDefaultReadParam();
        int step = (int) Math.ceil(Math.sqrt((double) pixels / DECODED_PIXELS));
        if (step > 1) {
          param.setSourceSubsampling(step, step, 0, 0);
        }
        return Optional.ofNullable(reader.read(0, param))
            .map(image -> upright(image, orientation(file)));
      } finally {
        reader.dispose();
      }
    } catch (IOException | RuntimeException e) {
      // Damaged, truncated or of a kind the JDK cannot decode.
      return Optional.empty();
    }
  }

  /** {@code image} shrunk so that its longest side has at most {@code maxSide} pixels. */
  static BufferedImage fitted(BufferedImage image, int maxSide) {
    int longest = Math.max(image.getWidth(), image.getHeight());
    return longest <= maxSide ? image : scaled(image, (double) maxSide / longest);
  }

  /** {@code image} drawn at {@code scale} times its size. */
  static BufferedImage scaled(BufferedImage image, double scale) {
    int width = Math.max(1, (int) (image.getWidth() * scale));
    int height = Math.max(1, (int) (image.getHeight() * scale));
    BufferedImage small = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = small.createGraphics();
    g.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.drawImage(image, 0, 0, width, height, null);
    g.dispose();
    return small;
  }

  /** {@code image} as a PNG file. */
  static byte[] png(BufferedImage image) throws IOException {
    try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      ImageIO.write(image, "png", out);
      return out.toByteArray();
    }
  }

  /**
   * The EXIF orientation of a JPEG (1 to 8), or 1 when it has none: phones store a photo as the
   * sensor saw it and say in this tag how to turn it.
   */
  static int orientation(byte[] file) {
    if (file.length < 4 || (file[0] & 0xFF) != 0xFF || (file[1] & 0xFF) != 0xD8) {
      return 1;
    }
    int at = 2;
    while (at + 4 <= file.length && (file[at] & 0xFF) == 0xFF) {
      int marker = file[at + 1] & 0xFF;
      int length = ((file[at + 2] & 0xFF) << 8) | (file[at + 3] & 0xFF);
      if (marker == 0xDA || length < 2) {
        return 1;
      }
      if (marker == 0xE1 && isExif(file, at + 4)) {
        return orientationIn(file, at + 10, Math.min(file.length, at + 2 + length));
      }
      at += 2 + length;
    }
    return 1;
  }

  private static boolean isExif(byte[] file, int at) {
    return at + 6 <= file.length
        && file[at] == 'E'
        && file[at + 1] == 'x'
        && file[at + 2] == 'i'
        && file[at + 3] == 'f'
        && file[at + 4] == 0
        && file[at + 5] == 0;
  }

  /** Reads the orientation tag of the first image directory of the TIFF block at {@code tiff}. */
  private static int orientationIn(byte[] file, int tiff, int end) {
    if (tiff + 8 > end) {
      return 1;
    }
    boolean little = file[tiff] == 'I' && file[tiff + 1] == 'I';
    long directory = tiff + unsigned(file, tiff + 4, 4, little);
    if (directory + 2 > end) {
      return 1;
    }
    int entries = (int) unsigned(file, (int) directory, 2, little);
    for (int i = 0; i < entries; i++) {
      int entry = (int) directory + 2 + i * 12;
      if (entry + 12 > end) {
        return 1;
      }
      if (unsigned(file, entry, 2, little) == EXIF_ORIENTATION) {
        int value = (int) unsigned(file, entry + 8, 2, little);
        return value >= 1 && value <= 8 ? value : 1;
      }
    }
    return 1;
  }

  private static long unsigned(byte[] file, int at, int size, boolean little) {
    long value = 0;
    for (int i = 0; i < size; i++) {
      int b = file[little ? at + size - 1 - i : at + i] & 0xFF;
      value = (value << 8) | b;
    }
    return value;
  }

  /** {@code image} turned and mirrored as EXIF {@code orientation} says. */
  static BufferedImage upright(BufferedImage image, int orientation) {
    if (orientation <= 1 || orientation > 8) {
      return image;
    }
    int w = image.getWidth();
    int h = image.getHeight();
    boolean sideways = orientation >= 5;
    AffineTransform t = new AffineTransform();
    switch (orientation) {
      case 2 -> t.setTransform(-1, 0, 0, 1, w, 0);
      case 3 -> t.setTransform(-1, 0, 0, -1, w, h);
      case 4 -> t.setTransform(1, 0, 0, -1, 0, h);
      case 5 -> t.setTransform(0, 1, 1, 0, 0, 0);
      case 6 -> t.setTransform(0, 1, -1, 0, h, 0);
      case 7 -> t.setTransform(0, -1, -1, 0, h, w);
      default -> t.setTransform(0, -1, 1, 0, 0, w);
    }
    BufferedImage turned =
        new BufferedImage(sideways ? h : w, sideways ? w : h, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = turned.createGraphics();
    g.drawImage(image, t, null);
    g.dispose();
    return turned;
  }
}
