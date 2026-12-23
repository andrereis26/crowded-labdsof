package com.crowded.core.event.api.mapper;

import com.crowded.core.event.api.dto.AnswerSurveyRequest;
import com.crowded.core.event.api.dto.EventSurveyResponse;
import com.crowded.core.event.api.dto.PublishSurveyRequest;
import com.crowded.core.event.api.dto.SurveyAnswerResponse;
import com.crowded.core.event.application.dto.AnswerSurveyCommand;
import com.crowded.core.event.application.dto.PublishSurveyCommand;
import com.crowded.core.event.application.dto.SurveyView;
import com.crowded.core.event.domain.model.SurveyResponse;
import java.util.List;
import java.util.UUID;
import org.mapstruct.Mapper;

/** Maps the surveys endpoints' requests and responses to and from the application layer. */
@Mapper
public interface SurveyApiMapper {

  PublishSurveyCommand toCommand(UUID eventId, UUID userId, PublishSurveyRequest request);

  AnswerSurveyCommand toAnswerCommand(UUID surveyId, UUID userId, AnswerSurveyRequest request);

  EventSurveyResponse toResponse(SurveyView view);

  List<EventSurveyResponse> toResponses(List<SurveyView> views);

  SurveyAnswerResponse toResponse(SurveyResponse response);
}
