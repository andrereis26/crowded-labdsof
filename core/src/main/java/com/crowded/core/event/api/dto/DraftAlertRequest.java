package com.crowded.core.event.api.dto;

import com.crowded.core.event.domain.model.AlertMessage;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /events/{eventId}/alerts/draft}.
 *
 * @param brief the member's short description of the situation, such as "Gate B closed, use C"; as
 *     long as an alert's message at most, since the manual editor starts with it when the AI cannot
 *     help
 */
public record DraftAlertRequest(@NotBlank @Size(max = AlertMessage.MAX_LENGTH) String brief) {}
