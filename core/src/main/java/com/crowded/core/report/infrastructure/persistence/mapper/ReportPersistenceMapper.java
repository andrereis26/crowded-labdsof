package com.crowded.core.report.infrastructure.persistence.mapper;

import com.crowded.core.report.domain.model.Confidence;
import com.crowded.core.report.domain.model.Confirmation;
import com.crowded.core.report.domain.model.Incident;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.model.ReportDescription;
import com.crowded.core.report.domain.model.ReportDetail;
import com.crowded.core.report.domain.model.ReportPhoto;
import com.crowded.core.report.infrastructure.persistence.entity.ConfirmationEntity;
import com.crowded.core.report.infrastructure.persistence.entity.IncidentEntity;
import com.crowded.core.report.infrastructure.persistence.entity.ReportEntity;
import com.crowded.core.report.infrastructure.persistence.entity.ReportPhotoEntity;
import com.crowded.core.shared.domain.model.Image;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Maps {@code report}, {@code report_photo} and {@code incident} rows to the domain and back. */
@Mapper
public interface ReportPersistenceMapper {

  @Mapping(target = "description", source = "description.text")
  @Mapping(target = "reportedCrowdLevel", source = "detail.crowdLevel")
  @Mapping(target = "reportedQueuePoint", source = "detail.queuePoint")
  @Mapping(target = "reportedWaitMinutes", source = "detail.waitMinutes")
  @Mapping(target = "confidenceScore", source = "confidence.score")
  @Mapping(target = "confidenceLevel", source = "confidence.level")
  @Mapping(target = "confidenceComputedAt", source = "confidence.computedAt")
  ReportEntity toEntity(Report report);

  default Report toDomain(ReportEntity entity) {
    return Report.restore(
        entity.getId(),
        entity.getEventId(),
        entity.getReporterId(),
        entity.getCategoryCode(),
        new ReportDetail(
            entity.getReportedCrowdLevel(),
            entity.getReportedQueuePoint(),
            entity.getReportedWaitMinutes()),
        ReportDescription.ofNullable(entity.getDescription()),
        entity.getReportedAt(),
        entity.isLocationVerified(),
        new Confidence(
            entity.getConfidenceScore(),
            entity.getConfidenceLevel(),
            entity.getConfidenceComputedAt()),
        entity.getIncidentId());
  }

  ConfirmationEntity toEntity(Confirmation confirmation);

  @Mapping(target = "mediaType", expression = "java(photo.getImage().mediaType())")
  @Mapping(target = "content", expression = "java(photo.getImage().content())")
  ReportPhotoEntity toEntity(ReportPhoto photo);

  default ReportPhoto toDomain(ReportPhotoEntity entity) {
    return ReportPhoto.restore(
        entity.getReportId(),
        Image.restore(entity.getMediaType(), entity.getContent()),
        entity.getStoredAt());
  }

  IncidentEntity toEntity(Incident incident);

  default Incident toDomain(IncidentEntity entity) {
    return Incident.restore(
        entity.getId(),
        entity.getEventId(),
        entity.getSummary(),
        entity.getStatus(),
        entity.getGroupingMethod(),
        entity.getCreatedAt());
  }
}
