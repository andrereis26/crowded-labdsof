package com.crowded.core.report.api.mapper;

import com.crowded.core.report.api.dto.SubmitReportRequest;
import com.crowded.core.report.api.dto.SubmittedReportResponse;
import com.crowded.core.report.application.dto.SubmitReportCommand;
import com.crowded.core.report.application.dto.SubmittedReport;
import java.util.UUID;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Maps the report endpoints' requests and responses to and from the application layer. */
@Mapper
public interface ReportApiMapper {

  @Mapping(target = "latitude", source = "request.location.latitude")
  @Mapping(target = "longitude", source = "request.location.longitude")
  SubmitReportCommand toCommand(
      UUID eventId, UUID userId, SubmitReportRequest request, byte[] photo);

  SubmittedReportResponse toResponse(SubmittedReport report);
}
