package com.crowded.core.report.domain.model;

/** Where the organization is with an incident, as {@code incident_status} in the database. */
public enum IncidentStatus {
  OPEN,
  ACKNOWLEDGED,
  RESOLVED
}
