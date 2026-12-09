package com.isidrosantiago.helpdesk.entities;

import com.isidrosantiago.helpdesk.constants.AppConstants;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
    name = "users",
    uniqueConstraints =
        @UniqueConstraint(
            name = AppConstants.Constraints.USERS_EMAIL_UNIQUE,
            columnNames = "email"),
    indexes = @Index(name = "idx_users_role_active", columnList = "role, active"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = AppConstants.Fields.NAME_MAX)
  private String name;

  /** Stored trimmed and lower-cased; see UserManager. */
  @Column(nullable = false, length = AppConstants.Fields.EMAIL_MAX)
  private String email;

  @Column(name = "password_hash", nullable = false, length = AppConstants.Fields.PASSWORD_HASH_MAX)
  private String passwordHash;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = AppConstants.Fields.ROLE_MAX)
  private Role role;

  @Column(nullable = false)
  @Builder.Default
  private boolean active = true;

  @CreationTimestamp
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @UpdateTimestamp
  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;
}
