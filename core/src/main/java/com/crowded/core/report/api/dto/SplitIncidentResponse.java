package com.crowded.core.report.api.dto;

import java.util.UUID;

/**
 * Answer to {@code POST /incidents/{incidentId}/split}: the new incident the reports are now in.
 */
public record SplitIncidentResponse(UUID incidentId) {}
