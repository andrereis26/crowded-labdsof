package com.crowded.core.event.infrastructure.persistence.repository;

import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.event.domain.model.ParticipantEstimate;
import com.crowded.core.event.domain.repository.ParticipantEstimateRepository;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@link ParticipantEstimateRepository} on PostgreSQL. It only reads {@code report}. */
@Repository
class ParticipantEstimateRepositoryAdapter implements ParticipantEstimateRepository {

  private static final String ESTIMATES =
      """
      SELECT r.report_category_code, r.reported_crowd_level, r.reported_queue_point,
             r.reported_wait_minutes, r.reported_at, r.confidence_level,
             count(c.id) FILTER (WHERE c.answer = 'YES') AS yes,
             count(c.id) FILTER (WHERE c.answer = 'NO') AS no,
             max(c.answered_at) AS last_confirmed_at
      FROM report r
      JOIN report_category k ON k.code = r.report_category_code
      LEFT JOIN confirmation c ON c.report_id = r.id
      WHERE r.event_id = :eventId AND r.confidence_level <> 'LOW' AND NOT k.personal
      GROUP BY r.id
      ORDER BY coalesce(max(c.answered_at), r.reported_at) DESC, r.id
      """;

  private final JdbcClient jdbc;

  ParticipantEstimateRepositoryAdapter(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<ParticipantEstimate> findByEvent(UUID eventId) {
    return jdbc.sql(ESTIMATES)
        .param("eventId", eventId)
        .query((rows, number) -> estimate(rows))
        .list();
  }

  private static ParticipantEstimate estimate(ResultSet rows) throws SQLException {
    String crowd = rows.getString("reported_crowd_level");
    int wait = rows.getInt("reported_wait_minutes");
    OffsetDateTime lastConfirmed = rows.getObject("last_confirmed_at", OffsetDateTime.class);
    return new ParticipantEstimate(
        rows.getString("report_category_code"),
        crowd == null ? null : CrowdLevel.valueOf(crowd),
        rows.getString("reported_queue_point"),
        rows.wasNull() ? null : wait,
        rows.getObject("reported_at", OffsetDateTime.class).toInstant(),
        rows.getInt("yes"),
        rows.getInt("no"),
        lastConfirmed == null ? null : lastConfirmed.toInstant(),
        ConfidenceLevel.valueOf(rows.getString("confidence_level")));
  }
}
