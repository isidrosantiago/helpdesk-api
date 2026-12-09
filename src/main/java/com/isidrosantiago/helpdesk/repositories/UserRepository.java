package com.isidrosantiago.helpdesk.repositories;

import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

  boolean existsByEmail(String email);

  Optional<User> findByEmail(String email);

  boolean existsByRole(Role role);

  /**
   * Reads the user with {@code SELECT ... FOR UPDATE}, so other transactions that lock the same row
   * wait until this one ends. Must run inside a transaction.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select u from User u where u.id = :id")
  Optional<User> findByIdForUpdate(@Param("id") Long id);

  @Query(
      "select new com.isidrosantiago.helpdesk.repositories.UserAuthStatus("
          + "u.id, u.email, u.role, u.active) from User u where u.id = :id")
  Optional<UserAuthStatus> findAuthStatusById(@Param("id") Long id);

  /** Pages users, optionally filtered by role and active flag (a null filter is ignored). */
  default Page<User> search(Role role, Boolean active, Pageable pageable) {
    Specification<User> spec = Specification.unrestricted();
    if (role != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("role"), role));
    }
    if (active != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("active"), active));
    }
    return findAll(spec, pageable);
  }
}
