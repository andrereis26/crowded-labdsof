package com.crowded.core.ticket.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.ticket.TicketImages;
import com.crowded.core.ticket.TicketPdfs;
import com.crowded.core.ticket.domain.model.ImportMethod;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class TicketFileReadersTest {

  private final TicketFileReaders readers =
      new TicketFileReaders(
          new PdfTicketFileReader(), new ImageTicketFileReader(image -> "text of the picture"));

  @Test
  void readsAPdfAsAPdf() {
    assertThat(readers.read(TicketPdfs.ticket("QR-ENTRY-0001")))
        .hasValueSatisfying(
            ticket -> {
              assertThat(ticket.entryCode()).isEqualTo("QR-ENTRY-0001");
              assertThat(ticket.method()).isEqualTo(ImportMethod.PDF_UPLOAD);
              assertThat(ticket.text()).contains("Código do evento: MARG-2026");
            });
  }

  @Test
  void readsAPictureAsAPicture() {
    assertThat(readers.read(TicketImages.screenshot("QR-ENTRY-0002")))
        .hasValueSatisfying(
            ticket -> {
              assertThat(ticket.method()).isEqualTo(ImportMethod.IMAGE_UPLOAD);
              assertThat(ticket.text()).isEqualTo("text of the picture");
            });
  }

  @Test
  void readsNothingFromAFileThatIsNeitherAPdfNorAPicture() {
    assertThat(readers.read("not a ticket".getBytes(StandardCharsets.UTF_8))).isEmpty();
    assertThat(readers.read(new byte[0])).isEmpty();
  }
}
