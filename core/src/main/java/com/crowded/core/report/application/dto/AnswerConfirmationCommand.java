package com.crowded.core.report.application.dto;

import com.crowded.core.report.domain.model.ConfirmationAnswer;
import java.util.UUID;

/**
 * A participant's answer about a report, as the API received it.
 *
 * @param latitude where they are, or null when not shared
 */
public record AnswerConfirmationCommand(
    UUID reportId, UUID userId, ConfirmationAnswer answer, Double latitude, Double longitude) {}
