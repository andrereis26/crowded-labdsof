package com.crowded.core.event.api.dto;

import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import java.time.Instant;

/**
 * What participants report, confirmed by others, on the event page: an estimate that may not
 * reflect reality, never the description or who reported it.
 *
 * @param reportedCrowdLevel null unless the category is the crowd level
 * @param reportedQueuePoint null unless the category is a queue
 * @param reportedWaitMinutes null when no waiting time was reported
 */
public record EstimateResponse(
    String categoryCode,
    CrowdLevel reportedCrowdLevel,
    String reportedQueuePoint,
    Integer reportedWaitMinutes,
    Instant reportedAt,
    ConfidenceLevel confidenceLevel,
    ConfirmationsCountResponse confirmations,
    ProvenanceResponse provenance) {}
