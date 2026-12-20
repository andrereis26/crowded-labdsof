package com.crowded.core.report.api.dto;

import com.crowded.core.report.domain.model.RecognitionImpact;
import java.time.Instant;
import java.util.UUID;

/**
 * The recognition of a report in {@code GET /me/contributions}.
 *
 * @param reachedUsers null when no alert was sent about its incident
 * @param resolvedAfterMinutes null while its incident is not resolved, or when that is not known
 */
public record ContributionRecognitionResponse(
    UUID id,
    RecognitionImpact impact,
    Integer reachedUsers,
    Instant grantedAt,
    Long resolvedAfterMinutes) {}
