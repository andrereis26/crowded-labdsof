package com.crowded.core.report.api.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Body of {@code POST /incidents/{incidentId}/split}: the reports to move out of the incident. */
public record SplitIncidentRequest(@NotEmpty List<@NotNull UUID> reportIds) {

  public SplitIncidentRequest {
    // Copied as it came: a null inside is refused by the validation, not here.
    reportIds = reportIds == null ? null : Collections.unmodifiableList(new ArrayList<>(reportIds));
  }
}
