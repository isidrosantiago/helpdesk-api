package com.isidrosantiago.helpdesk.dtos;

import com.isidrosantiago.helpdesk.constants.AppConstants;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.validation.Emails;
import com.isidrosantiago.helpdesk.validation.MaxUtf8Bytes;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
    @NotBlank(message = "{validation.required}")
        @Size(max = AppConstants.Fields.NAME_MAX, message = "{validation.size}")
        String name,
    @NotBlank(message = "{validation.required}")
        @Email(message = "{validation.email}")
        @Size(max = AppConstants.Fields.EMAIL_MAX, message = "{validation.size}")
        String email,
    // Not blank, as login requires, so every password that can be set can also be used to log in.
    @NotBlank(message = "{validation.required}")
        @Size(min = AppConstants.Fields.PASSWORD_MIN, message = "{validation.minLength}")
        @MaxUtf8Bytes(AppConstants.Fields.PASSWORD_MAX_BYTES)
        String password,
    @NotNull(message = "{validation.required}") Role role) {

  /**
   * The email is normalized (trimmed and lower-cased) before validation, as login does, so padded
   * input is not rejected and the length limit applies to the value that is stored.
   */
  public CreateUserRequest {
    email = Emails.normalize(email);
  }
}
