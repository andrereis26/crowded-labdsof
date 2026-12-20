package com.crowded.core.report.application.dto;

import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.report.domain.model.ConfirmationAnswer;
import java.time.Instant;
import java.util.UUID;

/**
 * What a participant asked to confirm a report sees: the report without its description or its
 * reporter.
 *
 * @param answer what they answered; null before they answer
 */
public record ConfirmationPrompt(
    UUID reportId,
    UUID eventId,
    String eventName,
    String categoryCode,
    CrowdLevel reportedCrowdLevel,
    String reportedQueuePoint,
    Integer reportedWaitMinutes,
    Instant reportedAt,
    ConfirmationAnswer answer) {}
