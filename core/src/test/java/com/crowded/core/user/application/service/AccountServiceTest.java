package com.crowded.core.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.crowded.core.organization.domain.model.Organization;
import com.crowded.core.organization.domain.repository.OrganizationRepository;
import com.crowded.core.shared.domain.exception.NotAuthenticatedException;
import com.crowded.core.user.application.dto.AccountOverview;
import com.crowded.core.user.domain.model.Email;
import com.crowded.core.user.domain.model.Role;
import com.crowded.core.user.domain.model.UserAccount;
import com.crowded.core.user.domain.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-20T10:00:00Z");

  private final UserRepository users = mock(UserRepository.class);
  private final OrganizationRepository organizations = mock(OrganizationRepository.class);
  private final AccountService service =
      new AccountService(users, organizations, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void readsTheSignedInMembersAccount() {
    Organization organization = Organization.create("Ribeira Live", UUID.randomUUID(), NOW);
    when(organizations.findById(organization.getId())).thenReturn(Optional.of(organization));
    UserAccount member =
        UserAccount.addMember(
            organization.getId(), "Rita", new Email("rita@ribeira.pt"), "hash", Instant.now());
    when(users.findAccountById(member.getId())).thenReturn(Optional.of(member));

    assertThat(service.current(member.getId()))
        .isEqualTo(
            new AccountOverview(
                member.getId(),
                "rita@ribeira.pt",
                "Rita",
                Role.ORGANIZATION_MEMBER,
                organization.getId(),
                "Ribeira Live",
                null));
  }

  @Test
  void readsNoOrganizationForAParticipant() {
    UserAccount participant =
        UserAccount.registerParticipant(new Email("ana@crowded.test"), "hash", NOW);
    when(users.findAccountById(participant.getId())).thenReturn(Optional.of(participant));

    assertThat(service.current(participant.getId()).organizationName()).isNull();
    verifyNoInteractions(organizations);
  }

  @Test
  void grantsAndWithdrawsTheParticipantsLocationConsent() {
    UserAccount participant =
        UserAccount.registerParticipant(new Email("ana@crowded.test"), "hash", NOW);
    when(users.findAccountById(participant.getId())).thenReturn(Optional.of(participant));

    assertThat(service.changeLocationConsent(participant.getId(), true)).isTrue();
    assertThat(service.current(participant.getId()).locationConsentGranted()).isTrue();
    assertThat(service.changeLocationConsent(participant.getId(), false)).isFalse();
    assertThat(service.current(participant.getId()).locationConsentGranted()).isFalse();
    verify(users, times(2)).saveLocationConsent(participant);
  }

  @Test
  void refusesATokenWhoseAccountIsGone() {
    assertThatThrownBy(() -> service.current(UUID.randomUUID()))
        .isInstanceOf(NotAuthenticatedException.class);
  }
}
