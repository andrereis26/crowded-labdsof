package com.crowded.jobs.report.domain.exception;

import java.io.Serial;

/** The AI answered outside the schema, so its answer is discarded. */
public final class InvalidAiAnswerException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  public InvalidAiAnswerException(String message) {
    super(message);
  }
}
