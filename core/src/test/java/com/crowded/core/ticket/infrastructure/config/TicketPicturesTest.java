package com.crowded.core.ticket.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.ticket.TicketImages;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HexFormat;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class TicketPicturesTest {

  @Test
  void readsTheExifOrientationOfAPhoneJpeg() throws IOException {
    assertThat(TicketPictures.orientation(withOrientation(jpeg(40, 20), 6, true))).isEqualTo(6);
    assertThat(TicketPictures.orientation(withOrientation(jpeg(40, 20), 8, false))).isEqualTo(8);
  }

  @Test
  void takesAPictureWithoutExifAsUpright() throws IOException {
    assertThat(TicketPictures.orientation(jpeg(40, 20))).isEqualTo(1);
    assertThat(TicketPictures.orientation(TicketImages.screenshot("QR-1"))).isEqualTo(1);
    assertThat(TicketPictures.orientation(new byte[] {(byte) 0xFF, (byte) 0xD8})).isEqualTo(1);
  }

  @Test
  void turnsAPortraitPhotoUpright() throws IOException {
    BufferedImage upright = TicketPictures.decode(withOrientation(jpeg(40, 20), 6, true)).get();

    assertThat(upright.getWidth()).isEqualTo(20);
    assertThat(upright.getHeight()).isEqualTo(40);
  }

  @Test
  void putsTheTopOfTheSensorOnTheRightForOrientationSix() {
    BufferedImage sensor = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
    sensor.setRGB(0, 0, Color.RED.getRGB());

    BufferedImage upright = TicketPictures.upright(sensor, 6);

    assertThat(upright.getRGB(1, 0)).isEqualTo(Color.RED.getRGB());
  }

  @Test
  void decodesALargePictureAtALowerResolution() {
    BufferedImage decoded = TicketPictures.decode(TicketImages.blank(3_500, 3_500)).get();

    assertThat((long) decoded.getWidth() * decoded.getHeight())
        .isLessThanOrEqualTo(TicketPictures.DECODED_PIXELS);
  }

  @Test
  void refusesAPictureOverTheLimitOfPixels() {
    assertThat(TicketPictures.decode(TicketImages.blank(4_100, 4_100))).isEmpty();
  }

  @Test
  void fitsAPictureWithinItsLongestSide() {
    BufferedImage fitted =
        TicketPictures.fitted(new BufferedImage(4_000, 3_000, BufferedImage.TYPE_INT_RGB), 2_000);

    assertThat(fitted.getWidth()).isEqualTo(2_000);
    assertThat(fitted.getHeight()).isEqualTo(1_500);
  }

  private static byte[] jpeg(int width, int height) throws IOException {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      ImageIO.write(image, "jpeg", out);
      return out.toByteArray();
    }
  }

  /** {@code jpeg} with an EXIF block, as a phone writes it, right after its first marker. */
  static byte[] withOrientation(byte[] jpeg, int orientation, boolean bigEndian) {
    // A TIFF header and one directory with the orientation tag, in either byte order.
    String tiff =
        bigEndian
            ? "4D4D002A00000008" + "0001" + "011200030000000100%02X0000" + "00000000"
            : "49492A0008000000" + "0100" + "1201030001000000%02X000000" + "00000000";
    byte[] block = HexFormat.of().parseHex(tiff.formatted(orientation));
    int length = 2 + 6 + block.length;
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(jpeg, 0, 2);
    out.write(0xFF);
    out.write(0xE1);
    out.write(length >> 8);
    out.write(length & 0xFF);
    out.writeBytes(new byte[] {'E', 'x', 'i', 'f', 0, 0});
    out.writeBytes(block);
    out.write(jpeg, 2, jpeg.length - 2);
    return out.toByteArray();
  }
}
