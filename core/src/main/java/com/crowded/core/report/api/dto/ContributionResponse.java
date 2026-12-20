package com.crowded.core.report.api.dto;

import com.crowded.core.report.application.dto.ContributionType;
import com.crowded.core.report.domain.model.ConfirmationAnswer;
import com.crowded.core.report.domain.model.IncidentStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * One entry of {@code GET /me/contributions}: a report the participant sent, or their answer about
 * another one. It never says who else reported or answered.
 *
 * @param description only for their own report; null otherwise
 * @param answer null for a report
 * @param incidentStatus null when the report is in no incident
 * @param recognition null unless it is their report and it was marked as helpful
 */
public record ContributionResponse(
    ContributionType type,
    UUID id,
    UUID reportId,
    UUID eventId,
    String eventName,
    String categoryCode,
    String description,
    Instant at,
    ConfirmationAnswer answer,
    int confirmedBy,
    boolean confirmed,
    IncidentStatus incidentStatus,
    ContributionRecognitionResponse recognition) {}
