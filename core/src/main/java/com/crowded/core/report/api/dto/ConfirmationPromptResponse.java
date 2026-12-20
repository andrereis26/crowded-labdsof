package com.crowded.core.report.api.dto;

import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.report.domain.model.ConfirmationAnswer;
import java.time.Instant;
import java.util.UUID;

/** {@code GET /reports/{reportId}/confirmation}: the report a participant was asked about. */
public record ConfirmationPromptResponse(
    UUID reportId,
    UUID eventId,
    String eventName,
    String categoryCode,
    CrowdLevel reportedCrowdLevel,
    String reportedQueuePoint,
    Integer reportedWaitMinutes,
    Instant reportedAt,
    ConfirmationAnswer answer) {}
