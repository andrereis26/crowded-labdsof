package com.crowded.core.report.application.service;

import com.crowded.core.event.domain.model.ReportCategory;
import com.crowded.core.event.domain.repository.ReportCategoryRepository;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.repository.RecognitionRepository;
import com.crowded.core.report.domain.repository.ReportPhotoRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Keeps a participant's reports for the organizations when their account is deleted. */
@Service
public class ReportAnonymizer {

  private final ReportRepository reports;
  private final ReportPhotoRepository photos;
  private final RecognitionRepository recognitions;
  private final ReportCategoryRepository categories;

  ReportAnonymizer(
      ReportRepository reports,
      ReportPhotoRepository photos,
      RecognitionRepository recognitions,
      ReportCategoryRepository categories) {
    this.reports = reports;
    this.photos = photos;
    this.recognitions = recognitions;
    this.categories = categories;
  }

  /**
   * Removes who sent each report of {@code userId} and what could identify them: its photo, its
   * recognition and the text of a personal category. In the caller's transaction.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void anonymizeReportsOf(UUID userId) {
    List<Report> sent = reports.findByReporter(userId);
    if (sent.isEmpty()) {
      return;
    }
    Map<String, ReportCategory> byCode =
        categories.findAll().stream()
            .collect(Collectors.toMap(ReportCategory::code, Function.identity()));
    List<UUID> ids = sent.stream().map(Report::getId).toList();
    photos.removeByReports(ids);
    recognitions.removeByReports(ids);
    for (Report report : sent) {
      report.anonymize(byCode.get(report.getCategoryCode()));
      reports.updateAnonymized(report);
    }
  }
}
