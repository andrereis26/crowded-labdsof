package com.crowded.core.event.api.dto;

import java.time.Instant;

/**
 * How many participants confirmed and denied a report.
 *
 * @param lastConfirmedAt null when nobody answered
 */
public record ConfirmationsCountResponse(int yes, int no, Instant lastConfirmedAt) {}
