package com.crowded.core;

import com.crowded.core.ticket.domain.repository.ImageTextReader;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * A stand-in for the OCR of ticket pictures, which the integration tests cannot rely on the machine
 * having: a test that makes a picture says which text OCR would read from it, and a picture it did
 * not announce reads as no text at all, like a picture OCR cannot read.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestImageTextReader {

  private static final Map<String, String> TEXTS = new ConcurrentHashMap<>();

  /** Makes OCR read {@code text} from exactly {@code image}. */
  public static void expect(byte[] image, String text) {
    TEXTS.put(digest(image), text);
  }

  @Bean
  @Primary
  ImageTextReader imageTextReader() {
    return image -> TEXTS.getOrDefault(digest(image), "");
  }

  private static String digest(byte[] image) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(image));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
