package com.crowded.core.user.infrastructure.persistence.mapper;

import com.crowded.core.user.domain.model.Email;
import com.crowded.core.user.domain.model.LocationConsent;
import com.crowded.core.user.domain.model.User;
import com.crowded.core.user.domain.model.UserAccount;
import com.crowded.core.user.infrastructure.persistence.entity.UserEntity;
import java.time.Instant;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Maps {@code app_user} rows to users and accounts, and accounts to rows. */
@Mapper
public interface UserPersistenceMapper {

  default User toDomain(UserEntity entity) {
    return User.restore(
        entity.getId(), entity.getOrganizationId(), entity.getRole(), entity.isActive());
  }

  default UserAccount toAccount(UserEntity entity) {
    return UserAccount.restore(
        entity.getId(),
        entity.getOrganizationId(),
        entity.getRole(),
        entity.getName(),
        new Email(entity.getEmail()),
        entity.getPasswordHash(),
        entity.isActive(),
        entity.isMustChangePassword(),
        entity.getTemporaryPasswordExpiresAt(),
        entity.getLastSignedInAt(),
        entity.getCreatedAt(),
        locationConsent(entity));
  }

  /** Rows that answered before the date was kept take the account's creation as the date. */
  private static LocationConsent locationConsent(UserEntity entity) {
    if (entity.getLocationConsentGranted() == null) {
      return null;
    }
    Instant changedAt = entity.getLocationConsentChangedAt();
    return new LocationConsent(
        entity.getLocationConsentGranted(), changedAt == null ? entity.getCreatedAt() : changedAt);
  }

  @Mapping(target = "mustChangePassword", expression = "java(account.hasTemporaryPassword())")
  @Mapping(target = "locationConsentGranted", source = "locationConsent.granted")
  @Mapping(target = "locationConsentChangedAt", source = "locationConsent.changedAt")
  UserEntity toEntity(UserAccount account);

  default String toText(Email email) {
    return email.value();
  }
}
