package com.crowded.core.connection.application.dto;

import com.crowded.core.ticket.domain.model.ImportMethod;
import java.time.Instant;

/**
 * What a participant's ticket says about their place, and how and when they gave it; the place may
 * be null. The entry code itself is never part of the list.
 */
public record TicketSummary(
    String gate,
    String sector,
    String seat,
    boolean hasEntryCode,
    ImportMethod importMethod,
    Instant importedAt) {}
