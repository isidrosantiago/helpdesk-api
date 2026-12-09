package com.isidrosantiago.helpdesk.services;

import com.isidrosantiago.helpdesk.constants.AppConstants;
import com.isidrosantiago.helpdesk.dtos.CreateUserRequest;
import com.isidrosantiago.helpdesk.dtos.PageResponse;
import com.isidrosantiago.helpdesk.dtos.UserResponse;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.managers.UserManager;
import com.isidrosantiago.helpdesk.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserService {

  private final UserManager userManager;

  public UserResponse create(CreateUserRequest request) {
    return UserResponse.from(
        userManager.create(request.name(), request.email(), request.password(), request.role()));
  }

  /** Lists users newest first. A missing page or size uses the default; size is capped at 100. */
  public PageResponse<UserResponse> list(Role role, Boolean active, Integer page, Integer size) {
    int pageNumber = page == null ? AppConstants.Pagination.DEFAULT_PAGE : Math.max(page, 0);
    int pageSize =
        size == null
            ? AppConstants.Pagination.DEFAULT_SIZE
            : Math.max(
                AppConstants.Pagination.MIN_SIZE, Math.min(size, AppConstants.Pagination.MAX_SIZE));
    return PageResponse.from(
        userManager.findAll(
            role,
            active,
            PageRequest.of(pageNumber, pageSize, AppConstants.Pagination.USER_LIST_SORT)),
        UserResponse::from);
  }

  public UserResponse get(Long id) {
    return UserResponse.from(userManager.findById(id));
  }

  public UserResponse me(AuthenticatedUser principal) {
    return UserResponse.from(userManager.findById(principal.id()));
  }

  public UserResponse updateStatus(Long actorId, Long targetId, boolean active) {
    return UserResponse.from(userManager.updateStatus(actorId, targetId, active));
  }
}
