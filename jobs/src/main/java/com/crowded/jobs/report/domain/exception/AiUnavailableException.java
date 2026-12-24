package com.crowded.jobs.report.domain.exception;

import java.io.Serial;

/** The AI is not configured, down, too slow or over its limits. */
public final class AiUnavailableException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  public AiUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
