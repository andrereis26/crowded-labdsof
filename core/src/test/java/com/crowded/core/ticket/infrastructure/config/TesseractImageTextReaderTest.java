package com.crowded.core.ticket.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.crowded.core.ticket.TicketImages;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class TesseractImageTextReaderTest {

  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

  private TesseractImageTextReader readerOf(String command) {
    return new TesseractImageTextReader(command, Duration.ofSeconds(15), meters);
  }

  private long readings(String outcome) {
    var timer = meters.find(TesseractImageTextReader.TIMER).tag("outcome", outcome).timer();
    return timer == null ? 0 : timer.count();
  }

  @Test
  void readsNothingWhenTesseractIsNotInstalled() {
    assertThat(readerOf("no-such-ocr-program").read(TicketImages.screenshot("QR-1"))).isEmpty();
    assertThat(readings("UNAVAILABLE")).isEqualTo(1);
  }

  @Test
  void readsNothingWhenTheProgramFails() {
    // The JVM stops at once with an error, given Tesseract's arguments.
    String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();

    assertThat(readerOf(java).read(TicketImages.screenshot("QR-1"))).isEmpty();
    assertThat(readings("UNAVAILABLE")).isEqualTo(1);
  }

  @Test
  void readsNothingOnceCoreIsShuttingDown() {
    String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    TesseractImageTextReader reader = readerOf(java);
    reader.close();

    assertThat(reader.read(TicketImages.screenshot("QR-1"))).isEmpty();
    assertThat(readings("UNAVAILABLE")).isEqualTo(1);
  }

  @Test
  void givesTesseractAnUprightPictureNoLargerThanItsLimit() throws IOException {
    byte[] photo = TicketPicturesTest.withOrientation(jpeg(2_400, 1_800), 6, true);

    BufferedImage prepared =
        ImageIO.read(new ByteArrayInputStream(TesseractImageTextReader.prepared(photo).get()));

    assertThat(prepared.getHeight()).isEqualTo(TesseractImageTextReader.MAX_SIDE);
    assertThat(prepared.getWidth()).isEqualTo(1_500);
  }

  @Test
  void readsNothingFromADamagedPicture() {
    assertThat(readerOf("tesseract").read(new byte[] {(byte) 0x89, 'P', 'N', 'G'})).isEmpty();
    assertThat(readings("UNAVAILABLE")).isEqualTo(1);
  }

  private static byte[] jpeg(int width, int height) throws IOException {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      ImageIO.write(image, "jpeg", out);
      return out.toByteArray();
    }
  }

  /** Needs the program: Core's image has it, and a machine without it skips the test. */
  @Test
  void readsThePrintedTextWithTesseract() throws IOException {
    assumeTrue(isInstalled("tesseract"), "Tesseract is not installed on this machine");

    String text = readerOf("tesseract").read(printed("Código do evento: MARG-2026"));

    assertThat(text).contains("MARG-2026");
    assertThat(readings("READ")).isEqualTo(1);
  }

  private static byte[] printed(String line) throws IOException {
    BufferedImage image = new BufferedImage(900, 160, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = image.createGraphics();
    g.setRenderingHint(
        RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g.setColor(Color.WHITE);
    g.fillRect(0, 0, 900, 160);
    g.setColor(Color.BLACK);
    g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 44));
    g.drawString(line, 30, 95);
    g.dispose();
    try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      ImageIO.write(image, "png", out);
      return out.toByteArray();
    }
  }

  private static boolean isInstalled(String command) {
    try {
      Process process = new ProcessBuilder(command, "--version").redirectErrorStream(true).start();
      process.getInputStream().readAllBytes();
      return process.waitFor() == 0;
    } catch (IOException e) {
      return false;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }
}
