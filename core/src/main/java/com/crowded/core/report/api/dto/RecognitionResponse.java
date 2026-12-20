package com.crowded.core.report.api.dto;

import com.crowded.core.report.domain.model.RecognitionImpact;
import java.util.UUID;

/**
 * Answer to {@code POST /reports/{reportId}/helpful}. It never says who sent the report.
 *
 * @param reachedUsers null when no alert was sent about its incident
 */
public record RecognitionResponse(
    UUID recognitionId, RecognitionImpact impact, Integer reachedUsers) {}
