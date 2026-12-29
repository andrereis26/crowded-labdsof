package com.crowded.core.user.api.dto;

import java.util.UUID;

/** {@code GET /me}: who is signed in, with the name of a member's organization. */
public record AccountResponse(
    UUID id,
    String email,
    String name,
    String role,
    UUID organizationId,
    String organizationName,
    Boolean locationConsentGranted) {}
