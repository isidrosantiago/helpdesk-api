package com.isidrosantiago.helpdesk.dtos;

import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
    @NotBlank(message = "{validation.required}") String email,
    @NotBlank(message = "{validation.required}") String password) {}
