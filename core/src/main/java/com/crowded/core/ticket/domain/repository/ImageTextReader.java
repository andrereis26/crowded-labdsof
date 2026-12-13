package com.crowded.core.ticket.domain.repository;

/** Reads the text printed on a picture of a ticket, locally: the picture never leaves Core. */
public interface ImageTextReader {

  /**
   * The text found in {@code image} (a PNG or JPEG file), or an empty text when none could be read.
   * Never throws, never writes the picture to disk and never logs what it read.
   */
  String read(byte[] image);
}
