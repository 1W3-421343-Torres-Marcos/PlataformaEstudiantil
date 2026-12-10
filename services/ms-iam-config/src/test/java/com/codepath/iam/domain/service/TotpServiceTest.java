package com.codepath.iam.domain.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class TotpServiceTest {

    @Test
    void generatesAndVerifiesTotpWithinWindow() {
        Instant fixedNow = Instant.parse("2026-12-09T20:00:00Z");
        Clock clock = Clock.fixed(fixedNow, ZoneOffset.UTC);
        TotpService service = new TotpService(clock);

        String secret = service.generateBase32Secret();
        String code = service.generateCurrentCode(secret);

        assertThat(code).matches("\\d{6}");
        assertThat(service.verifyCode(secret, code)).isTrue();
        assertThat(service.verifyCode(secret, "000000".equals(code) ? "111111" : "000000")).isFalse();
        assertThat(service.verifyCode(secret, "abc123")).isFalse();

        // +30s (within +/-1 step tolerance)
        TotpService nextWindow = new TotpService(Clock.fixed(fixedNow.plusSeconds(30), ZoneOffset.UTC));
        assertThat(nextWindow.verifyCode(secret, code)).isTrue();

        // +90s (outside +/-1 step tolerance)
        TotpService expiredWindow = new TotpService(Clock.fixed(fixedNow.plusSeconds(90), ZoneOffset.UTC));
        assertThat(expiredWindow.verifyCode(secret, code)).isFalse();
    }
}
