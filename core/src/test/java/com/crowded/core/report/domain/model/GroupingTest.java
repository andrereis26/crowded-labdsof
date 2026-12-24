package com.crowded.core.report.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.crowded.core.event.domain.model.ReportCategory;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.DomainException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Reports joining an incident and being split out of it, and how the incident is described. */
class GroupingTest {

  private static final Instant NOW = Instant.parse("2026-12-12T21:00:00Z");
  private static final UUID EVENT = UUID.randomUUID();
  private static final List<ReportCategory> CATEGORIES =
      List.of(
          new ReportCategory("QUEUE_LENGTH", "Fila", false, true),
          new ReportCategory("ON_SITE_PROBLEM", "Problema no recinto", false, false),
          new ReportCategory("LOST_AND_FOUND", "Perdidos e achados", true, false));

  @Test
  void aReportJoinsAnUnresolvedIncidentOnce() {
    Incident incident = incident(IncidentStatus.OPEN);
    Report report = report("ON_SITE_PROBLEM", null, null, null);

    report.join(incident);

    assertThat(report.getIncidentId()).isEqualTo(incident.getId());
    refused(
        () -> report.join(incident(IncidentStatus.OPEN)),
        ConflictException.class,
        "ALREADY_GROUPED");
    assertThat(report.getIncidentId()).isEqualTo(incident.getId());
  }

  @Test
  void aReportNeverJoinsAResolvedIncidentOrOneOfAnotherEvent() {
    Report report = report("ON_SITE_PROBLEM", null, null, null);

    refused(
        () -> report.join(incident(IncidentStatus.RESOLVED)),
        ConflictException.class,
        "INCIDENT_ALREADY_RESOLVED");
    Incident elsewhere =
        Incident.open(
            UUID.randomUUID(), new IncidentSummary("Fila"), GroupingMethod.AI_SIMILARITY, NOW);
    assertThatThrownBy(() -> report.join(elsewhere)).isInstanceOf(IllegalArgumentException.class);
    assertThat(report.getIncidentId()).isNull();
  }

  @Test
  void theAiDescribesAnIncidentOnlyUntilItIsAcknowledged() {
    Incident open =
        Incident.open(EVENT, new IncidentSummary("Fila"), GroupingMethod.CATEGORY_TIME_WINDOW, NOW);
    open.summarizeWithAi(new IncidentSummary("Fila longa na Porta C"));
    assertThat(open.getSummary()).isEqualTo("Fila longa na Porta C");
    assertThat(open.getGroupingMethod()).isEqualTo(GroupingMethod.AI_SIMILARITY);
    assertThat(open.getStatus()).isEqualTo(IncidentStatus.OPEN);
    assertThat(open.getCreatedAt()).isEqualTo(NOW);

    Incident acknowledged = incident(IncidentStatus.ACKNOWLEDGED);
    acknowledged.summarizeWithAi(new IncidentSummary("Outra coisa"));
    assertThat(acknowledged.getSummary()).isEqualTo("Fila longa");
    assertThat(acknowledged.getGroupingMethod()).isEqualTo(GroupingMethod.CATEGORY_TIME_WINDOW);
  }

  @Test
  void splitsReportsIntoAnOpenIncidentOfTheirOwn() {
    Incident incident = incident(IncidentStatus.ACKNOWLEDGED);
    Report stays = report("QUEUE_LENGTH", "Porta C", null, incident);
    Report first = report("QUEUE_LENGTH", "Porta A", null, incident);
    Report second = report("ON_SITE_PROBLEM", null, "Chão molhado", incident);

    Incident separate =
        incident.splitOff(
            List.of(stays, first, second), Set.of(second.getId(), first.getId()), CATEGORIES, NOW);

    assertThat(separate.getSummary()).isEqualTo("Fila: Porta A");
    assertThat(separate.getStatus()).isEqualTo(IncidentStatus.OPEN);
    assertThat(separate.getGroupingMethod()).isEqualTo(GroupingMethod.MANUAL_SPLIT);
    assertThat(separate.getEventId()).isEqualTo(EVENT);
    assertThat(separate.getCreatedAt()).isEqualTo(NOW);
    assertThat(List.of(first, second))
        .allMatch(report -> separate.getId().equals(report.getIncidentId()));
    assertThat(stays.getIncidentId()).isEqualTo(incident.getId());
    assertThat(incident.getStatus()).isEqualTo(IncidentStatus.ACKNOWLEDGED);
  }

  @Test
  void refusesASplitThatMakesNoSenseAndMovesNothing() {
    Incident incident = incident(IncidentStatus.OPEN);
    Report one = report("QUEUE_LENGTH", "Porta C", null, incident);
    Report two = report("QUEUE_LENGTH", "Porta C", null, incident);
    List<Report> all = List.of(one, two);

    refusedSplit(incident, all, Set.of(), "REPORTS_REQUIRED");
    refusedSplit(incident, all, Set.of(UUID.randomUUID()), "REPORT_NOT_IN_INCIDENT");
    refusedSplit(incident, all, Set.of(one.getId(), two.getId()), "SPLIT_LEAVES_NO_REPORTS");
    refused(
        () -> incident(IncidentStatus.RESOLVED).splitOff(all, Set.of(one.getId()), CATEGORIES, NOW),
        ConflictException.class,
        "INCIDENT_ALREADY_RESOLVED");
    assertThat(all).allMatch(report -> incident.getId().equals(report.getIncidentId()));
  }

  @Test
  void describesAnIncidentWithoutAiFromItsReport() {
    assertThat(described("QUEUE_LENGTH", "Porta C", "Está parada")).isEqualTo("Fila: Porta C");
    assertThat(described("ON_SITE_PROBLEM", null, "Chão\n molhado")).isEqualTo("Chão molhado");
    assertThat(described("ON_SITE_PROBLEM", null, null)).isEqualTo("Problema no recinto");
    assertThat(described("ON_SITE_PROBLEM", null, "á".repeat(121)))
        .isEqualTo("á".repeat(119) + "…");
    // What someone lost can say who they are.
    assertThat(described("LOST_AND_FOUND", null, "Carteira da Ana"))
        .isEqualTo("Perdidos e achados");
    Report unknown = report("OTHER", null, null, null);
    assertThatThrownBy(() -> IncidentSummary.describing(unknown, CATEGORIES))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aSummaryIsOneShortText() {
    assertThat(new IncidentSummary("  Fila ").text()).isEqualTo("Fila");
    refused(
        () -> new IncidentSummary(null), RuleViolationException.class, "INCIDENT_SUMMARY_REQUIRED");
    refused(
        () -> new IncidentSummary(" "), RuleViolationException.class, "INCIDENT_SUMMARY_REQUIRED");
    refused(
        () -> new IncidentSummary("x".repeat(IncidentSummary.MAX_LENGTH + 1)),
        RuleViolationException.class,
        "INCIDENT_SUMMARY_TOO_LONG");
  }

  private static String described(String category, String queuePoint, String description) {
    return IncidentSummary.describing(report(category, queuePoint, description, null), CATEGORIES)
        .text();
  }

  private static void refusedSplit(
      Incident incident, List<Report> reports, Set<UUID> chosen, String code) {
    refused(
        () -> incident.splitOff(reports, chosen, CATEGORIES, NOW),
        RuleViolationException.class,
        code);
  }

  private static void refused(Runnable action, Class<? extends DomainException> type, String code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(type, e -> assertThat(e.getCode()).isEqualTo(code));
  }

  private static Incident incident(IncidentStatus status) {
    return Incident.restore(
        UUID.randomUUID(),
        EVENT,
        "Fila longa",
        status,
        GroupingMethod.CATEGORY_TIME_WINDOW,
        NOW.minusSeconds(600),
        null);
  }

  private static Report report(
      String category, String queuePoint, String description, Incident incident) {
    return Report.restore(
        UUID.randomUUID(),
        EVENT,
        UUID.randomUUID(),
        category,
        new ReportDetail(null, queuePoint, null),
        ReportDescription.ofNullable(description),
        NOW,
        true,
        new Confidence(0.5, ConfidenceLevel.MEDIUM, NOW),
        incident == null ? null : incident.getId());
  }
}
