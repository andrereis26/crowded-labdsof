package com.crowded.jobs.report.domain.model;

import static com.crowded.jobs.report.TestReports.lost;
import static com.crowded.jobs.report.TestReports.problem;
import static com.crowded.jobs.report.TestReports.queue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.crowded.jobs.report.domain.exception.InvalidAiAnswerException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportGroupTest {

  private static final Duration WINDOW = Duration.ofMinutes(30);

  @Test
  void putsTheReportsOfAnIncidentTogetherAndTheOthersAlone() {
    UUID incident = UUID.randomUUID();
    Report first = queue("Porta A", 1, incident);
    Report alone = queue("Porta B", 2, null);
    Report second = queue("Porta A", 3, incident);

    assertThat(ReportGroup.of(List.of(first, alone, second)))
        .containsExactly(new ReportGroup(List.of(first, second)), new ReportGroup(List.of(alone)));
    assertThatThrownBy(() -> new ReportGroup(List.of()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void reportsAreAlikeByRulesInTheSameCategoryPlaceAndWindow() {
    Report report = queue("Porta A", 0, null);

    assertThat(queue("Porta A", 30, null).isAlike(report, WINDOW)).isTrue();
    assertThat(report.isAlike(queue("Porta A", 30, null), WINDOW)).isTrue();
    assertThat(queue("Porta A", 31, null).isAlike(report, WINDOW)).isFalse();
    assertThat(queue("Porta B", 1, null).isAlike(report, WINDOW)).isFalse();
    assertThat(problem("Porta A", 1, null).isAlike(report, WINDOW)).isFalse();
    // Two lost items are two problems, however alike they look.
    assertThat(lost("Um casaco").isAlike(lost("Um casaco"), WINDOW)).isFalse();
  }

  @Test
  void aGroupIsAlikeWhenAnyOfItsReportsIs() {
    ReportGroup group =
        new ReportGroup(List.of(queue("Porta A", 50, null), queue("Porta A", 25, null)));

    assertThat(group.isAlike(queue("Porta A", 0, null), WINDOW)).isTrue();
    assertThat(group.isAlike(queue("Porta C", 0, null), WINDOW)).isFalse();
  }

  @Test
  void keepsOnlyAShortSummaryInOneLine() {
    ReportGroup group = new ReportGroup(List.of(queue("Porta A", 0, null)));

    assertThat(new SimilarReports(group, " Fila\n longa ").summary()).isEqualTo("Fila longa");
    for (String summary : new String[] {null, " ", "x".repeat(SimilarReports.MAX_SUMMARY + 1)}) {
      assertThatThrownBy(() -> new SimilarReports(group, summary))
          .isInstanceOf(InvalidAiAnswerException.class);
    }
  }

  @Test
  void aReportIsTheSameByItsId() {
    Report report = queue("Porta A", 0, null);

    assertThat(report)
        .isEqualTo(
            Report.restore(
                report.getId(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                report.getContent(),
                report.getReportedAt()))
        .hasSameHashCodeAs(report.getId())
        .isNotEqualTo(queue("Porta A", 0, null))
        .hasToString("Report[" + report.getId() + ", QUEUE_LENGTH]");
  }
}
