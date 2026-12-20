package com.crowded.core.report.api.dto;

import com.crowded.core.report.domain.model.IncidentStatus;

/** Answer to {@code PATCH /incidents/{incidentId}}: the incident's new status. */
public record IncidentStatusResponse(IncidentStatus status) {}
