package com.isidrosantiago.helpdesk.managers;

/** A freshly issued access token and its lifetime in seconds. */
public record IssuedToken(String token, long expiresIn) {}
