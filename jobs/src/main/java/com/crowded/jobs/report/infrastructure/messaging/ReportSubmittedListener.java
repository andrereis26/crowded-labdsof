package com.crowded.jobs.report.infrastructure.messaging;

import com.crowded.jobs.report.application.dto.GroupReportCommand;
import com.crowded.jobs.report.application.service.ReportGrouping;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Consumes Core's {@code ReportSubmitted}, one at a time, so each report is compared with those
 * before it. The message is acknowledged only after the result is published.
 */
@Component
class ReportSubmittedListener {

  private final ReportGrouping grouping;

  ReportSubmittedListener(ReportGrouping grouping) {
    this.grouping = grouping;
  }

  @RabbitListener(queues = GroupingMessagingConfiguration.QUEUE, concurrency = "1")
  void onReportSubmitted(GroupReportCommand message) {
    grouping.group(message);
  }
}
