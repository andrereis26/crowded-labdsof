package com.crowded.jobs.report.infrastructure.persistence.repository;

import com.crowded.jobs.report.domain.model.Report;
import com.crowded.jobs.report.domain.model.ReportContent;
import com.crowded.jobs.report.domain.repository.ReportRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@link ReportRepository} on PostgreSQL. It only reads Core's tables (ADR 0002), and never the
 * reporter's column.
 */
@Repository
class ReportRepositoryAdapter implements ReportRepository {

  private static final String REPORTS =
      """
      SELECT r.id, r.event_id, r.incident_id, r.report_category_code, c.personal,
             r.reported_crowd_level, r.reported_queue_point, r.reported_wait_minutes,
             r.description, r.reported_at
      FROM report r
      JOIN report_category c ON c.code = r.report_category_code
      LEFT JOIN incident i ON i.id = r.incident_id
      """;

  // A busy half hour; the newest say best what is going on now.
  private static final int MAX_AROUND = 200;

  private final JdbcClient jdbc;

  ReportRepositoryAdapter(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Report> findById(UUID id) {
    return jdbc.sql(REPORTS + "WHERE r.id = :id")
        .param("id", id)
        .query(ReportRepositoryAdapter::report)
        .optional();
  }

  @Override
  public List<Report> findAround(Report report, Duration window) {
    OffsetDateTime at = report.getReportedAt().atOffset(ZoneOffset.UTC);
    return jdbc.sql(
            REPORTS
                + """
                WHERE r.event_id = :eventId AND r.id <> :id AND NOT c.personal
                  AND r.reported_at BETWEEN :from AND :until
                  AND (i.id IS NULL OR i.status <> 'RESOLVED')
                ORDER BY r.reported_at DESC, r.id
                LIMIT :max
                """)
        .param("eventId", report.getEventId())
        .param("id", report.getId())
        .param("from", at.minus(window))
        .param("until", at.plus(window))
        .param("max", MAX_AROUND)
        .query(ReportRepositoryAdapter::report)
        .list();
  }

  private static Report report(ResultSet row, int number) throws SQLException {
    return Report.restore(
        row.getObject("id", UUID.class),
        row.getObject("event_id", UUID.class),
        row.getObject("incident_id", UUID.class),
        new ReportContent(
            row.getString("report_category_code"),
            row.getBoolean("personal"),
            row.getString("reported_crowd_level"),
            row.getString("reported_queue_point"),
            row.getObject("reported_wait_minutes", Integer.class),
            row.getString("description")),
        row.getObject("reported_at", OffsetDateTime.class).toInstant());
  }
}
