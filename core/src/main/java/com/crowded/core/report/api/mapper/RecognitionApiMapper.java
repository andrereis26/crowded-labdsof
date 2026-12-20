package com.crowded.core.report.api.mapper;

import com.crowded.core.report.api.dto.ContributionResponse;
import com.crowded.core.report.api.dto.RecognitionResponse;
import com.crowded.core.report.application.dto.Contribution;
import com.crowded.core.report.application.dto.RecognitionResult;
import java.util.List;
import org.mapstruct.Mapper;

/** Maps the recognition and contribution endpoints' responses from the application layer. */
@Mapper
public interface RecognitionApiMapper {

  RecognitionResponse toResponse(RecognitionResult result);

  List<ContributionResponse> toResponses(List<Contribution> contributions);
}
