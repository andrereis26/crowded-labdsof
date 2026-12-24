package com.crowded.jobs.report.application.service;

import static com.crowded.jobs.report.TestReports.EVENT;
import static com.crowded.jobs.report.TestReports.NOW;
import static com.crowded.jobs.report.TestReports.lost;
import static com.crowded.jobs.report.TestReports.problem;
import static com.crowded.jobs.report.TestReports.queue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.crowded.jobs.report.application.dto.GroupReportCommand;
import com.crowded.jobs.report.domain.exception.AiUnavailableException;
import com.crowded.jobs.report.domain.exception.InvalidAiAnswerException;
import com.crowded.jobs.report.domain.model.GroupedReports;
import com.crowded.jobs.report.domain.model.GroupingMethod;
import com.crowded.jobs.report.domain.model.Report;
import com.crowded.jobs.report.domain.model.ReportGroup;
import com.crowded.jobs.report.domain.model.ReportsGrouped;
import com.crowded.jobs.report.domain.model.SimilarReports;
import com.crowded.jobs.report.domain.repository.AiBudget;
import com.crowded.jobs.report.domain.repository.GroupingResults;
import com.crowded.jobs.report.domain.repository.ReportRepository;
import com.crowded.jobs.report.domain.repository.SimilarReportFinder;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ReportGroupingTest {

  private static final Duration WINDOW = Duration.ofMinutes(30);
  private static final UUID MESSAGE = UUID.randomUUID();

  private final ReportRepository reports = mock(ReportRepository.class);
  private final SimilarReportFinder ai = mock(SimilarReportFinder.class);
  private final AiBudget budget = mock(AiBudget.class);
  private final GroupingResults results = mock(GroupingResults.class);
  private final Clock clock = mock(Clock.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final ReportGrouping grouping =
      new ReportGrouping(reports, ai, budget, results, WINDOW, clock, meters);

  private final Report report = queue("Porta A", 0, null);

  @BeforeEach
  void theAiMayBeAsked() {
    when(clock.instant()).thenReturn(NOW);
    when(budget.tryTake(EVENT)).thenReturn(true);
  }

  @Test
  void joinsTheIncidentTheAiFindsSimilarWithItsSummary() {
    Report other = problem("Ninguém avança na entrada A", 5, UUID.randomUUID());
    given(report, other);
    when(ai.find(eq(report), any()))
        .thenReturn(
            Optional.of(new SimilarReports(new ReportGroup(List.of(other)), "Fila na Porta A")));

    assertThat(group(report))
        .isEqualTo(
            new ReportsGrouped(
                MESSAGE,
                EVENT,
                GroupingMethod.AI_SIMILARITY,
                List.of(
                    new GroupedReports(
                        List.of(other.getId(), report.getId()), "Fila na Porta A"))));
    assertDecided("ai", "grouped");
  }

  @Test
  void leavesAReportTheAiIsNotSureAboutAlone() {
    // The rules would group them: an unsure AI is not an unavailable one.
    given(report, queue("Porta A", 5, null));
    when(ai.find(any(), any())).thenReturn(Optional.empty());

    assertAlone(group(report));
    assertDecided("ai", "alone");
  }

  @Test
  void groupsByRulesWhenTheAiIsUnavailableAndDoesNotAskItAgainForAMinute() {
    Report other = queue("Porta A", 5, UUID.randomUUID());
    given(report, queue("Porta B", 1, null), other);
    when(ai.find(any(), any())).thenThrow(new AiUnavailableException("down", null));

    assertByRulesWith(other, group(report));
    when(clock.instant()).thenReturn(NOW.plusSeconds(59));
    assertByRulesWith(other, group(report));
    verify(ai, times(1)).find(any(), any());

    when(clock.instant()).thenReturn(NOW.plusSeconds(60));
    group(report);
    verify(ai, times(2)).find(any(), any());
    assertDecided("rules", "grouped");
  }

  @Test
  void discardsAnInvalidAnswerAndKeepsAskingTheAi() {
    Report other = queue("Porta A", 5, null);
    given(report, other);
    when(ai.find(any(), any())).thenThrow(new InvalidAiAnswerException("not JSON"));

    assertByRulesWith(other, group(report));
    group(report);

    verify(ai, times(2)).find(any(), any());
  }

  @Test
  void groupsByRulesWhenTheEventUsedItsAiRequests() {
    Report other = queue("Porta A", 5, null);
    given(report, other);
    when(budget.tryTake(EVENT)).thenReturn(false);

    assertByRulesWith(other, group(report));
    verifyNoInteractions(ai);
  }

  @Test
  void isAloneWhenTheRulesFindNothingAlike() {
    given(report, queue("Porta B", 5, null));
    when(budget.tryTake(EVENT)).thenReturn(false);

    assertAlone(group(report));
  }

  @Test
  void doesNotAskTheAiWithNothingToCompareOrAboutAPersonalReport() {
    given(report);
    assertAlone(group(report));

    Report wallet = lost("Perdi a carteira");
    given(wallet, queue("Porta A", 1, null));
    assertAlone(group(wallet));

    verifyNoInteractions(ai, budget);
  }

  @Test
  void comparesWithTheMostRecentIncidentsOnly() {
    Report[] many =
        IntStream.range(0, 15).mapToObj(i -> queue("Fila " + i, i, null)).toArray(Report[]::new);
    given(report, many);
    when(ai.find(any(), any())).thenReturn(Optional.empty());

    group(report);

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<ReportGroup>> asked = ArgumentCaptor.forClass(List.class);
    verify(ai).find(eq(report), asked.capture());
    assertThat(asked.getValue())
        .hasSize(ReportGrouping.MAX_CANDIDATES)
        .startsWith(new ReportGroup(List.of(many[0])));
  }

  @Test
  void ignoresAReportThatIsGoneOrAlreadyGrouped() {
    grouping.group(new GroupReportCommand(MESSAGE, EVENT, UUID.randomUUID()));
    Report grouped = queue("Porta A", 0, UUID.randomUUID());
    given(grouped);
    grouping.group(new GroupReportCommand(MESSAGE, EVENT, grouped.getId()));

    verifyNoInteractions(results, ai);
  }

  @Test
  void failsWhenTheResultIsNotPublishedSoTheMessageIsRetried() {
    given(report);
    doThrow(new IllegalStateException("not confirmed")).when(results).publish(any());

    GroupReportCommand command = new GroupReportCommand(MESSAGE, EVENT, report.getId());
    assertThatThrownBy(() -> grouping.group(command)).isInstanceOf(IllegalStateException.class);
  }

  private void given(Report found, Report... around) {
    when(reports.findById(found.getId())).thenReturn(Optional.of(found));
    when(reports.findAround(found, WINDOW)).thenReturn(List.of(around));
  }

  private ReportsGrouped group(Report found) {
    grouping.group(new GroupReportCommand(MESSAGE, EVENT, found.getId()));
    ArgumentCaptor<ReportsGrouped> published = ArgumentCaptor.forClass(ReportsGrouped.class);
    verify(results, atLeastOnce()).publish(published.capture());
    return published.getValue();
  }

  private static void assertAlone(ReportsGrouped result) {
    assertThat(result.groupingMethod()).isEqualTo(GroupingMethod.CATEGORY_TIME_WINDOW);
    assertThat(result.groups().getFirst().reportIds()).hasSize(1);
    assertThat(result.groups().getFirst().summary()).isNull();
  }

  private void assertByRulesWith(Report other, ReportsGrouped result) {
    assertThat(result.groupingMethod()).isEqualTo(GroupingMethod.CATEGORY_TIME_WINDOW);
    assertThat(result.groups())
        .containsExactly(new GroupedReports(List.of(other.getId(), report.getId()), null));
  }

  private void assertDecided(String by, String outcome) {
    assertThat(
            meters
                .get("crowded.grouping.decisions")
                .tags("by", by, "outcome", outcome)
                .counter()
                .count())
        .isPositive();
  }
}
