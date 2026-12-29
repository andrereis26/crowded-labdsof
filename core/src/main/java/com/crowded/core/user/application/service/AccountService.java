package com.crowded.core.user.application.service;

import com.crowded.core.organization.domain.model.Organization;
import com.crowded.core.organization.domain.repository.OrganizationRepository;
import com.crowded.core.shared.domain.exception.NotAuthenticatedException;
import com.crowded.core.user.application.dto.AccountOverview;
import com.crowded.core.user.domain.model.LocationConsent;
import com.crowded.core.user.domain.model.UserAccount;
import com.crowded.core.user.domain.repository.UserRepository;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The signed-in user's own account, which the apps read at start-up. */
@Service
public class AccountService {

  private static final Logger log = LoggerFactory.getLogger(AccountService.class);

  private final UserRepository users;
  private final OrganizationRepository organizations;
  private final Clock clock;

  AccountService(UserRepository users, OrganizationRepository organizations, Clock clock) {
    this.users = users;
    this.organizations = organizations;
    this.clock = clock;
  }

  /**
   * @throws NotAuthenticatedException when the account no longer exists
   */
  @Transactional(readOnly = true)
  public AccountOverview current(UUID userId) {
    UserAccount account = account(userId);
    LocationConsent consent = account.getLocationConsent();
    return new AccountOverview(
        account.getId(),
        account.getEmail().value(),
        account.getName(),
        account.getRole(),
        account.getOrganizationId(),
        organizationName(account.getOrganizationId()),
        consent == null ? null : consent.granted());
  }

  /**
   * Grants or withdraws the participant's location consent, and returns whether it is granted.
   *
   * @throws NotAuthenticatedException when the account no longer exists
   * @throws com.crowded.core.shared.domain.exception.NotAllowedException when it is not a
   *     participant's
   */
  @Transactional
  public boolean changeLocationConsent(UUID userId, boolean granted) {
    UserAccount account = account(userId);
    if (granted) {
      account.grantLocationConsent(clock.instant());
    } else {
      account.withdrawLocationConsent(clock.instant());
    }
    users.saveLocationConsent(account);
    log.info("User {} {} location consent", userId, granted ? "granted" : "withdrew");
    return account.hasLocationConsent();
  }

  private String organizationName(UUID organizationId) {
    if (organizationId == null) {
      return null;
    }
    return organizations.findById(organizationId).map(Organization::getName).orElse(null);
  }

  private UserAccount account(UUID userId) {
    return users
        .findAccountById(userId)
        .orElseThrow(
            () -> new NotAuthenticatedException("INVALID_TOKEN", "The token names no user."));
  }
}
