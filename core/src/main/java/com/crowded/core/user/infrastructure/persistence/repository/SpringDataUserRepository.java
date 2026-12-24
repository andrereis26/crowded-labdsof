package com.crowded.core.user.infrastructure.persistence.repository;

import com.crowded.core.user.domain.model.Role;
import com.crowded.core.user.infrastructure.persistence.entity.UserEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;

/** Spring Data access to {@code app_user}. */
interface SpringDataUserRepository extends JpaRepository<UserEntity, UUID> {

  Optional<UserEntity> findByEmail(String email);

  List<UserEntity> findByRoleOrderByNameAsc(Role role);

  /** FOR UPDATE, unlike JPA's lock, also holds back new rows that refer to the user. */
  @NativeQuery("SELECT * FROM app_user WHERE id = :id FOR UPDATE")
  Optional<UserEntity> lockById(UUID id);

  @Modifying
  @Query("update UserEntity u set u.lastSignedInAt = :at where u.id = :id")
  void updateLastSignedInAt(UUID id, Instant at);

  @Modifying
  @Query(
      "update UserEntity u set u.locationConsentGranted = :granted,"
          + " u.locationConsentChangedAt = :at where u.id = :id")
  void updateLocationConsent(UUID id, boolean granted, Instant at);

  @Modifying
  @Query(
      "update UserEntity u set u.passwordHash = :passwordHash, u.mustChangePassword = false,"
          + " u.temporaryPasswordExpiresAt = null, u.lastSignedInAt = :at where u.id = :id")
  void updateChosenPassword(UUID id, String passwordHash, Instant at);
}
