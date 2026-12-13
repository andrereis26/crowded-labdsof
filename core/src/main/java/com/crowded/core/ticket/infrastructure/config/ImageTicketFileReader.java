package com.crowded.core.ticket.infrastructure.config;

import com.crowded.core.ticket.domain.model.ImportMethod;
import com.crowded.core.ticket.domain.model.ReadTicket;
import com.crowded.core.ticket.domain.repository.ImageTextReader;
import com.crowded.core.ticket.domain.repository.TicketFileReader;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Optional;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.stereotype.Component;

/**
 * Reads a screenshot or a photo of a ticket (PNG or JPEG): the QR code with ZXing, and the text by
 * OCR on this machine. The picture stays in memory and is never written to disk or sent anywhere.
 */
@Component
class ImageTicketFileReader implements TicketFileReader {

  /** The most pixels a picture may have: a small file can declare a huge picture. */
  static final long MAX_PIXELS = 16_000_000;

  private final ImageTextReader text;

  ImageTicketFileReader(ImageTextReader text) {
    this.text = text;
  }

  /** Whether {@code file} starts like a PNG or a JPEG, whatever its name says. */
  static boolean looksLikeImage(byte[] file) {
    return startsWith(file, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)
        || startsWith(file, 0xFF, 0xD8, 0xFF);
  }

  private static boolean startsWith(byte[] file, int... signature) {
    if (file.length < signature.length) {
      return false;
    }
    for (int i = 0; i < signature.length; i++) {
      if ((file[i] & 0xFF) != signature[i]) {
        return false;
      }
    }
    return true;
  }

  @Override
  public Optional<ReadTicket> read(byte[] file) {
    return decodeWithinLimit(file)
        .flatMap(QrCodeDecoder::decode)
        .map(entryCode -> new ReadTicket(entryCode, text.read(file), ImportMethod.IMAGE_UPLOAD));
  }

  /** The picture, or empty when it is damaged or has more than {@link #MAX_PIXELS} pixels. */
  private static Optional<BufferedImage> decodeWithinLimit(byte[] file) {
    try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(file))) {
      Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
      if (!readers.hasNext()) {
        return Optional.empty();
      }
      ImageReader reader = readers.next();
      try {
        reader.setInput(input);
        // The size comes from the header, before any pixel is decoded.
        if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS) {
          return Optional.empty();
        }
        return Optional.ofNullable(reader.read(0));
      } finally {
        reader.dispose();
      }
    } catch (IOException | RuntimeException e) {
      // Damaged, truncated or of a kind the JDK cannot decode.
      return Optional.empty();
    }
  }
}
