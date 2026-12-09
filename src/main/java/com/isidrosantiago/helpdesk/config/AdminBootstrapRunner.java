package com.isidrosantiago.helpdesk.config;

import com.isidrosantiago.helpdesk.managers.AdminBootstrapManager;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Runs the admin bootstrap once the context is ready. A failure here stops startup. */
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

  private final AdminBootstrapManager adminBootstrapManager;

  @Override
  public void run(ApplicationArguments args) {
    adminBootstrapManager.run();
  }
}
