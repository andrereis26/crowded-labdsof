package com.crowded.core.report.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.crowded.core.event.domain.model.ReportCategory;
import com.crowded.core.event.domain.repository.ReportCategoryRepository;
import com.crowded.core.report.domain.model.Confidence;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.model.ReportDescription;
import com.crowded.core.report.domain.model.ReportDetail;
import com.crowded.core.report.domain.repository.RecognitionRepository;
import com.crowded.core.report.domain.repository.ReportPhotoRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportAnonymizerTest {

  private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");
  private static final UUID REPORTER = UUID.randomUUID();

  private final ReportRepository reports = mock(ReportRepository.class);
  private final ReportPhotoRepository photos = mock(ReportPhotoRepository.class);
  private final RecognitionRepository recognitions = mock(RecognitionRepository.class);
  private final ReportCategoryRepository categories = mock(ReportCategoryRepository.class);
  private final ReportAnonymizer anonymizer =
      new ReportAnonymizer(reports, photos, recognitions, categories);

  @Test
  void removesWhatCouldIdentifyTheReporterAndKeepsTheReports() {
    Report problem = report("ON_SITE_PROBLEM");
    Report lost = report("LOST_AND_FOUND");
    when(reports.findByReporter(REPORTER)).thenReturn(List.of(problem, lost));
    when(categories.findAll())
        .thenReturn(
            List.of(
                new ReportCategory("ON_SITE_PROBLEM", "Problema no recinto", false, true),
                new ReportCategory("LOST_AND_FOUND", "Perdidos e achados", true, false)));

    anonymizer.anonymizeReportsOf(REPORTER);

    List<UUID> ids = List.of(problem.getId(), lost.getId());
    verify(photos).removeByReports(ids);
    verify(recognitions).removeByReports(ids);
    verify(reports).updateAnonymized(problem);
    verify(reports).updateAnonymized(lost);
    assertThat(problem.getReporterId()).isNull();
    assertThat(problem.getDescription()).isNotNull();
    assertThat(lost.getReporterId()).isNull();
    assertThat(lost.getDescription()).isNull();
  }

  @Test
  void doesNothingForAParticipantWithoutReports() {
    when(reports.findByReporter(REPORTER)).thenReturn(List.of());

    anonymizer.anonymizeReportsOf(REPORTER);

    verifyNoInteractions(photos, recognitions, categories);
  }

  private static Report report(String category) {
    return Report.restore(
        UUID.randomUUID(),
        UUID.randomUUID(),
        REPORTER,
        category,
        new ReportDetail(null, null, null),
        ReportDescription.ofNullable("Texto."),
        NOW,
        true,
        new Confidence(0, ConfidenceLevel.LOW, NOW),
        null);
  }
}
