package com.crowded.core.user.domain.repository;

import com.crowded.core.user.domain.model.Email;
import com.crowded.core.user.domain.model.User;
import com.crowded.core.user.domain.model.UserAccount;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Users. */
public interface UserRepository {

  Optional<User> findById(UUID id);

  Optional<UserAccount> findAccountById(UUID id);

  /**
   * The account, locked until the caller's transaction ends, so nothing new is stored for a user
   * whose account is being deleted; empty when there is none.
   */
  Optional<UserAccount> lockAccountById(UUID id);

  /** The account with this email. */
  Optional<UserAccount> findAccountByEmail(Email email);

  /** Every organization member's account, active or not. */
  List<UserAccount> findMembers();

  /**
   * Stores a new account.
   *
   * @throws com.crowded.core.shared.domain.exception.ConflictException when another account already
   *     has its email
   */
  void add(UserAccount account);

  /**
   * Stores the participant's answer to the location request ({@link
   * UserAccount#grantLocationConsent}), and only that.
   */
  void saveLocationConsent(UserAccount account);

  /** Stores the new state of an account that exists. */
  void update(UserAccount account);

  /**
   * Stores the sign-in that {@code account} recorded ({@link UserAccount#signIn}), and only that,
   * so it does not undo a change an administrator made meanwhile.
   */
  void saveSignIn(UserAccount account);

  /**
   * Stores the password a member chose in place of the temporary one ({@link
   * UserAccount#replaceTemporaryPassword}) and the sign-in it allows, and only that.
   */
  void savePasswordChange(UserAccount account);

  /**
   * Deletes the account and, with it, everything stored for the user by any service: connections,
   * tickets, prompts, notifications, their settings and push devices. The user's reports, answers
   * and audit entries stay without their id.
   */
  void remove(UserAccount account);
}
