package com.nageoffer.ai.reagent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * ReAgent entry point. Keep business code in feature modules, not in bootstrap.
 */
@SpringBootApplication(scanBasePackages = "com.nageoffer.ai.reagent")
public class ReAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(ReAgentApplication.class, args);
    }
}
