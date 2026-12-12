package com.crowded.core.ticket.api.dto;

/** The entry code to draw: its {@code format} (QR) and its {@code value}. */
public record EntryCodeResponse(String format, String value) {

  @Override
  public String toString() {
    return "EntryCodeResponse[format=" + format + "]";
  }
}
