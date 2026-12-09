package com.isidrosantiago.helpdesk.dtos;

import jakarta.validation.constraints.NotNull;

public record UpdateUserStatusRequest(@NotNull(message = "{validation.required}") Boolean active) {}
