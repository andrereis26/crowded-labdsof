package com.crowded.core.event.domain.model;

import com.crowded.core.shared.domain.exception.RuleViolationException;
import java.time.Duration;

/**
 * How an event asks participants to confirm reports.
 *
 * @param venueRadiusMeters how far from the venue, in meters, a participant may report or confirm
 * @param highConfidenceAnswers how many answers make a report's confidence high
 * @param maxPromptsPerHour how many confirmations one participant is asked for at most, per hour
 */
public record ConfirmationRules(
    int venueRadiusMeters, int highConfidenceAnswers, int maxPromptsPerHour) {

  /** The smallest radius, about what a phone's location is accurate to. */
  static final int MIN_RADIUS = 100;

  /** The largest radius, enough for a public event spread over a whole city. */
  static final int MAX_RADIUS = 50_000;

  /** The rules of an event whose organization has not chosen others. */
  public static final ConfirmationRules DEFAULT = new ConfirmationRules(500, 8, 3);

  /**
   * @throws RuleViolationException when a value is outside its range
   */
  public ConfirmationRules {
    check(
        venueRadiusMeters,
        MIN_RADIUS,
        MAX_RADIUS,
        "VENUE_RADIUS_OUT_OF_RANGE",
        "The venue radius",
        " m");
    check(
        highConfidenceAnswers,
        2,
        50,
        "HIGH_CONFIDENCE_ANSWERS_OUT_OF_RANGE",
        "The answers for high confidence",
        "");
    check(
        maxPromptsPerHour,
        1,
        10,
        "MAX_PROMPTS_OUT_OF_RANGE",
        "The confirmations asked per participant and hour",
        "");
  }

  /**
   * How many participants to ask when a report has {@code answers}: twice the answers still missing
   * for high confidence, since many do not answer; none once there are enough.
   */
  public int promptsToSend(int answers) {
    return Math.max(0, 2 * (highConfidenceAnswers - answers));
  }

  /** How long one participant waits between two prompts, so they get at most the hourly limit. */
  public Duration promptInterval() {
    return Duration.ofHours(1).dividedBy(maxPromptsPerHour);
  }

  private static void check(int value, int min, int max, String code, String what, String unit) {
    if (value < min || value > max) {
      throw new RuleViolationException(
          code, what + " must be between " + min + unit + " and " + max + unit + ".");
    }
  }
}
