package com.crowded.core.event.infrastructure.persistence.repository;

import com.crowded.core.event.domain.model.OpenIncident;
import com.crowded.core.event.domain.repository.OpenIncidentRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@link OpenIncidentRepository} on PostgreSQL. It only reads {@code incident}. */
@Repository
class OpenIncidentRepositoryAdapter implements OpenIncidentRepository {

  private static final String OPEN_INCIDENTS =
      """
      SELECT summary, created_at FROM incident
      WHERE event_id = :eventId AND status <> 'RESOLVED'
      ORDER BY created_at, id
      """;

  private final JdbcClient jdbc;

  OpenIncidentRepositoryAdapter(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<OpenIncident> findByEvent(UUID eventId) {
    return jdbc.sql(OPEN_INCIDENTS)
        .param("eventId", eventId)
        .query(
            (rows, number) ->
                new OpenIncident(
                    rows.getString("summary"),
                    rows.getObject("created_at", OffsetDateTime.class).toInstant()))
        .list();
  }
}
