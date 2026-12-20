package com.crowded.core.report.api.dto;

import com.crowded.core.report.domain.model.IncidentStatus;
import jakarta.validation.constraints.NotNull;

/** Body of {@code PATCH /incidents/{incidentId}}: {@code ACKNOWLEDGED} or {@code RESOLVED}. */
public record ChangeIncidentStatusRequest(@NotNull IncidentStatus status) {}
