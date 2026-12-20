package com.crowded.core.user.api.dto;

import jakarta.validation.constraints.NotNull;

/** {@code PUT /me/location-consent}: whether the participant lets Crowded check their location. */
public record ChangeLocationConsentRequest(@NotNull Boolean granted) {}
