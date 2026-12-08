package com.isidrosantiago.helpdesk;

import org.springframework.boot.SpringApplication;

public class TestHelpdeskApiApplication {

  public static void main(String[] args) {
    SpringApplication.from(HelpdeskApiApplication::main)
        .with(TestcontainersConfiguration.class)
        .run(args);
  }
}
