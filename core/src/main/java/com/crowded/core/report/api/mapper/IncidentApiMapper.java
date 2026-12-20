package com.crowded.core.report.api.mapper;

import com.crowded.core.report.api.dto.IncidentResponse;
import com.crowded.core.report.api.dto.IncidentStatusResponse;
import com.crowded.core.report.application.dto.IncidentOverview;
import com.crowded.core.report.domain.model.IncidentStatus;
import java.util.List;
import org.mapstruct.Mapper;

/** Maps the incident endpoints' responses from the application layer. */
@Mapper
public interface IncidentApiMapper {

  List<IncidentResponse> toResponses(List<IncidentOverview> incidents);

  default IncidentStatusResponse toResponse(IncidentStatus status) {
    return new IncidentStatusResponse(status);
  }
}
