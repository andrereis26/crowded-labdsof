package com.crowded.core.event.api.dto;

import java.time.Instant;

/** An incident the organization has not resolved, as participants' reports summarize it. */
public record OpenIncidentResponse(String summary, Instant reportedAt) {}
