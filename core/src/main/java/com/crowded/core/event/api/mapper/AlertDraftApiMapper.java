package com.crowded.core.event.api.mapper;

import com.crowded.core.event.api.dto.AlertDraftResponse;
import com.crowded.core.event.api.dto.AlertFactsResponse;
import com.crowded.core.event.api.dto.DraftAlertRequest;
import com.crowded.core.event.api.dto.OpenIncidentResponse;
import com.crowded.core.event.application.dto.DraftAlertCommand;
import com.crowded.core.event.domain.model.AlertDraft;
import com.crowded.core.event.domain.model.AlertFacts;
import com.crowded.core.event.domain.model.OpenIncident;
import java.util.UUID;
import org.mapstruct.Context;
import org.mapstruct.Mapper;

/** Maps the alert draft endpoint's request and response to and from the application layer. */
@Mapper(uses = EventPageApiMapper.class)
public interface AlertDraftApiMapper {

  DraftAlertCommand toCommand(UUID eventId, UUID userId, DraftAlertRequest request);

  AlertDraftResponse toResponse(AlertDraft draft, @Context FreshnessView freshness);

  AlertFactsResponse toResponse(AlertFacts facts, @Context FreshnessView freshness);

  OpenIncidentResponse toResponse(OpenIncident incident);
}
