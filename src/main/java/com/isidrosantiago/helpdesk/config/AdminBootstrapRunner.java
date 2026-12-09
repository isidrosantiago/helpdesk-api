package com.isidrosantiago.helpdesk.config;

import com.isidrosantiago.helpdesk.managers.AdminBootstrapManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/** Runs the admin bootstrap once the context is ready. A failure here stops startup. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

  private final AdminBootstrapManager adminBootstrapManager;

  @Override
  public void run(ApplicationArguments args) {
    try {
      adminBootstrapManager.run();
    } catch (DataIntegrityViolationException e) {
      // Another instance starting at the same time created the administrator first; its insert
      // won the unique email constraint. Checked after the bootstrap transaction rolled back.
      if (!adminBootstrapManager.adminExists()) {
        throw e;
      }
      log.info("Admin bootstrap skipped: another instance created the administrator");
    }
  }
}
