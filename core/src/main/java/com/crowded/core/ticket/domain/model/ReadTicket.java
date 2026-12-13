package com.crowded.core.ticket.domain.model;

import com.crowded.core.shared.domain.exception.RuleViolationException;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A ticket file as read locally, without AI: the decoded QR code, which is the ticket's entry code,
 * the text printed on the ticket (taken from the PDF, or read from an image by OCR) and how the
 * participant gave the file. The entry code is a credential, so it is never printed and never sent
 * to the AI.
 */
public record ReadTicket(String entryCode, String text, ImportMethod method) {

  /** What replaces each value removed from the text sent to the AI. */
  public static final String REMOVED = "[REMOVIDO]";

  private static final Pattern EMAIL =
      Pattern.compile("[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}-]+(?:\\.[\\p{L}\\p{N}-]+)+");

  // Portuguese tax numbers (NIF) have nine digits, sometimes written in groups of three.
  private static final Pattern TAX_NUMBER =
      Pattern.compile("(?<!\\d)\\d{3} ?\\d{3} ?\\d{3}(?!\\d)");

  // The holder's name, email and tax number follow a label: the label stays, the value goes, even
  // when OCR misread the value so that no pattern above matches it ("joana&exemplo.pt").
  private static final Pattern LABELLED_PERSONAL_DATA =
      Pattern.compile(
          "(?im)^(\\h*(?:nome|titular|name|e-?mail|nif|nipc|contribuinte)\\h*[:\\-]\\h*)\\S.*$",
          Pattern.UNICODE_CASE);

  // A run of letters and digits joined by the marks codes are printed with, such as A1B2-C3D4.
  private static final Pattern CODE_LIKE =
      Pattern.compile("[\\p{L}\\p{N}]+(?:[-./_:][\\p{L}\\p{N}]+)*");

  // Shorter entry codes are only removed when printed exactly, or ordinary words would go.
  private static final int CLOSE_MATCH_MIN_LENGTH = 8;

  /**
   * @throws IllegalArgumentException when there is no entry code: a ticket without a QR code is not
   *     read at all
   */
  public ReadTicket {
    if (entryCode == null || entryCode.isBlank()) {
      throw new IllegalArgumentException("A read ticket has its QR code");
    }
    text = text == null ? "" : text;
    Objects.requireNonNull(method, "method");
  }

  /** The refusal of a file that is not a readable ticket with a QR code; nothing is stored. */
  public static RuleViolationException noQrCode() {
    return new RuleViolationException(
        "QR_CODE_NOT_FOUND", "The file has no readable ticket QR code.");
  }

  /**
   * The ticket's text without personal data and without the entry code, the only part of a ticket
   * that may be sent to the AI: email addresses, tax numbers and the holder's name are removed, and
   * so is whatever follows a name, email or tax number label.
   */
  public String textWithoutPersonalData() {
    String redacted = withoutEntryCode(text.replace(entryCode, REMOVED));
    redacted = EMAIL.matcher(redacted).replaceAll(REMOVED);
    redacted = TAX_NUMBER.matcher(redacted).replaceAll(REMOVED);
    return LABELLED_PERSONAL_DATA
        .matcher(redacted)
        .replaceAll(match -> Matcher.quoteReplacement(match.group(1) + REMOVED));
  }

  /**
   * {@code source} without the runs that are the entry code as OCR may have misread it: letters
   * taken for digits (O and 0, I and 1), and one wrong, missing or extra character in each eight.
   */
  private String withoutEntryCode(String source) {
    String code = comparable(entryCode);
    if (code.length() < CLOSE_MATCH_MIN_LENGTH) {
      return source;
    }
    int allowed = code.length() / CLOSE_MATCH_MIN_LENGTH;
    return CODE_LIKE
        .matcher(source)
        .replaceAll(
            run ->
                Matcher.quoteReplacement(
                    closestDistance(code, comparable(run.group())) <= allowed
                        ? REMOVED
                        : run.group()));
  }

  /**
   * {@code value} in capitals, without marks, with the letters OCR confuses with digits as digits.
   */
  private static String comparable(String value) {
    StringBuilder out = new StringBuilder(value.length());
    value
        .toUpperCase(Locale.ROOT)
        .codePoints()
        .filter(Character::isLetterOrDigit)
        .map(
            c ->
                switch (c) {
                  case 'O', 'Q', 'D' -> '0';
                  case 'I', 'L' -> '1';
                  case 'Z' -> '2';
                  case 'S' -> '5';
                  case 'B' -> '8';
                  default -> c;
                })
        .forEach(out::appendCodePoint);
    return out.toString();
  }

  /** The fewest edits that turn {@code code} into some part of {@code run}. */
  private static int closestDistance(String code, String run) {
    int[] previous = new int[run.length() + 1];
    int[] current = new int[run.length() + 1];
    for (int i = 1; i <= code.length(); i++) {
      current[0] = i;
      for (int j = 1; j <= run.length(); j++) {
        int replace = previous[j - 1] + (code.charAt(i - 1) == run.charAt(j - 1) ? 0 : 1);
        current[j] = Math.min(replace, Math.min(previous[j], current[j - 1]) + 1);
      }
      int[] swap = previous;
      previous = current;
      current = swap;
    }
    int best = Integer.MAX_VALUE;
    for (int distance : previous) {
      best = Math.min(best, distance);
    }
    return best;
  }

  @Override
  public String toString() {
    return "ReadTicket[entryCode=<hidden>, textLength=" + text.length() + "]";
  }
}
