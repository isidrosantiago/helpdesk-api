package com.isidrosantiago.helpdesk.exceptions;

/** One invalid request field and its localized message. */
public record ValidationError(String field, String message) {}
