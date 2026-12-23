package com.crowded.core.event.domain.repository;

import com.crowded.core.event.domain.model.EventSurvey;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The surveys organizations publish on their events' pages. */
public interface EventSurveyRepository {

  /** Stores a published survey with its options, in the caller's transaction. */
  void save(EventSurvey survey);

  /** The survey {@code surveyId}, or empty when there is none. */
  Optional<EventSurvey> findById(UUID surveyId);

  /** The surveys of {@code eventId}, the newest first. */
  List<EventSurvey> findByEvent(UUID eventId);
}
