package com.crowded.core.event.api.dto;

import com.crowded.core.event.domain.model.CrowdLevel;
import jakarta.validation.constraints.NotNull;

/**
 * Body of {@code PUT /events/{eventId}/crowd} (API Outline, journey 5).
 *
 * @param level {@code LOW}, {@code MODERATE}, {@code HIGH} or {@code FULL}
 * @param headCount how many people are at the venue; optional
 */
public record PublishCrowdLevelRequest(@NotNull CrowdLevel level, Integer headCount) {}
