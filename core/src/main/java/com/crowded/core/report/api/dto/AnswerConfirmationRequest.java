package com.crowded.core.report.api.dto;

import com.crowded.core.report.domain.model.ConfirmationAnswer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** {@code PUT /reports/{reportId}/confirmation}. */
public record AnswerConfirmationRequest(
    @NotNull ConfirmationAnswer answer, @Valid LocationRequest location) {}
