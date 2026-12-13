package com.crowded.core.ticket.infrastructure.config;

import com.crowded.core.ticket.domain.model.ImportMethod;
import com.crowded.core.ticket.domain.model.ReadTicket;
import com.crowded.core.ticket.domain.repository.ImageTextReader;
import com.crowded.core.ticket.domain.repository.TicketFileReader;
import java.awt.image.BufferedImage;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import org.springframework.stereotype.Component;

/**
 * Reads a screenshot or a photo of a ticket (PNG or JPEG): the QR code with ZXing, and the text by
 * OCR on this machine. The picture stays in memory and is never written to disk or sent anywhere.
 */
@Component
class ImageTicketFileReader implements TicketFileReader {

  /** Pictures decoded at the same time: each may hold tens of megabytes while its code is read. */
  static final int PARALLEL_DECODES = 2;

  private final ImageTextReader text;
  private final Semaphore decoding = new Semaphore(PARALLEL_DECODES);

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
    return entryCodeOf(file)
        .map(entryCode -> new ReadTicket(entryCode, text.read(file), ImportMethod.IMAGE_UPLOAD));
  }

  /** The QR code of the picture, read while holding one of the decoding slots. */
  private Optional<String> entryCodeOf(byte[] file) {
    decoding.acquireUninterruptibly();
    try {
      Optional<BufferedImage> picture = TicketPictures.decode(file);
      return picture.flatMap(QrCodeDecoder::decode);
    } finally {
      decoding.release();
    }
  }
}
