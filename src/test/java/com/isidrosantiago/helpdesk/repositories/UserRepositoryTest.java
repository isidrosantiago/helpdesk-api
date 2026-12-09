package com.isidrosantiago.helpdesk.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import com.isidrosantiago.helpdesk.TestcontainersConfiguration;
import com.isidrosantiago.helpdesk.constants.AppConstants;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class UserRepositoryTest {

  @Autowired private UserRepository repository;

  private User save(String email, Role role, boolean active) {
    return repository.saveAndFlush(
        User.builder()
            .name("Name")
            .email(email)
            .passwordHash("$2a$10$hash")
            .role(role)
            .active(active)
            .build());
  }

  @BeforeEach
  void clean() {
    repository.deleteAll();
  }

  @Test
  void existsAndFindByEmailUseTheStoredEmail() {
    User saved = save("ana@example.com", Role.AGENT, true);

    assertThat(repository.existsByEmail("ana@example.com")).isTrue();
    assertThat(repository.existsByEmail("other@example.com")).isFalse();
    assertThat(repository.findByEmail("ana@example.com")).contains(saved);
    assertThat(repository.findByEmail("other@example.com")).isEmpty();
  }

  @Test
  void existsByRoleCountsInactiveUsersToo() {
    save("gone@example.com", Role.ADMIN, false);

    assertThat(repository.existsByRole(Role.ADMIN)).isTrue();
    assertThat(repository.existsByRole(Role.AGENT)).isFalse();
  }

  @Test
  void authStatusProjectionReturnsIdEmailRoleAndActiveFlag() {
    User saved = save("status@example.com", Role.CLIENT, false);

    UserAuthStatus status = repository.findAuthStatusById(saved.getId()).orElseThrow();

    assertThat(status)
        .isEqualTo(new UserAuthStatus(saved.getId(), "status@example.com", Role.CLIENT, false));
    assertThat(repository.findAuthStatusById(saved.getId() + 1000)).isEmpty();
  }

  @Test
  void searchFiltersByRoleAndActive() {
    save("a1@example.com", Role.AGENT, true);
    save("a2@example.com", Role.AGENT, true);
    save("a3@example.com", Role.AGENT, false);
    save("c1@example.com", Role.CLIENT, true);
    var pageable = PageRequest.of(0, 20, AppConstants.Pagination.USER_LIST_SORT);

    Page<User> activeAgents = repository.search(Role.AGENT, true, pageable);
    Page<User> allAgents = repository.search(Role.AGENT, null, pageable);
    Page<User> allActive = repository.search(null, true, pageable);
    Page<User> everyone = repository.search(null, null, pageable);

    assertThat(activeAgents.getContent())
        .extracting(User::getEmail)
        .containsExactly("a2@example.com", "a1@example.com");
    assertThat(activeAgents.getTotalElements()).isEqualTo(2);
    assertThat(allAgents.getTotalElements()).isEqualTo(3);
    assertThat(allActive.getTotalElements()).isEqualTo(3);
    assertThat(everyone.getTotalElements()).isEqualTo(4);
  }

  @Test
  void searchSortsNewestFirstAndPages() {
    for (int i = 1; i <= 5; i++) {
      save("u" + i + "@example.com", Role.CLIENT, true);
    }

    Page<User> first =
        repository.search(null, null, PageRequest.of(0, 2, AppConstants.Pagination.USER_LIST_SORT));
    Page<User> last =
        repository.search(null, null, PageRequest.of(2, 2, AppConstants.Pagination.USER_LIST_SORT));

    assertThat(first.getContent())
        .extracting(User::getEmail)
        .containsExactly("u5@example.com", "u4@example.com");
    assertThat(last.getContent()).extracting(User::getEmail).containsExactly("u1@example.com");
    assertThat(first.getTotalPages()).isEqualTo(3);
  }
}
