package com.crowded.core.event.api.dto;

import com.crowded.core.event.domain.model.CrowdLevel;

/**
 * The crowd level participants read now, with who published it and when.
 *
 * @param headCount how many people were at the venue; null when not counted
 */
public record CrowdResponse(CrowdLevel level, Integer headCount, ProvenanceResponse provenance) {}
