package com.crowded.jobs.report.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.crowded.jobs.report.application.dto.GroupReportCommand;
import com.crowded.jobs.report.application.service.ReportGrouping;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.support.converter.MessageConversionException;

/** Each new report is grouped; only a message that cannot be read is not retried. */
class ReportSubmittedListenerTest {

  @Test
  void groupsTheReportOfTheMessage() {
    ReportGrouping grouping = mock(ReportGrouping.class);
    GroupReportCommand message =
        new GroupReportCommand(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

    new ReportSubmittedListener(grouping).onReportSubmitted(message);

    verify(grouping).group(message);
  }

  @Test
  void retriesEverythingButAnUnreadableMessage() {
    assertThat(GroupingMessagingConfiguration.isRetryable(new IllegalStateException("db down")))
        .isTrue();
    assertThat(
            GroupingMessagingConfiguration.isRetryable(
                new IllegalStateException(new MessageConversionException("not JSON"))))
        .isFalse();
  }
}
