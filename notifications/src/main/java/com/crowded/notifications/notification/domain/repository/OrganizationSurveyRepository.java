package com.crowded.notifications.notification.domain.repository;

import com.crowded.notifications.notification.domain.model.OrganizationSurvey;
import java.util.Optional;
import java.util.UUID;

/** The surveys organizations publish through Core. */
public interface OrganizationSurveyRepository {

  /** The survey {@code surveyId}, or empty when it does not exist. */
  Optional<OrganizationSurvey> findById(UUID surveyId);
}
