package com.isidrosantiago.helpdesk;

import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Creates users straight in the database for integration tests. Replaces any user with the same
 * email.
 */
public class TestUsers {

  public static final String PASSWORD = "S3cretPass";

  private final UserRepository userRepository;
  private final PasswordEncoder passwordEncoder;

  public TestUsers(UserRepository userRepository, PasswordEncoder passwordEncoder) {
    this.userRepository = userRepository;
    this.passwordEncoder = passwordEncoder;
  }

  public User create(String email, Role role, boolean active) {
    userRepository.findByEmail(email).ifPresent(userRepository::delete);
    userRepository.flush();
    return userRepository.saveAndFlush(
        User.builder()
            .name("Test " + role)
            .email(email)
            .passwordHash(passwordEncoder.encode(PASSWORD))
            .role(role)
            .active(active)
            .build());
  }

  public User create(String email, Role role) {
    return create(email, role, true);
  }
}
