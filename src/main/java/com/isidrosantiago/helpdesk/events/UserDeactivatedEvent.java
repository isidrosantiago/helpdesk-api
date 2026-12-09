package com.isidrosantiago.helpdesk.events;

import com.isidrosantiago.helpdesk.entities.Role;

/**
 * Published, inside the deactivation transaction, when a user goes from active to inactive. Later
 * changes can listen to it (for example to release the user's open tickets).
 */
public record UserDeactivatedEvent(Long userId, Role role, Long actorId) {}
