package com.crowded.core.ticket.infrastructure.persistence.entity;

import com.crowded.core.ticket.domain.model.ImportMethod;
import java.util.UUID;

/**
 * A pending ticket import as it is stored in Redis, as JSON. {@code method} is missing in imports
 * stored before images were accepted, which were all PDFs.
 */
public record TicketImportEntity(
    UUID id,
    UUID ownerId,
    ImportMethod method,
    String encryptedEntryCode,
    String extractedEventCode,
    String gate,
    String sector,
    String seat) {}
