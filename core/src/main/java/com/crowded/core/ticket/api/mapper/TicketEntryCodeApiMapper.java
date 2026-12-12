package com.crowded.core.ticket.api.mapper;

import com.crowded.core.ticket.api.dto.EntryCodeResponse;
import com.crowded.core.ticket.application.dto.TicketEntryCode;
import org.mapstruct.Mapper;

/** Maps the entry code endpoint's response from the application layer. */
@Mapper
public interface TicketEntryCodeApiMapper {

  EntryCodeResponse toResponse(TicketEntryCode code);
}
