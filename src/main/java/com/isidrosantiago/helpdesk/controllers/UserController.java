package com.isidrosantiago.helpdesk.controllers;

import com.isidrosantiago.helpdesk.dtos.CreateUserRequest;
import com.isidrosantiago.helpdesk.dtos.PageResponse;
import com.isidrosantiago.helpdesk.dtos.UpdateUserStatusRequest;
import com.isidrosantiago.helpdesk.dtos.UserResponse;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.security.AuthenticatedUser;
import com.isidrosantiago.helpdesk.services.UserService;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** User management. Everything except {@code /users/me} is limited to administrators. */
@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
public class UserController {

  private final UserService userService;

  @PostMapping
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<UserResponse> create(@Valid @RequestBody CreateUserRequest request) {
    UserResponse created = userService.create(request);
    URI location =
        ServletUriComponentsBuilder.fromCurrentContextPath()
            .path("/users/{id}")
            .buildAndExpand(created.id())
            .toUri();
    return ResponseEntity.created(location).body(created);
  }

  @GetMapping
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<PageResponse<UserResponse>> list(
      @RequestParam(required = false) Role role,
      @RequestParam(required = false) Boolean active,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    return ResponseEntity.ok(userService.list(role, active, page, size));
  }

  @GetMapping("/me")
  @PreAuthorize("isAuthenticated()")
  public ResponseEntity<UserResponse> me(@AuthenticationPrincipal AuthenticatedUser user) {
    return ResponseEntity.ok(userService.me(user));
  }

  @GetMapping("/{id:\\d+}")
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<UserResponse> get(@PathVariable Long id) {
    return ResponseEntity.ok(userService.get(id));
  }

  @PatchMapping("/{id:\\d+}")
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<UserResponse> updateStatus(
      @AuthenticationPrincipal AuthenticatedUser actor,
      @PathVariable Long id,
      @Valid @RequestBody UpdateUserStatusRequest request) {
    return ResponseEntity.ok(userService.updateStatus(actor.id(), id, request.active()));
  }
}
