package com.codepath.iam.cli;

import com.codepath.iam.domain.model.UserEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Runner CLI server-side aislado (activar exclusivamente con --codepath.break-glass.enabled=true
 * y --spring.main.web-application-type=none).
 */
@Component
@ConditionalOnProperty(name = "codepath.break-glass.enabled", havingValue = "true")
public class BreakGlassCliRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BreakGlassCliRunner.class);
    private final BreakGlassService breakGlassService;

    public BreakGlassCliRunner(BreakGlassService breakGlassService) {
        this.breakGlassService = breakGlassService;
    }

    @Override
    public void run(ApplicationArguments args) {
        String providedSecret = getSingleOption(args, "break-glass.secret", System.getenv("PROVIDED_BREAK_GLASS_SECRET"));
        String username = getSingleOption(args, "break-glass.username", "admin");
        String newPassword = getSingleOption(args, "break-glass.new-password", System.getenv("BREAK_GLASS_NEW_PASSWORD"));

        UserEntity recovered = breakGlassService.executeRecovery(providedSecret, username, newPassword);
        log.warn("Break-glass completado para ADMIN={} (mustChangePassword=true)", recovered.getUsername());
    }

    private String getSingleOption(ApplicationArguments args, String name, String fallback) {
        List<String> values = args.getOptionValues(name);
        if (values != null && !values.isEmpty()) {
            return values.getFirst();
        }
        return fallback;
    }
}
