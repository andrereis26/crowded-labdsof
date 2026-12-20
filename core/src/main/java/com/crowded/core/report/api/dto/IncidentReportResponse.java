package com.crowded.core.report.api.dto;

import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import java.time.Instant;
import java.util.UUID;

/**
 * A report of {@code GET /events/{eventId}/incidents}. It never says who sent it.
 *
 * @param confidenceLevel null when the category is not confirmed by other participants at the event
 * @param hasPhoto whether {@code GET /reports/{reportId}/photo} has a photo of it
 * @param helpful whether the organization marked it as helpful ({@code POST
 *     /reports/{reportId}/helpful})
 */
public record IncidentReportResponse(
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
