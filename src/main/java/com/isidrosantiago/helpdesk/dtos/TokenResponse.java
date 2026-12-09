package com.isidrosantiago.helpdesk.dtos;

/** The login result: the access token, its type (always Bearer) and its lifetime in seconds. */
public record TokenResponse(String accessToken, String tokenType, long expiresIn) {}
