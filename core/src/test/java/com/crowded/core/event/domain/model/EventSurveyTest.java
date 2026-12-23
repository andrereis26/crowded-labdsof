package com.crowded.core.event.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import com.crowded.core.user.domain.model.Role;
import com.crowded.core.user.domain.model.User;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** The surveys an organization publishes on its event's page, and their answers. */
class EventSurveyTest {

  private static final Instant NOW = Instant.parse("2026-11-20T21:00:00Z");
  private static final UUID ORGANIZATION = UUID.randomUUID();
  private static final User PARTICIPANT =
      User.restore(UUID.randomUUID(), null, Role.PARTICIPANT, true);

  private final Event event = event(EventStatus.ONGOING);

  @Test
  void publishesTheSurveyOfTheEventNowWithItsTextAndOptionsStrippedInOrder() {
    EventSurvey survey =
        event.publishSurvey(
            SurveyType.CHOICE,
            "  Onde queres um novo bar?\n",
            List.of(" Junto ao palco ", "Entrada Norte"),
            true,
            NOW.plusSeconds(3600),
            NOW);

    assertThat(survey.getEventId()).isEqualTo(event.getId());
    assertThat(survey.getType()).isEqualTo(SurveyType.CHOICE);
    assertThat(survey.getText()).isEqualTo("Onde queres um novo bar?");
    assertThat(survey.getOptions()).containsExactly("Junto ao palco", "Entrada Norte");
    assertThat(survey.isUrgent()).isTrue();
    assertThat(survey.getPublishedAt()).isEqualTo(NOW);
    assertThat(survey.getClosesAt()).isEqualTo(NOW.plusSeconds(3600));
    assertThat(survey).isNotEqualTo(choice());
  }

  @Test
  void onlyAnUrgentSurveyNotifiesParticipants() {
    assertThat(choice().notifiesParticipants()).isFalse();
    assertThat(
            event
                .publishSurvey(SurveyType.IDEA, "Ideias?", List.of(), true, null, NOW)
                .notifiesParticipants())
        .isTrue();
  }

  @Test
  void aCallForIdeasHasNoOptions() {
    assertThat(event.publishSurvey(SurveyType.IDEA, "Ideias?", null, false, null, NOW).getOptions())
        .isEmpty();
    assertRefused(
        () -> event.publishSurvey(SurveyType.IDEA, "Ideias?", List.of("A", "B"), false, null, NOW),
        "SURVEY_OPTIONS_NOT_APPLICABLE");
  }

  @ParameterizedTest
  @EnumSource(
      value = SurveyType.class,
      names = {"CONFIRMATION", "CHOICE"})
  void aSurveyWithOptionsHasTwoToSix(SurveyType type) {
    assertRefused(
        () -> event.publishSurvey(type, "Pergunta?", List.of("Sim"), false, null, NOW),
        "SURVEY_OPTIONS_REQUIRED");
    assertRefused(
        () -> event.publishSurvey(type, "Pergunta?", options(7), false, null, NOW),
        "SURVEY_OPTIONS_TOO_MANY");
    assertThat(event.publishSurvey(type, "Pergunta?", options(6), false, null, NOW).getOptions())
        .hasSize(6);
  }

  @Test
  void refusesARepeatedBlankOrLongOption() {
    assertRefused(() -> publish(List.of("Sim", " sim ")), "SURVEY_OPTION_REPEATED");
    assertRefused(() -> publish(List.of("Sim", "  ")), "SURVEY_OPTION_INVALID");
    assertRefused(() -> publish(Arrays.asList("Sim", null)), "SURVEY_OPTION_INVALID");
    assertRefused(() -> publish(List.of("Sim", "x".repeat(81))), "SURVEY_OPTION_INVALID");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"   "})
  void refusesAMissingQuestion(String text) {
    assertRefused(
        () ->
            event.publishSurvey(
                SurveyType.CONFIRMATION, text, List.of("Sim", "Não"), false, null, NOW),
        "SURVEY_TEXT_REQUIRED");
  }

  @Test
  void refusesATooLongQuestionAMissingTypeAndADeadlineThatPassed() {
    assertRefused(
        () -> event.publishSurvey(SurveyType.IDEA, "x".repeat(301), null, false, null, NOW),
        "SURVEY_TEXT_TOO_LONG");
    assertRefused(
        () -> event.publishSurvey(null, "Pergunta?", null, false, null, NOW),
        "SURVEY_TYPE_REQUIRED");
    assertRefused(
        () -> event.publishSurvey(SurveyType.IDEA, "Ideias?", null, false, NOW, NOW),
        "SURVEY_CLOSES_IN_PAST");
  }

  @ParameterizedTest
  @EnumSource(
      value = EventStatus.class,
      names = {"CANCELLED", "ENDED"})
  void aCancelledOrEndedEventTakesNoSurvey(EventStatus status) {
    assertThatThrownBy(
            () -> event(status).publishSurvey(SurveyType.IDEA, "Ideias?", null, false, null, NOW))
        .isInstanceOf(ConflictException.class)
        .hasFieldOrPropertyWithValue("code", "EVENT_CLOSED");
  }

  @Test
  void aParticipantAnswersWithOneOfTheOptions() {
    SurveyResponse response = choice().answer(PARTICIPANT, " Entrada Norte ", NOW);

    assertThat(response.userId()).isEqualTo(PARTICIPANT.getId());
    assertThat(response.answer()).isEqualTo("Entrada Norte");
    assertThat(response.respondedAt()).isEqualTo(NOW);
    assertRefused(() -> choice().answer(PARTICIPANT, "Bar novo", NOW), "SURVEY_ANSWER_INVALID");
    assertRefused(() -> choice().answer(PARTICIPANT, " ", NOW), "SURVEY_ANSWER_REQUIRED");
    assertRefused(() -> choice().answer(PARTICIPANT, null, NOW), "SURVEY_ANSWER_REQUIRED");
  }

  @Test
  void anIdeaIsFreeTextUpToFiveHundredCharacters() {
    EventSurvey ideas = event.publishSurvey(SurveyType.IDEA, "Ideias?", null, false, null, NOW);

    assertThat(ideas.answer(PARTICIPANT, "x".repeat(500), NOW).answer()).hasSize(500);
    assertRefused(() -> ideas.answer(PARTICIPANT, "x".repeat(501), NOW), "SURVEY_ANSWER_TOO_LONG");
  }

  @Test
  void onlyAParticipantAnswers() {
    User member = User.restore(UUID.randomUUID(), ORGANIZATION, Role.ORGANIZATION_MEMBER, true);
    User deactivated = User.restore(UUID.randomUUID(), null, Role.PARTICIPANT, false);

    for (User user : List.of(member, deactivated)) {
      assertThatThrownBy(() -> choice().answer(user, "Entrada Norte", NOW))
          .isInstanceOf(NotAllowedException.class)
          .hasFieldOrPropertyWithValue("code", "NOT_CONNECTED");
    }
  }

  @Test
  void takesAnswersUntilItCloses() {
    EventSurvey survey =
        event.publishSurvey(
            SurveyType.CONFIRMATION,
            "A Porta B continua fechada?",
            List.of("Sim", "Não"),
            true,
            NOW.plusSeconds(60),
            NOW);

    assertThat(survey.isOpenAt(NOW.plusSeconds(59))).isTrue();
    assertThat(survey.isOpenAt(NOW.plusSeconds(60))).isFalse();
    assertThat(choice().isOpenAt(NOW.plusSeconds(1_000_000))).isTrue();
    assertThatThrownBy(() -> survey.answer(PARTICIPANT, "Sim", NOW.plusSeconds(60)))
        .isInstanceOf(ConflictException.class)
        .hasFieldOrPropertyWithValue("code", "SURVEY_CLOSED");
  }

  @Test
  void countsTheAnswersOfEachOptionInOrder() {
    SurveyResults results =
        choice().results(List.of("Entrada Norte", "Junto ao palco", "Entrada Norte", "Outro"));

    assertThat(results.responses()).isEqualTo(4);
    assertThat(results.counts()).containsExactly(1, 2);
    assertThat(results.ideas()).isEmpty();
  }

  @Test
  void listsTheIdeasAsWritten() {
    SurveyResults results =
        event
            .publishSurvey(SurveyType.IDEA, "Ideias?", null, false, null, NOW)
            .results(List.of("Mais casas de banho", "Mais água"));

    assertThat(results.responses()).isEqualTo(2);
    assertThat(results.counts()).isEmpty();
    assertThat(results.ideas()).containsExactly("Mais casas de banho", "Mais água");
  }

  @Test
  void restoresAStoredSurvey() {
    UUID id = UUID.randomUUID();

    EventSurvey survey =
        EventSurvey.restore(
            id, event.getId(), SurveyType.IDEA, "Ideias?", List.of(), false, NOW, null);

    assertThat(survey.getId()).isEqualTo(id);
    assertThat(survey.getClosesAt()).isNull();
    assertThat(survey)
        .isEqualTo(
            EventSurvey.restore(
                id, event.getId(), SurveyType.IDEA, "Outra?", List.of(), true, NOW, null));
    assertThat(survey).hasSameHashCodeAs(id).hasToString("EventSurvey[" + id + ", IDEA]");
  }

  private EventSurvey choice() {
    return publish(List.of("Junto ao palco", "Entrada Norte"));
  }

  private EventSurvey publish(List<String> options) {
    return event.publishSurvey(SurveyType.CHOICE, "Onde?", options, false, null, NOW);
  }

  private static List<String> options(int count) {
    return IntStream.rangeClosed(1, count).mapToObj(n -> "Opção " + n).toList();
  }

  private static void assertRefused(ThrowingCallable call, String code) {
    assertThatThrownBy(call)
        .isInstanceOf(RuleViolationException.class)
        .hasFieldOrPropertyWithValue("code", code);
  }

  private static Event event(EventStatus status) {
    return StoredEvents.restore(
        UUID.randomUUID(),
        ORGANIZATION,
        new EventState(
            status,
            new Schedule(NOW.minusSeconds(3600), null, NOW.plusSeconds(7200)),
            new Venue("Coliseu", "Porto", null)));
  }
}
