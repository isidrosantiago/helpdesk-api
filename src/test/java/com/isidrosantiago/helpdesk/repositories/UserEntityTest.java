package com.isidrosantiago.helpdesk.repositories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.isidrosantiago.helpdesk.TestcontainersConfiguration;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class UserEntityTest {

  @Autowired private TestEntityManager entityManager;
  @Autowired private JdbcTemplate jdbcTemplate;

  private static User newUser(String email) {
    return User.builder()
        .name("Ana")
        .email(email)
        .passwordHash("$2a$10$hash")
        .role(Role.AGENT)
        .build();
  }

  @Test
  void persistsWithGeneratedIdTimestampsAndActiveByDefault() {
    User saved = entityManager.persistFlushFind(newUser("ana@example.com"));

    assertThat(saved.getId()).isNotNull();
    assertThat(saved.getCreatedAt()).isNotNull();
    assertThat(saved.getUpdatedAt()).isNotNull();
    assertThat(saved.isActive()).isTrue();
    assertThat(saved.getRole()).isEqualTo(Role.AGENT);
  }

  @Test
  void isStoredInTheUsersTable() {
    entityManager.persistAndFlush(newUser("table@example.com"));

    Integer count =
        jdbcTemplate.queryForObject(
            "select count(*) from users where email = 'table@example.com'", Integer.class);
    assertThat(count).isEqualTo(1);
  }

  @Test
  void rejectsADuplicateEmail() {
    entityManager.persistAndFlush(newUser("dup@example.com"));

    assertThatThrownBy(() -> entityManager.persistAndFlush(newUser("dup@example.com")))
        .isInstanceOfAny(
            DataIntegrityViolationException.class, jakarta.persistence.PersistenceException.class);
  }

  @Test
  void updateRefreshesTheUpdatedAtTimestamp() throws Exception {
    User saved = entityManager.persistFlushFind(newUser("upd@example.com"));
    var before = saved.getUpdatedAt();
    Thread.sleep(5);

    saved.setActive(false);
    entityManager.flush();

    assertThat(saved.getUpdatedAt()).isAfter(before);
  }
}
