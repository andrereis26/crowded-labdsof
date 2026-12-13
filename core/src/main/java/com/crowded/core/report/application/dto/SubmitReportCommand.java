package com.crowded.core.report.application.dto;

import com.crowded.core.event.domain.model.CrowdLevel;
import java.util.UUID;

/**
 * A participant's report, as the API received it.
 *
 * @param latitude where they are, or null when not shared
 * @param photo the uploaded file, or null without one
 */
public record SubmitReportCommand(
    UUID eventId,
    UUID userId,
    String categoryCode,
    String description,
    CrowdLevel reportedCrowdLevel,
    String reportedQueuePoint,
    Integer reportedWaitMinutes,
    Double latitude,
    Double longitude,
    byte[] photo) {}
