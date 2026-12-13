package com.crowded.core.ticket.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.ticket.TicketImages;
import com.crowded.core.ticket.domain.model.ImportMethod;
import com.crowded.core.ticket.domain.repository.ImageTextReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ImageTicketFileReaderTest {

  private static final String OCR_TEXT = "Código do evento: MARG-2026\nPorta A";

  private final ImageTextReader ocr = image -> OCR_TEXT;
  private final ImageTicketFileReader reader = new ImageTicketFileReader(ocr);

  @Test
  void readsTheQrCodeFromAScreenshotAndTheTextByOcr() {
    assertThat(reader.read(TicketImages.screenshot("QR-ENTRY-0001")))
        .hasValueSatisfying(
            ticket -> {
              assertThat(ticket.entryCode()).isEqualTo("QR-ENTRY-0001");
              assertThat(ticket.text()).isEqualTo(OCR_TEXT);
              assertThat(ticket.method()).isEqualTo(ImportMethod.IMAGE_UPLOAD);
            });
  }

  @Test
  void readsTheQrCodeFromAPhotoAtAnAngle() {
    assertThat(reader.read(TicketImages.photo("FEST-1", "QR-ENTRY-0002")))
        .hasValueSatisfying(ticket -> assertThat(ticket.entryCode()).isEqualTo("QR-ENTRY-0002"));
  }

  @Test
  void readsTheQrCodeFromAGrainyPhotoByShrinkingIt() {
    ImageTicketFileReader withoutOcr = new ImageTicketFileReader(image -> "");

    assertThat(withoutOcr.read(TicketImages.grainyPhoto("QR-ENTRY-0006")))
        .hasValueSatisfying(ticket -> assertThat(ticket.entryCode()).isEqualTo("QR-ENTRY-0006"));
  }

  @Test
  void stillReadsTheQrCodeWhenOcrFindsNoText() {
    ImageTicketFileReader withoutOcr = new ImageTicketFileReader(image -> "");

    assertThat(withoutOcr.read(TicketImages.screenshot("QR-ENTRY-0003")))
        .hasValueSatisfying(
            ticket -> {
              assertThat(ticket.entryCode()).isEqualTo("QR-ENTRY-0003");
              assertThat(ticket.text()).isEmpty();
            });
  }

  @Test
  void findsNothingWithoutAQrCode() {
    assertThat(reader.read(TicketImages.withoutQrCode())).isEmpty();
  }

  @Test
  void findsNothingInABlurredPicture() {
    assertThat(reader.read(TicketImages.blurred("QR-ENTRY-0004"))).isEmpty();
  }

  @Test
  void doesNotAskOcrToReadAPictureWithoutAQrCode() {
    boolean[] asked = {false};
    ImageTicketFileReader watching =
        new ImageTicketFileReader(
            image -> {
              asked[0] = true;
              return "";
            });

    assertThat(watching.read(TicketImages.withoutQrCode())).isEmpty();
    assertThat(asked[0]).isFalse();
  }

  @Test
  void findsNothingInATruncatedPicture() {
    byte[] png = TicketImages.screenshot("QR-ENTRY-0005");

    assertThat(reader.read(Arrays.copyOf(png, png.length / 2))).isEmpty();
  }

  @Test
  void refusesAPictureWithMoreThanTheLimitOfPixels() {
    // 4,100 x 4,100 is 16.8 million pixels, over the 16 million the reader accepts.
    assertThat(reader.read(TicketImages.blank(4_100, 4_100))).isEmpty();
  }

  @Test
  void recognizesPngAndJpegByTheirFirstBytesOnly() {
    assertThat(ImageTicketFileReader.looksLikeImage(TicketImages.screenshot("QR-1"))).isTrue();
    assertThat(ImageTicketFileReader.looksLikeImage(TicketImages.photo("FEST-1", "QR-1"))).isTrue();
    assertThat(ImageTicketFileReader.looksLikeImage("%PDF-1.7".getBytes(StandardCharsets.UTF_8)))
        .isFalse();
    assertThat(ImageTicketFileReader.looksLikeImage(new byte[0])).isFalse();
    assertThat(ImageTicketFileReader.looksLikeImage(new byte[] {(byte) 0x89, 'P'})).isFalse();
  }
}
