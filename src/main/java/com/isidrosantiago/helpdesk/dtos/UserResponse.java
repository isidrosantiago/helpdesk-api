package com.isidrosantiago.helpdesk.dtos;

import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import java.time.Instant;

/** A user as shown to API clients. Never contains the password or its hash. */
public record UserResponse(
    Long id,
    String name,
    String email,
    Role role,
    boolean active,
    Instant createdAt,
    Instant updatedAt) {

  public static UserResponse from(User user) {
    return new UserResponse(
        user.getId(),
        user.getName(),
        user.getEmail(),
        user.getRole(),
        user.isActive(),
        user.getCreatedAt(),
        user.getUpdatedAt());
  }
}
