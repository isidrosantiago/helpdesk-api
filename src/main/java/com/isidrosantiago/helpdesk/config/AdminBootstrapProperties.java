package com.isidrosantiago.helpdesk.config;

import com.isidrosantiago.helpdesk.constants.AppConstants;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the first administrator (ADMIN_EMAIL, ADMIN_PASSWORD, ADMIN_NAME). They are only
 * validated when no administrator exists yet, so they are not marked as validated here.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "helpdesk.bootstrap.admin")
public class AdminBootstrapProperties {

  private String email;
  private String password;
  private String name = AppConstants.Bootstrap.DEFAULT_ADMIN_NAME;
}
