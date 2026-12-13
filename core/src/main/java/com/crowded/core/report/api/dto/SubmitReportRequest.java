package com.crowded.core.report.api.dto;

import com.crowded.core.event.domain.model.CrowdLevel;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The {@code report} part of {@code POST /events/{eventId}/reports}.
 *
 * @param location only needed by the categories that are not personal
 */
public record SubmitReportRequest(
    @NotBlank String categoryCode,
    @Size(max = 500) String description,
    CrowdLevel reportedCrowdLevel,
    String reportedQueuePoint,
    Integer reportedWaitMinutes,
    @Valid LocationRequest location) {}
