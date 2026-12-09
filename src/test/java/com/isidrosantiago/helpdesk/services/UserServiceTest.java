package com.isidrosantiago.helpdesk.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.isidrosantiago.helpdesk.constants.AppConstants;
import com.isidrosantiago.helpdesk.dtos.CreateUserRequest;
import com.isidrosantiago.helpdesk.dtos.PageResponse;
import com.isidrosantiago.helpdesk.dtos.UserResponse;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.managers.UserManager;
import com.isidrosantiago.helpdesk.security.AuthenticatedUser;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

  private static final Instant CREATED = Instant.parse("2026-01-01T00:00:00Z");
  private static final Instant UPDATED = Instant.parse("2026-01-02T00:00:00Z");

  @Mock private UserManager userManager;
  @InjectMocks private UserService userService;

  private static User user(Long id, String email, Role role, boolean active) {
    return User.builder()
        .id(id)
        .name("Name " + id)
        .email(email)
        .passwordHash("secret-hash")
        .role(role)
        .active(active)
        .createdAt(CREATED)
        .updatedAt(UPDATED)
        .build();
  }

  @Test
  void createDelegatesAndMapsWithoutAnyPasswordField() {
    when(userManager.create("Ana", "ana@example.com", "S3cretPass", Role.AGENT))
        .thenReturn(user(3L, "ana@example.com", Role.AGENT, true));

    UserResponse response =
        userService.create(
            new CreateUserRequest("Ana", "Ana@Example.com", "S3cretPass", Role.AGENT));

    assertThat(response)
        .isEqualTo(
            new UserResponse(3L, "Name 3", "ana@example.com", Role.AGENT, true, CREATED, UPDATED));
    assertThat(
            Arrays.stream(UserResponse.class.getRecordComponents()).map(RecordComponent::getName))
        .noneMatch(name -> name.toLowerCase().contains("password"));
  }

  @Test
  void listUsesDefaultsAndTheFixedNewestFirstSort() {
    when(userManager.findAll(eq(null), eq(null), any())).thenReturn(Page.empty());

    userService.list(null, null, null, null);

    ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
    verify(userManager).findAll(eq(null), eq(null), pageable.capture());
    assertThat(pageable.getValue().getPageNumber()).isZero();
    assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
    assertThat(pageable.getValue().getSort()).isEqualTo(AppConstants.Pagination.USER_LIST_SORT);
  }

  @Test
  void listClampsTheSizeToBetween1And100() {
    when(userManager.findAll(any(), any(), any())).thenReturn(Page.empty());

    assertThat(sizeUsedFor(500)).isEqualTo(100);
    assertThat(sizeUsedFor(0)).isEqualTo(1);
    assertThat(sizeUsedFor(-3)).isEqualTo(1);
    assertThat(sizeUsedFor(50)).isEqualTo(50);
  }

  private int sizeUsedFor(int requested) {
    userService.list(null, null, 0, requested);
    ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
    org.mockito.Mockito.verify(userManager, org.mockito.Mockito.atLeastOnce())
        .findAll(any(), any(), pageable.capture());
    return pageable.getValue().getPageSize();
  }

  @Test
  void listTreatsANegativePageAsTheFirstPage() {
    when(userManager.findAll(any(), any(), any())).thenReturn(Page.empty());

    userService.list(null, null, -4, 10);

    ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
    verify(userManager).findAll(any(), any(), pageable.capture());
    assertThat(pageable.getValue().getPageNumber()).isZero();
  }

  @Test
  void listCapsAHugePageSoTheRowOffsetFitsInAnInt() {
    when(userManager.findAll(any(), any(), any())).thenReturn(Page.empty());

    userService.list(null, null, Integer.MAX_VALUE, 100);

    ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
    verify(userManager).findAll(any(), any(), pageable.capture());
    assertThat(pageable.getValue().getOffset()).isLessThanOrEqualTo(Integer.MAX_VALUE);
    assertThat(pageable.getValue().getOffset() + pageable.getValue().getPageSize())
        .isLessThanOrEqualTo(Integer.MAX_VALUE);
  }

  @Test
  void listPassesFiltersAndMapsThePage() {
    Page<User> page =
        new PageImpl<>(
            List.of(user(1L, "a@example.com", Role.AGENT, true)), PageRequest.of(1, 1), 3);
    when(userManager.findAll(eq(Role.AGENT), eq(true), any())).thenReturn(page);

    PageResponse<UserResponse> response = userService.list(Role.AGENT, true, 1, 1);

    assertThat(response.content()).extracting(UserResponse::email).containsExactly("a@example.com");
    assertThat(response.page()).isEqualTo(1);
    assertThat(response.size()).isEqualTo(1);
    assertThat(response.totalElements()).isEqualTo(3);
    assertThat(response.totalPages()).isEqualTo(3);
  }

  @Test
  void getMapsTheUserFoundById() {
    when(userManager.findById(9L)).thenReturn(user(9L, "z@example.com", Role.CLIENT, false));

    assertThat(userService.get(9L).email()).isEqualTo("z@example.com");
    assertThat(userService.get(9L).active()).isFalse();
  }

  @Test
  void meReturnsTheCallersCurrentAccount() {
    when(userManager.findById(4L)).thenReturn(user(4L, "me@example.com", Role.CLIENT, true));

    UserResponse response =
        userService.me(new AuthenticatedUser(4L, "me@example.com", Role.CLIENT));

    assertThat(response.id()).isEqualTo(4L);
    assertThat(response.email()).isEqualTo("me@example.com");
  }

  @Test
  void updateStatusPassesTheActorAndMapsTheResult() {
    when(userManager.updateStatus(1L, 7L, false))
        .thenReturn(user(7L, "agent@example.com", Role.AGENT, false));

    UserResponse response = userService.updateStatus(1L, 7L, false);

    assertThat(response.active()).isFalse();
    assertThat(response.id()).isEqualTo(7L);
  }
}
