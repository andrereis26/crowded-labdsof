package com.crowded.core.event.domain.model;

import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import com.crowded.core.user.domain.model.User;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A survey an organization published on its event's page for the participants connected to it: a
 * confirmation, a multiple-choice question or a call for ideas. Only {@link Event#publishSurvey}
 * creates one; it never changes afterwards, and takes answers until it closes.
 */
public final class EventSurvey {

  /** The most options a participant chooses from. */
  public static final int MAX_OPTIONS = 6;

  /** The longest idea, in characters. */
  public static final int MAX_IDEA_LENGTH = 500;

  private final UUID id;
  private final UUID eventId;
  private final SurveyType type;
  private final SurveyQuestion question;
  private final SurveyOptions options;
  private final boolean urgent;
  private final Instant publishedAt;
  private final Instant closesAt;

  private EventSurvey(
      UUID id,
      UUID eventId,
      SurveyType type,
      SurveyQuestion question,
      SurveyOptions options,
      boolean urgent,
      Instant publishedAt,
      Instant closesAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.type = Objects.requireNonNull(type, "type");
    this.question = Objects.requireNonNull(question, "question");
    this.options = Objects.requireNonNull(options, "options");
    this.urgent = urgent;
    this.publishedAt = Objects.requireNonNull(publishedAt, "publishedAt");
    this.closesAt = closesAt;
  }

  /**
   * The survey the organization publishes now on {@code eventId}'s page.
   *
   * @param options what participants choose from; none for a call for ideas
   * @param closesAt when it stops taking answers; null to keep it open
   * @throws RuleViolationException when the type or the question is missing, the options do not
   *     suit the type, or it closes before now
   */
  static EventSurvey publish(
      UUID eventId,
      SurveyType type,
      String text,
      List<String> options,
      boolean urgent,
      Instant closesAt,
      Instant now) {
    if (type == null) {
      throw new RuleViolationException("SURVEY_TYPE_REQUIRED", "Choose the survey's type.");
    }
    SurveyQuestion question = new SurveyQuestion(text);
    SurveyOptions choices = new SurveyOptions(options);
    int count = choices.labels().size();
    if (!type.hasOptions() && count > 0) {
      throw new RuleViolationException(
          "SURVEY_OPTIONS_NOT_APPLICABLE", "A call for ideas is answered in free text.");
    }
    if (type.hasOptions() && count < 2) {
      throw new RuleViolationException("SURVEY_OPTIONS_REQUIRED", "Write at least two options.");
    }
    if (count > MAX_OPTIONS) {
      throw new RuleViolationException(
          "SURVEY_OPTIONS_TOO_MANY", "Write at most " + MAX_OPTIONS + " options.");
    }
    if (closesAt != null && !closesAt.isAfter(now)) {
      throw new RuleViolationException(
          "SURVEY_CLOSES_IN_PAST", "Choose a deadline that has not passed.");
    }
    return new EventSurvey(
        UUID.randomUUID(), eventId, type, question, choices, urgent, now, closesAt);
  }

  /** A stored survey, as the persistence mapper reads it. */
  public static EventSurvey restore(
      UUID id,
      UUID eventId,
      SurveyType type,
      String text,
      List<String> options,
      boolean urgent,
      Instant publishedAt,
      Instant closesAt) {
    return new EventSurvey(
        id,
        eventId,
        type,
        new SurveyQuestion(text),
        new SurveyOptions(options),
        urgent,
        publishedAt,
        closesAt);
  }

  /**
   * Whether participants are notified of it: only an urgent survey is, so the others wait on the
   * event's page without disturbing anyone.
   */
  public boolean notifiesParticipants() {
    return urgent;
  }

  /** Whether it still takes answers at {@code now}. */
  public boolean isOpenAt(Instant now) {
    return closesAt == null || now.isBefore(closesAt);
  }

  /**
   * The answer {@code respondent} gives now, which replaces any earlier one of theirs. Whether they
   * are connected to the event is checked before, as for its page.
   *
   * @throws NotAllowedException when {@code respondent} is not a participant
   * @throws ConflictException when the survey has closed
   * @throws RuleViolationException when the answer is blank, is not one of the options, or is an
   *     idea that is too long
   */
  public SurveyResponse answer(User respondent, String answer, Instant now) {
    if (!respondent.isParticipant()) {
      throw new NotAllowedException(
          "NOT_CONNECTED", "Only participants connected to this event can answer.");
    }
    if (!isOpenAt(now)) {
      throw new ConflictException("SURVEY_CLOSED", "This survey no longer takes answers.");
    }
    String text = answer == null ? "" : answer.strip();
    if (text.isEmpty()) {
      throw new RuleViolationException("SURVEY_ANSWER_REQUIRED", "Choose or write an answer.");
    }
    if (type.hasOptions() && !options.includes(text)) {
      throw new RuleViolationException(
          "SURVEY_ANSWER_INVALID", "Choose one of the survey's options.");
    }
    if (!type.hasOptions() && text.length() > MAX_IDEA_LENGTH) {
      throw new RuleViolationException(
          "SURVEY_ANSWER_TOO_LONG", "An idea has at most " + MAX_IDEA_LENGTH + " characters.");
    }
    return new SurveyResponse(id, respondent.getId(), text, now);
  }

  /**
   * What the organization sees of {@code answers}, the newest first: how many chose each option, or
   * the ideas. An answer that is no option is only counted in the total.
   */
  public SurveyResults results(List<String> answers) {
    if (!type.hasOptions()) {
      return new SurveyResults(answers.size(), List.of(), answers);
    }
    List<Integer> counts =
        options.labels().stream()
            .map(option -> (int) answers.stream().filter(option::equals).count())
            .toList();
    return new SurveyResults(answers.size(), counts, List.of());
  }

  public UUID getId() {
    return id;
  }

  public UUID getEventId() {
    return eventId;
  }

  public SurveyType getType() {
    return type;
  }

  public String getText() {
    return question.text();
  }

  public List<String> getOptions() {
    return options.labels();
  }

  public boolean isUrgent() {
    return urgent;
  }

  public Instant getPublishedAt() {
    return publishedAt;
  }

  /** When it stops taking answers; null while it stays open. */
  public Instant getClosesAt() {
    return closesAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof EventSurvey survey && id.equals(survey.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "EventSurvey[" + id + ", " + type + "]";
  }
}
