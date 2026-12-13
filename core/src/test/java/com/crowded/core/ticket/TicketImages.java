package com.crowded.core.ticket;

import com.crowded.core.TestImageTextReader;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Synthetic pictures of tickets for the tests, made on the fly with invented data. A picture made
 * with text announces to {@link TestImageTextReader} what OCR reads from it.
 */
public final class TicketImages {

  private static final int WIDTH = 700;
  private static final int HEIGHT = 700;

  private TicketImages() {}

  /** A screenshot (PNG) of {@link TicketPdfs#TICKET_TEXT} with a QR code holding the entry code. */
  public static byte[] screenshot(String entryCode) {
    return screenshotOf(TicketPdfs.TICKET_TEXT, entryCode);
  }

  /** Like {@link #screenshot}, with {@code eventCode} printed as the event code. */
  public static byte[] screenshotOfEvent(String eventCode, String entryCode) {
    return screenshotOf(linesOf(eventCode), entryCode);
  }

  private static List<String> linesOf(String eventCode) {
    return TicketPdfs.TICKET_TEXT.stream()
        .map(line -> line.startsWith("Código do evento:") ? "Código do evento: " + eventCode : line)
        .toList();
  }

  /** A screenshot whose OCR text is {@code lines}, with a QR code holding the entry code. */
  public static byte[] screenshotOf(List<String> lines, String entryCode) {
    byte[] png = png(page(entryCode));
    TestImageTextReader.expect(png, String.join("\n", lines));
    return png;
  }

  /** A screenshot with a QR code that OCR reads nothing from, such as an unreadable photo. */
  public static byte[] screenshotWithUnreadableText(String entryCode) {
    return png(page(entryCode));
  }

  /** A picture of a ticket with text but without a QR code. */
  public static byte[] withoutQrCode() {
    byte[] png = png(page(null));
    TestImageTextReader.expect(png, String.join("\n", TicketPdfs.TICKET_TEXT));
    return png;
  }

  /** A photo (JPEG) of the ticket, a little turned and compressed, on a darker table. */
  public static byte[] photo(String eventCode, String entryCode) {
    BufferedImage table = new BufferedImage(WIDTH + 200, HEIGHT + 200, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = table.createGraphics();
    g.setColor(new Color(0x4A4038));
    g.fillRect(0, 0, table.getWidth(), table.getHeight());
    g.rotate(Math.toRadians(8), table.getWidth() / 2.0, table.getHeight() / 2.0);
    g.drawImage(page(entryCode), 100, 100, null);
    g.dispose();
    byte[] jpeg = jpeg(table, 0.6f);
    TestImageTextReader.expect(jpeg, String.join("\n", linesOf(eventCode)));
    return jpeg;
  }

  /**
   * A large grainy photo (JPEG) of the ticket, as a phone takes in poor light: the sensor noise
   * hides the code at full size and is gone once the picture is shrunk.
   */
  public static byte[] grainyPhoto(String entryCode) {
    BufferedImage table = new BufferedImage(1400, 1400, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = table.createGraphics();
    g.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.setColor(new Color(0x4A4038));
    g.fillRect(0, 0, table.getWidth(), table.getHeight());
    g.rotate(Math.toRadians(7), table.getWidth() / 2.0, table.getHeight() / 2.0);
    g.drawImage(page(entryCode), 100, 100, 1200, 1200, null);
    g.dispose();
    Random noise = new Random(5);
    for (int i = 0; i < 90_000; i++) {
      int gray = noise.nextInt(256);
      table.setRGB(
          noise.nextInt(table.getWidth()),
          noise.nextInt(table.getHeight()),
          new Color(gray, gray, gray).getRGB());
    }
    return jpeg(table, 0.55f);
  }

  /** The ticket shrunk and so blurred that no QR code can be told apart. */
  public static byte[] blurred(String entryCode) {
    BufferedImage small = new BufferedImage(140, 140, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = small.createGraphics();
    g.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.drawImage(page(entryCode), 0, 0, 140, 140, null);
    g.dispose();
    float[] box = new float[9 * 9];
    Arrays.fill(box, 1f / box.length);
    BufferedImage blurred = new ConvolveOp(new Kernel(9, 9, box)).filter(small, null);
    return jpeg(blurred, 0.5f);
  }

  /** A blank gray picture of {@code width} x {@code height} pixels. */
  public static byte[] blank(int width, int height) {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
    return png(image);
  }

  /** The ticket's page: a header, bars where text would be, and the QR code when there is one. */
  static BufferedImage page(String entryCode) {
    BufferedImage page = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = page.createGraphics();
    g.setColor(Color.WHITE);
    g.fillRect(0, 0, WIDTH, HEIGHT);
    g.setColor(new Color(0x303030));
    for (int line = 0; line < 6; line++) {
      g.fillRect(40, 40 + line * 36, 300 + (line % 3) * 90, 14);
    }
    if (entryCode != null) {
      g.drawImage(TicketPdfs.qrImage(entryCode), 200, 330, null);
    }
    g.dispose();
    return page;
  }

  private static byte[] png(BufferedImage image) {
    try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      ImageIO.write(image, "png", out);
      return out.toByteArray();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static byte[] jpeg(BufferedImage image, float quality) {
    ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
    ImageWriteParam params = writer.getDefaultWriteParam();
    params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
    params.setCompressionQuality(quality);
    try (ByteArrayOutputStream out = new ByteArrayOutputStream();
        MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
      writer.setOutput(stream);
      writer.write(null, new IIOImage(image, null, null), params);
      stream.flush();
      return out.toByteArray();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } finally {
      writer.dispose();
    }
  }
}
