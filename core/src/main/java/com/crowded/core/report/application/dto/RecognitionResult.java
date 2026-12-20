package com.crowded.core.report.application.dto;

import com.crowded.core.report.domain.model.RecognitionImpact;
import java.util.UUID;

/**
 * A report just marked as helpful.
 *
 * @param reachedUsers null when no alert was sent about its incident
 */
public record RecognitionResult(
    UUID recognitionId, RecognitionImpact impact, Integer reachedUsers) {}
