package com.crowded.core.event.api.dto;

import com.crowded.core.event.domain.model.EventSurvey;
import com.crowded.core.event.domain.model.SurveyOptions;
import com.crowded.core.event.domain.model.SurveyQuestion;
import com.crowded.core.event.domain.model.SurveyType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * Body of {@code POST /events/{eventId}/surveys} (API Outline, journey 5).
 *
 * @param type {@code CONFIRMATION}, {@code CHOICE} or {@code IDEA}
 * @param text the question participants read
 * @param options 2 to 6 answers to choose from; none for {@code IDEA}
 * @param urgent whether the connected participants are notified; required, never assumed
 * @param closesAt when it stops taking answers; null to keep it open
 */
public record PublishSurveyRequest(
    @NotNull SurveyType type,
    @NotBlank @Size(max = SurveyQuestion.MAX_LENGTH) String text,
    @Size(max = EventSurvey.MAX_OPTIONS)
        List<@NotBlank @Size(max = SurveyOptions.MAX_LENGTH) String> options,
    @NotNull Boolean urgent,
    Instant closesAt) {

  public PublishSurveyRequest {
    options = options == null ? null : List.copyOf(options);
  }
}
