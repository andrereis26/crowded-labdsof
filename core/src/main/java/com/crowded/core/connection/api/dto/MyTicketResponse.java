package com.crowded.core.connection.api.dto;

import com.crowded.core.ticket.domain.model.ImportMethod;
import java.time.Instant;

/**
 * The participant's place on their ticket (each may be null), and how and when they imported it.
 */
public record MyTicketResponse(
    String gate,
    String sector,
    String seat,
    boolean hasEntryCode,
    ImportMethod importMethod,
    Instant importedAt) {}
