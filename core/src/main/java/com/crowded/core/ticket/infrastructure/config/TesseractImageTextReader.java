package com.crowded.core.ticket.infrastructure.config;

import com.crowded.core.ticket.domain.repository.ImageTextReader;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Reads the text of a ticket picture with the Tesseract program installed in Core's image (ADR
 * 0024): the picture, turned upright and shrunk to at most {@link #MAX_SIDE} pixels, goes in
 * through its standard input and the text comes out of its standard output, so nothing touches the
 * disk. At most {@link #PARALLEL_READS} pictures are read at once, each in its own short process,
 * so the memory is held only while a participant imports a picture. It never throws: when Tesseract
 * is missing, busy, too slow or fails, the text is empty and the participant types the event code.
 * Only the outcome and the duration are logged.
 */
@Component
class TesseractImageTextReader implements ImageTextReader, AutoCloseable {

  static final String TIMER = "crowded.tickets.ocr";

  /** Pictures read at the same time, which keeps Core's memory within its limit. */
  static final int PARALLEL_READS = 2;

  /**
   * The longest side of the picture Tesseract reads: enough for the print of a ticket, and it keeps
   * each reading within its time and memory whatever the phone's camera.
   */
  static final int MAX_SIDE = 2000;

  /** The most text kept from a picture, far more than any ticket prints. */
  private static final int MAX_TEXT_BYTES = 256 * 1024;

  private static final Logger log = LoggerFactory.getLogger(TesseractImageTextReader.class);

  private final String command;
  private final Duration timeout;
  private final MeterRegistry meters;
  private final Semaphore slots = new Semaphore(PARALLEL_READS);
  private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

  TesseractImageTextReader(
      @Value("${crowded.ocr.tesseract-command:tesseract}") String command,
      @Value("${crowded.ocr.timeout:15s}") Duration timeout,
      MeterRegistry meters) {
    this.command = command;
    this.timeout = timeout;
    this.meters = meters;
  }

  private enum Outcome {
    READ,
    EMPTY,
    UNAVAILABLE,
    TIMEOUT,
    BUSY
  }

  @Override
  public String read(byte[] image) {
    long start = System.nanoTime();
    Reading reading = run(image);
    long elapsed = System.nanoTime() - start;
    Timer.builder(TIMER)
        .description("Ticket picture readings by OCR, by outcome")
        .tag("outcome", reading.outcome().name())
        .register(meters)
        .record(elapsed, TimeUnit.NANOSECONDS);
    log.info(
        "Ticket picture reading finished: outcome={}, durationMs={}",
        reading.outcome(),
        TimeUnit.NANOSECONDS.toMillis(elapsed));
    return reading.text();
  }

  private record Reading(Outcome outcome, String text) {
    static Reading of(Outcome outcome) {
      return new Reading(outcome, "");
    }
  }

  private Reading run(byte[] image) {
    long deadline = System.nanoTime() + timeout.toNanos();
    try {
      if (!slots.tryAcquire(timeout.toNanos(), TimeUnit.NANOSECONDS)) {
        return Reading.of(Outcome.BUSY);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return Reading.of(Outcome.UNAVAILABLE);
    }
    try {
      // The wait for a slot may have used up the whole time.
      if (deadline - System.nanoTime() <= 0) {
        return Reading.of(Outcome.BUSY);
      }
      Optional<byte[]> picture = prepared(image);
      if (picture.isEmpty()) {
        return Reading.of(Outcome.UNAVAILABLE);
      }
      Process process = start();
      Future<String> exchange;
      try {
        exchange = executor.submit(() -> exchange(process, picture.get()));
      } catch (RejectedExecutionException e) {
        // Core is shutting down.
        process.destroyForcibly();
        return Reading.of(Outcome.UNAVAILABLE);
      }
      try {
        String text =
            exchange.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS).strip();
        return new Reading(text.isEmpty() ? Outcome.EMPTY : Outcome.READ, text);
      } catch (TimeoutException e) {
        return Reading.of(Outcome.TIMEOUT);
      } catch (ExecutionException e) {
        return Reading.of(Outcome.UNAVAILABLE);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return Reading.of(Outcome.UNAVAILABLE);
      } finally {
        // Frees the thread blocked on the pipes when it timed out, and does nothing once done.
        process.destroyForcibly();
        exchange.cancel(true);
      }
    } catch (IOException e) {
      // Tesseract is not installed, as on a machine without it.
      return Reading.of(Outcome.UNAVAILABLE);
    } finally {
      slots.release();
    }
  }

  /** The picture as Tesseract reads it: upright, at most {@link #MAX_SIDE} pixels, as a PNG. */
  static Optional<byte[]> prepared(byte[] image) throws IOException {
    Optional<BufferedImage> picture = TicketPictures.decode(image);
    if (picture.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(TicketPictures.png(TicketPictures.fitted(picture.get(), MAX_SIDE)));
  }

  private Process start() throws IOException {
    ProcessBuilder builder =
        new ProcessBuilder(command, "stdin", "stdout", "-l", "por")
            .redirectError(ProcessBuilder.Redirect.DISCARD);
    // One thread per process: the VM has two shared CPUs and a tight memory limit.
    builder.environment().put("OMP_THREAD_LIMIT", "1");
    return builder.start();
  }

  private static String exchange(Process process, byte[] image) throws IOException {
    try (OutputStream in = process.getOutputStream()) {
      in.write(image);
    }
    try (InputStream out = process.getInputStream()) {
      String text = new String(out.readNBytes(MAX_TEXT_BYTES), StandardCharsets.UTF_8);
      try {
        if (process.waitFor() != 0) {
          throw new IOException("Tesseract failed");
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IOException("Interrupted", e);
      }
      return text;
    }
  }

  @Override
  public void close() {
    executor.close();
  }
}
