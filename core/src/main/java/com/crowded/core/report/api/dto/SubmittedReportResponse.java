package com.crowded.core.report.api.dto;

import java.util.UUID;

/** Answer to an accepted report. It says nothing of who sent it. */
public record SubmittedReportResponse(
    UUID reportId, boolean locationVerified, boolean confirmationRequested) {}
