package com.isidrosantiago.helpdesk.repositories;

import com.isidrosantiago.helpdesk.entities.Role;

/** The few user columns needed to authenticate a request, read without loading the entity. */
public record UserAuthStatus(Long id, String email, Role role, boolean active) {}
