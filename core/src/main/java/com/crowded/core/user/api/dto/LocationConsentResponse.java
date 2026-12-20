package com.crowded.core.user.api.dto;

/** The participant's location consent, after {@code PUT /me/location-consent}. */
public record LocationConsentResponse(boolean granted) {}
