package com.crowded.core.event.infrastructure.persistence.entity;

import com.crowded.core.event.domain.model.SurveyType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Row of {@code event_survey}, with its {@code survey_option} rows in order. */
@Entity
@Table(name = "event_survey")
public class EventSurveyEntity {

  @Id private UUID id;

  @Column(name = "event_id", nullable = false)
  private UUID eventId;

  @Enumerated(EnumType.STRING)
  @JdbcTypeCode(SqlTypes.NAMED_ENUM)
  @Column(columnDefinition = "survey_type", nullable = false)
  private SurveyType type;

  @Column(nullable = false)
  private String text;

  @Column(nullable = false)
  private boolean urgent;

  @Column(name = "published_at", nullable = false)
  private Instant publishedAt;

  @Column(name = "closes_at")
  private Instant closesAt;

  // The option rows get their id from the database's default.
  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(name = "survey_option", joinColumns = @JoinColumn(name = "event_survey_id"))
  @OrderColumn(name = "position")
  @Column(name = "label", nullable = false)
  private List<String> options = new ArrayList<>();

  public UUID getId() {
    return id;
  }

  public void setId(UUID id) {
    this.id = id;
  }

  public UUID getEventId() {
    return eventId;
  }

  public void setEventId(UUID eventId) {
    this.eventId = eventId;
  }

  public SurveyType getType() {
    return type;
  }

  public void setType(SurveyType type) {
    this.type = type;
  }

  public String getText() {
    return text;
  }

  public void setText(String text) {
    this.text = text;
  }

  public boolean isUrgent() {
    return urgent;
  }

  public void setUrgent(boolean urgent) {
    this.urgent = urgent;
  }

  public Instant getPublishedAt() {
    return publishedAt;
  }

  public void setPublishedAt(Instant publishedAt) {
    this.publishedAt = publishedAt;
  }

  public Instant getClosesAt() {
    return closesAt;
  }

  public void setClosesAt(Instant closesAt) {
    this.closesAt = closesAt;
  }

  public List<String> getOptions() {
    return List.copyOf(options);
  }

  public void setOptions(List<String> options) {
    this.options = new ArrayList<>(options);
  }
}
