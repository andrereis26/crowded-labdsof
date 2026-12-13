package com.crowded.core.report.application.dto;

import java.util.UUID;

/**
 * A report as it was accepted.
 *
 * @param confirmationRequested whether its category asks other participants to confirm it at this
 *     event
 */
public record SubmittedReport(
    UUID reportId, boolean locationVerified, boolean confirmationRequested) {}
