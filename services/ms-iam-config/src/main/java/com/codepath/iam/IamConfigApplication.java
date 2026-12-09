package com.codepath.iam;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Punto de entrada de ms-iam-config (identidad, roles planos, 2FA, configuracion PAR-* y auditoria).
 */
@SpringBootApplication
public class IamConfigApplication {

    public static void main(String[] args) {
        SpringApplication.run(IamConfigApplication.class, args);
    }
}
