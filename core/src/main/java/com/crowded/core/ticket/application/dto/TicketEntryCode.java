package com.crowded.core.ticket.application.dto;

/** A ticket's entry code as its owner reads it. Its text never shows the code. */
public record TicketEntryCode(String format, String value) {

  /** The code is drawn as a QR code. */
  public static final String QR = "QR";

  @Override
  public String toString() {
    return "TicketEntryCode[format=" + format + "]";
  }
}
