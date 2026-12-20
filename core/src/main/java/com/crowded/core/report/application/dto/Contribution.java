package com.crowded.core.report.application.dto;

import com.crowded.core.report.domain.model.ConfirmationAnswer;
import com.crowded.core.report.domain.model.IncidentStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * A report the participant sent, or their answer about someone else's, with what came of it. Only
 * that participant sees it, and it never says who else reported or answered.
 *
 * @param id the report's id, or the answer's
 * @param description what they wrote, only for their own report; null otherwise
 * @param at when they reported or answered
 * @param answer what they answered; null for a report
 * @param confirmedBy how many participants answered yes about the report
 * @param confirmed whether other participants confirmed the report
 * @param incidentStatus the status of the incident it was grouped into; null when it is in none
 * @param recognition null unless it is their report and it was marked as helpful
 */
public record Contribution(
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
    ContributionRecognition recognition) {}
