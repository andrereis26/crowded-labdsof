package com.crowded.jobs.report.application.dto;

import java.util.UUID;

/**
 * Core's {@code ReportSubmitted}: a participant reported something (API Outline, Messages).
 *
 * @param messageId the same on every redelivery
 */
public record GroupReportCommand(UUID messageId, UUID eventId, UUID reportId) {}
