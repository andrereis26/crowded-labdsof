package com.crowded.core.ticket.infrastructure.config;

import com.crowded.core.ticket.domain.model.ReadTicket;
import com.crowded.core.ticket.domain.repository.TicketFileReader;
import java.util.Optional;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * The ticket file reader the application uses: a PNG or JPEG goes to the image reader and anything
 * else to the PDF reader, by the file's first bytes and never by its name.
 */
@Component
@Primary
class TicketFileReaders implements TicketFileReader {

  private final PdfTicketFileReader pdf;
  private final ImageTicketFileReader image;

  TicketFileReaders(PdfTicketFileReader pdf, ImageTicketFileReader image) {
    this.pdf = pdf;
    this.image = image;
  }

  @Override
  public Optional<ReadTicket> read(byte[] file) {
    return ImageTicketFileReader.looksLikeImage(file) ? image.read(file) : pdf.read(file);
  }
}
