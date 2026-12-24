package com.crowded.core.user.api.dto;

import jakarta.validation.constraints.NotBlank;

/** {@code DELETE /me}: the password confirms that the account's owner asked for it. */
public record DeleteAccountRequest(@NotBlank String password) {}
