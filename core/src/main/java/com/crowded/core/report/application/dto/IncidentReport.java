package com.crowded.core.report.application.dto;

import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import java.time.Instant;
import java.util.UUID;

/**
 * A report inside an incident, as the organization sees it: never who sent it.
 *
 * @param description null when nothing was written
 * @param confidenceLevel null when its category is not confirmed by other participants at the event
 * @param helpful whether the organization marked it as helpful
 */
public record IncidentReport(
    UUID id,
    String categoryCode,
    String description,
    CrowdLevel reportedCrowdLevel,
    String reportedQueuePoint,
    Integer reportedWaitMinutes,
    Instant reportedAt,
    ConfidenceLevel confidenceLevel,
    boolean hasPhoto,
    boolean helpful) {}
