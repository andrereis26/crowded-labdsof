package com.crowded.core.report.application.dto;

import com.crowded.core.report.domain.model.RecognitionImpact;
import java.time.Instant;
import java.util.UUID;

/**
 * The organization marked the participant's report as helpful.
 *
 * @param reachedUsers how many people the alerts about its incident reached; null for none
 * @param resolvedAfterMinutes how long after the report its incident was resolved; null while it is
 *     not, or when that is not known
 */
public record ContributionRecognition(
    UUID id,
    RecognitionImpact impact,
    Integer reachedUsers,
    Instant grantedAt,
    Long resolvedAfterMinutes) {}
