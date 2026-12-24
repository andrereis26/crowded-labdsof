package com.crowded.core.report.infrastructure.messaging;

import com.crowded.core.report.application.dto.ApplyGroupingCommand;
import com.crowded.core.report.application.service.ReportGroupingService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Consumes Jobs' {@code ReportsGrouped}. The message is acknowledged only after the incidents are
 * committed; a failure is retried, then dead-lettered.
 */
@Component
class ReportsGroupedListener {

  private final ReportGroupingService grouping;

  ReportsGroupedListener(ReportGroupingService grouping) {
    this.grouping = grouping;
  }

  @RabbitListener(queues = GroupingMessagingConfiguration.QUEUE)
  void onReportsGrouped(ApplyGroupingCommand message) {
    grouping.apply(message);
  }
}
