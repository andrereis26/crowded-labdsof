package com.crowded.core.user.application.dto;

import java.util.UUID;

/** A user's request to delete their account, confirmed with their password. */
public record DeleteAccountCommand(UUID userId, String password) {

  /** Without the password, so it never reaches a log. */
  @Override
  public String toString() {
    return "DeleteAccountCommand[" + userId + "]";
  }
}
