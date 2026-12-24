package com.crowded.core.user.application.service;

import com.crowded.core.audit.application.service.AuditLog;
import com.crowded.core.connection.application.service.ConnectionRemovalService;
import com.crowded.core.report.application.service.ReportAnonymizer;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotAuthenticatedException;
import com.crowded.core.shared.domain.exception.TooManyRequestsException;
import com.crowded.core.shared.domain.exception.UnavailableException;
import com.crowded.core.shared.domain.repository.RateLimiter;
import com.crowded.core.user.application.dto.DeleteAccountCommand;
import com.crowded.core.user.domain.model.UserAccount;
import com.crowded.core.user.domain.repository.PasswordHasher;
import com.crowded.core.user.domain.repository.Sessions;
import com.crowded.core.user.domain.repository.TokenRevocations;
import com.crowded.core.user.domain.repository.UserRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a participant's account with their personal data in every service, in one transaction,
 * and ends their sessions on every device. What they reported and answered stays, without a link to
 * them.
 */
@Service
public class AccountDeletionService {

  private static final Logger log = LoggerFactory.getLogger(AccountDeletionService.class);

  private static final Duration RATE_WINDOW = Duration.ofMinutes(15);

  private final UserRepository users;
  private final PasswordHasher passwords;
  private final ReportAnonymizer reports;
  private final ConnectionRemovalService connections;
  private final TokenRevocations revocations;
  private final Sessions sessions;
  private final RateLimiter limiter;
  private final AuditLog audit;
  private final Clock clock;
  private final MeterRegistry meters;
  private final int attemptsPerUser;

  AccountDeletionService(
      UserRepository users,
      PasswordHasher passwords,
      ReportAnonymizer reports,
      ConnectionRemovalService connections,
      TokenRevocations revocations,
      Sessions sessions,
      RateLimiter limiter,
      AuditLog audit,
      Clock clock,
      MeterRegistry meters,
      @Value("${crowded.rate-limits.account-deletions-per-user:5}") int attemptsPerUser) {
    this.users = users;
    this.passwords = passwords;
    this.reports = reports;
    this.connections = connections;
    this.revocations = revocations;
    this.sessions = sessions;
    this.limiter = limiter;
    this.audit = audit;
    this.clock = clock;
    this.meters = meters;
    this.attemptsPerUser = attemptsPerUser;
  }

  /**
   * Deletes the account for good. The audit log keeps only the id it had and when.
   *
   * @throws NotAuthenticatedException when the account no longer exists
   * @throws NotAllowedException when the account is not a participant's or the password is wrong
   * @throws TooManyRequestsException after too many attempts, so a stolen session cannot guess the
   *     password
   * @throws UnavailableException when the sessions cannot be ended; nothing is deleted then
   */
  @Transactional
  public void delete(DeleteAccountCommand command) {
    UUID userId = command.userId();
    if (!limiter.tryAcquire("account-deletion:" + userId, attemptsPerUser, RATE_WINDOW)) {
      count("rate-limited");
      log.warn("Rate-limited the deletion of account {}", userId);
      throw new TooManyRequestsException(
          "RATE_LIMITED", "Too many attempts. Try again in a few minutes.");
    }
    UserAccount account =
        users
            .lockAccountById(userId)
            .orElseThrow(
                () -> new NotAuthenticatedException("INVALID_TOKEN", "The token names no user."));
    try {
      account.checkCanBeDeleted(passwords.matches(command.password(), account.getPasswordHash()));
    } catch (NotAllowedException e) {
      count("refused");
      log.warn("Refused to delete account {}: {}", userId, e.getCode());
      throw e;
    }

    reports.anonymizeReportsOf(userId);
    connections.endLiveAccessOf(userId);
    users.remove(account);
    // Without an actor: the account that did it no longer exists.
    audit.record(null, null, "ACCOUNT_DELETED", "User", userId, Map.of());
    // Last, so a failure rolls the deletion back with the transaction.
    revocations.revokeIssuedBefore(userId, clock.instant());
    sessions.endAllOf(userId);
    count("deleted");
    log.info("Deleted account {}", userId);
  }

  private void count(String outcome) {
    Counter.builder("crowded.auth.account-deletions")
        .description("Requests to delete an account")
        .tag("outcome", outcome)
        .register(meters)
        .increment();
  }
}
