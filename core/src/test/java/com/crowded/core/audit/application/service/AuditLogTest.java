package com.crowded.core.audit.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.crowded.core.audit.domain.model.AuditLogEntry;
import com.crowded.core.audit.domain.repository.AuditLogRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

class AuditLogTest {

  @Test
  void recordsWhoDidWhatAndWhen() {
    AuditLogRepository entries = mock(AuditLogRepository.class);
    UUID actor = UUID.randomUUID();
    UUID event = UUID.randomUUID();
    UUID change = UUID.randomUUID();

    new AuditLog(entries, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
        .record(
            actor,
            event,
            "EVENT_CHANGE_PUBLISHED",
            "EventChange",
            change,
            Map.of("type", "CANCELLATION"));

    ArgumentCaptor<AuditLogEntry> saved = ArgumentCaptor.forClass(AuditLogEntry.class);
    verify(entries).save(saved.capture());
    assertThat(saved.getValue())
        .usingRecursiveComparison()
        .ignoringFields("id")
        .isEqualTo(
            AuditLogEntry.record(
                actor,
                event,
                "EVENT_CHANGE_PUBLISHED",
                "EventChange",
                change,
                Map.of("type", "CANCELLATION"),
                Instant.EPOCH));
    assertThat(saved.getValue().getId()).isNotNull();
  }

  @Test
  void logsTheFieldsTheAuditDashboardReadsButNotTheDetails() {
    Logger logger = (Logger) LoggerFactory.getLogger(AuditLog.class);
    ListAppender<ILoggingEvent> lines = new ListAppender<>();
    lines.start();
    logger.addAppender(lines);
    UUID actor = UUID.randomUUID();
    UUID event = UUID.randomUUID();
    try {
      new AuditLog(mock(AuditLogRepository.class), Clock.systemUTC())
          .record(actor, event, "EVENT_DELETED", "Event", event, Map.of("name", "Festa da Rita"));
    } finally {
      logger.detachAppender(lines);
    }

    assertThat(lines.list)
        .singleElement()
        .satisfies(
            line -> {
              assertThat(line.getKeyValuePairs())
                  .extracting(pair -> pair.key, pair -> pair.value)
                  .containsExactlyInAnyOrder(
                      tuple("audit.action", "EVENT_DELETED"),
                      tuple("audit.actorId", actor),
                      tuple("audit.entityType", "Event"),
                      tuple("audit.entityId", event),
                      tuple("audit.eventId", event));
              assertThat(line.getFormattedMessage()).doesNotContain("Festa da Rita");
            });
  }

  @Test
  void recordsAnActionWhoseActorNoLongerExists() {
    AuditLogRepository entries = mock(AuditLogRepository.class);
    UUID account = UUID.randomUUID();

    new AuditLog(entries, Clock.systemUTC())
        .record(null, null, "ACCOUNT_DELETED", "User", account, Map.of());

    ArgumentCaptor<AuditLogEntry> saved = ArgumentCaptor.forClass(AuditLogEntry.class);
    verify(entries).save(saved.capture());
    assertThat(saved.getValue().getActorId()).isNull();
    assertThat(saved.getValue().getEntityId()).isEqualTo(account);
  }
}
