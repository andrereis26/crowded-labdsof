package com.crowded.core.user.infrastructure.persistence.repository;

import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.user.domain.model.Email;
import com.crowded.core.user.domain.model.LocationConsent;
import com.crowded.core.user.domain.model.Role;
import com.crowded.core.user.domain.model.User;
import com.crowded.core.user.domain.model.UserAccount;
import com.crowded.core.user.domain.repository.UserRepository;
import com.crowded.core.user.infrastructure.persistence.mapper.UserPersistenceMapper;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

/** {@link UserRepository} on PostgreSQL. */
@Repository
class UserRepositoryAdapter implements UserRepository {

  private final SpringDataUserRepository users;
  private final UserPersistenceMapper mapper;

  UserRepositoryAdapter(SpringDataUserRepository users, UserPersistenceMapper mapper) {
    this.users = users;
    this.mapper = mapper;
  }

  @Override
  public Optional<User> findById(UUID id) {
    return users.findById(id).map(mapper::toDomain);
  }

  @Override
  public Optional<UserAccount> findAccountById(UUID id) {
    return users.findById(id).map(mapper::toAccount);
  }

  @Override
  public Optional<UserAccount> lockAccountById(UUID id) {
    return users.lockById(id).map(mapper::toAccount);
  }

  @Override
  public Optional<UserAccount> findAccountByEmail(Email email) {
    return users.findByEmail(email.value()).map(mapper::toAccount);
  }

  @Override
  public List<UserAccount> findMembers() {
    return users.findByRoleOrderByNameAsc(Role.ORGANIZATION_MEMBER).stream()
        .map(mapper::toAccount)
        .toList();
  }

  @Override
  public void add(UserAccount account) {
    try {
      // Flushed now, so a second account with the same email fails here (app_user_email_key).
      users.saveAndFlush(mapper.toEntity(account));
    } catch (DataIntegrityViolationException e) {
      throw new ConflictException(
          "EMAIL_ALREADY_REGISTERED", "There is already an account with this email.");
    }
  }

  @Override
  public void update(UserAccount account) {
    users.save(mapper.toEntity(account));
  }

  @Override
  public void saveSignIn(UserAccount account) {
    users.updateLastSignedInAt(account.getId(), account.getLastSignedInAt());
  }

  @Override
  public void saveLocationConsent(UserAccount account) {
    LocationConsent consent = account.getLocationConsent();
    users.updateLocationConsent(account.getId(), consent.granted(), consent.changedAt());
  }

  @Override
  public void savePasswordChange(UserAccount account) {
    users.updateChosenPassword(
        account.getId(), account.getPasswordHash(), account.getLastSignedInAt());
  }

  @Override
  public void remove(UserAccount account) {
    users.deleteById(account.getId());
    // Now, so a failure is known before the sessions end.
    users.flush();
  }
}
