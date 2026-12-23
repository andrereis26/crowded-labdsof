package com.crowded.notifications.notification.infrastructure.persistence.repository;

import java.util.UUID;

/** The columns of Core's {@code event_survey} that a notification needs. */
public interface OrganizationSurveyRow {

  UUID getId();

  UUID getEventId();

  String getText();
}
