package com.crowded.core.ticket.infrastructure.config;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.multi.qrcode.QRCodeMultiReader;
import com.google.zxing.qrcode.QRCodeReader;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.Optional;

/** Reads the QR code of a ticket from a picture with ZXing, without AI. */
final class QrCodeDecoder {

  private static final Map<DecodeHintType, Object> HINTS =
      Map.of(DecodeHintType.TRY_HARDER, Boolean.TRUE);

  /** Sizes tried, from the original down; below {@code MIN_SIDE} pixels a code is lost. */
  private static final double[] SCALES = {1.0, 0.5, 0.35};

  private static final int MIN_SIDE = 200;

  private QrCodeDecoder() {}

  /**
   * The picture's QR code, read at full size and then shrunk: the grain of a photo taken in poor
   * light hides the code at full size and averages out when the picture is smaller.
   */
  static Optional<String> decode(BufferedImage image) {
    for (double scale : SCALES) {
      BufferedImage candidate = scale == 1.0 ? image : shrunk(image, scale);
      if (candidate == null) {
        break;
      }
      Optional<String> text = decodeAt(candidate);
      if (text.isPresent()) {
        return text;
      }
    }
    return Optional.empty();
  }

  private static BufferedImage shrunk(BufferedImage image, double scale) {
    int width = (int) (image.getWidth() * scale);
    int height = (int) (image.getHeight() * scale);
    if (Math.min(width, height) < MIN_SIDE) {
      return null;
    }
    BufferedImage small = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = small.createGraphics();
    g.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.drawImage(image, 0, 0, width, height, null);
    g.dispose();
    return small;
  }

  /**
   * The single-code reader fails on some valid codes, as it keeps only the first three corner
   * squares it finds; the multiple-code reader, which tries every combination of them, reads those.
   */
  private static Optional<String> decodeAt(BufferedImage image) {
    int width = image.getWidth();
    int height = image.getHeight();
    LuminanceSource source =
        new RGBLuminanceSource(width, height, image.getRGB(0, 0, width, height, null, 0, width));
    BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
    try {
      return text(new QRCodeReader().decode(bitmap, HINTS));
    } catch (ReaderException e) {
      return decodeAnyCombination(bitmap);
    }
  }

  private static Optional<String> decodeAnyCombination(BinaryBitmap bitmap) {
    try {
      for (Result result : new QRCodeMultiReader().decodeMultiple(bitmap, HINTS)) {
        Optional<String> text = text(result);
        if (text.isPresent()) {
          return text;
        }
      }
      return Optional.empty();
    } catch (ReaderException e) {
      return Optional.empty();
    }
  }

  private static Optional<String> text(Result result) {
    String text = result.getText();
    return text == null || text.isBlank() ? Optional.empty() : Optional.of(text);
  }
}
