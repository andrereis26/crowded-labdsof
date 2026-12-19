package com.crowded.core.event.application.dto;

import java.util.UUID;

/**
 * Ask the AI for an alert draft for the event, on behalf of {@code userId}.
 *
 * @param userId the signed-in user, from the token's subject
 * @param brief the member's short description of the situation, as written
 */
public record DraftAlertCommand(UUID eventId, UUID userId, String brief) {}
