package com.crowded.core.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.crowded.core.audit.application.service.AuditLog;
import com.crowded.core.connection.application.service.ConnectionRemovalService;
import com.crowded.core.report.application.service.ReportAnonymizer;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotAuthenticatedException;
import com.crowded.core.shared.domain.exception.TooManyRequestsException;
import com.crowded.core.shared.domain.repository.RateLimiter;
import com.crowded.core.user.application.dto.DeleteAccountCommand;
import com.crowded.core.user.domain.model.Email;
import com.crowded.core.user.domain.model.UserAccount;
import com.crowded.core.user.domain.repository.PasswordHasher;
import com.crowded.core.user.domain.repository.Sessions;
import com.crowded.core.user.domain.repository.TokenRevocations;
import com.crowded.core.user.domain.repository.UserRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AccountDeletionServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");

  private final UserRepository users = mock(UserRepository.class);
  private final PasswordHasher passwords = mock(PasswordHasher.class);
  private final ReportAnonymizer reports = mock(ReportAnonymizer.class);
  private final ConnectionRemovalService connections = mock(ConnectionRemovalService.class);
  private final TokenRevocations revocations = mock(TokenRevocations.class);
  private final Sessions sessions = mock(Sessions.class);
  private final RateLimiter limiter = mock(RateLimiter.class);
  private final AuditLog audit = mock(AuditLog.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final AccountDeletionService service =
      new AccountDeletionService(
          users,
          passwords,
          reports,
          connections,
          revocations,
          sessions,
          limiter,
          audit,
          Clock.fixed(NOW, ZoneOffset.UTC),
          meters,
          5);

  private final UserAccount ana =
      UserAccount.registerParticipant(new Email("ana@crowded.test"), "hash", NOW);

  @BeforeEach
  void anaHasAnAccount() {
    when(limiter.tryAcquire(anyString(), anyInt(), any())).thenReturn(true);
    when(users.lockAccountById(ana.getId())).thenReturn(Optional.of(ana));
    when(passwords.matches("certa", "hash")).thenReturn(true); // ggignore
  }

  @Test
  void deletesTheAccountAuditsItAndThenEndsEverySession() {
    service.delete(new DeleteAccountCommand(ana.getId(), "certa")); // ggignore

    var order = inOrder(reports, connections, users, audit, revocations, sessions);
    // While the reports and connections still name the user.
    order.verify(reports).anonymizeReportsOf(ana.getId());
    order.verify(connections).endLiveAccessOf(ana.getId());
    order.verify(users).remove(ana);
    order.verify(audit).record(null, null, "ACCOUNT_DELETED", "User", ana.getId(), Map.of());
    order.verify(revocations).revokeIssuedBefore(ana.getId(), NOW);
    order.verify(sessions).endAllOf(ana.getId());
    assertThat(count("deleted")).isEqualTo(1);
  }

  @Test
  void keepsEverythingWhenThePasswordIsWrong() {
    assertThatThrownBy(
            () -> service.delete(new DeleteAccountCommand(ana.getId(), "errada"))) // ggignore
        .isInstanceOfSatisfying(
            NotAllowedException.class, e -> assertThat(e.getCode()).isEqualTo("WRONG_PASSWORD"));

    verify(users, never()).remove(any());
    verifyNoInteractions(reports, connections, audit, revocations, sessions);
    assertThat(count("refused")).isEqualTo(1);
  }

  @Test
  void limitsHowOftenASessionMayTryPasswords() {
    when(limiter.tryAcquire(eq("account-deletion:" + ana.getId()), eq(5), any())).thenReturn(false);

    assertThatThrownBy(
            () -> service.delete(new DeleteAccountCommand(ana.getId(), "certa"))) // ggignore
        .isInstanceOf(TooManyRequestsException.class);

    verifyNoInteractions(users, passwords);
    assertThat(count("rate-limited")).isEqualTo(1);
  }

  @Test
  void refusesATokenWhoseAccountIsGone() {
    assertThatThrownBy(
            () -> service.delete(new DeleteAccountCommand(UUID.randomUUID(), "certa"))) // ggignore
        .isInstanceOf(NotAuthenticatedException.class);
  }

  @Test
  void neverPrintsThePassword() {
    assertThat(new DeleteAccountCommand(ana.getId(), "certa").toString()) // ggignore
        .doesNotContain("certa"); // ggignore
  }

  private double count(String outcome) {
    return meters.get("crowded.auth.account-deletions").tag("outcome", outcome).counter().count();
  }
}
