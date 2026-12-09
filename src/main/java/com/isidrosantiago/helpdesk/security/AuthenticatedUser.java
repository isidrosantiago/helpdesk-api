package com.isidrosantiago.helpdesk.security;

import com.isidrosantiago.helpdesk.entities.Role;

/** The caller of an authenticated request, as injected by {@code @AuthenticationPrincipal}. */
public record AuthenticatedUser(Long id, String email, Role role) {}
