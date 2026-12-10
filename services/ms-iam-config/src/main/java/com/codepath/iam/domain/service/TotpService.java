package com.codepath.iam.domain.service;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Arrays;
import java.util.OptionalLong;

/**
 * Implementacion RFC 6238 TOTP (HMAC-SHA1, 6 digitos, paso 30s, tolerancia +/- 1 ventana).
 */
@Service
public class TotpService {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int SECRET_BYTE_LENGTH = 20;
    private static final int PERIOD_SECONDS = 30;
    private static final int DIGITS = 6;
    private static final int ALLOWED_DRIFT_WINDOWS = 1;

    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public TotpService(Clock clock) {
        this.clock = clock;
    }

    public String generateBase32Secret() {
        byte[] bytes = new byte[SECRET_BYTE_LENGTH];
        secureRandom.nextBytes(bytes);
        return encodeBase32(bytes);
    }

    public String generateCurrentCode(String base32Secret) {
        long step = Math.floorDiv(clock.instant().getEpochSecond(), PERIOD_SECONDS);
        return generateCodeForStep(decodeBase32(base32Secret), step);
    }

    public boolean verifyCode(String base32Secret, String candidateCode) {
        return verifyCodeAndReturnStep(base32Secret, candidateCode).isPresent();
    }

    public OptionalLong verifyCodeAndReturnStep(String base32Secret, String candidateCode) {
        if (!StringUtils.hasText(base32Secret) || !StringUtils.hasText(candidateCode)) {
            return OptionalLong.empty();
        }
        String normalized = candidateCode.trim();
        if (!normalized.matches("\\d{6}")) {
            return OptionalLong.empty();
        }

        byte[] keyBytes;
        try {
            keyBytes = decodeBase32(base32Secret);
        } catch (IllegalArgumentException ex) {
            return OptionalLong.empty();
        }

        long currentStep = Math.floorDiv(clock.instant().getEpochSecond(), PERIOD_SECONDS);
        for (long offset = -ALLOWED_DRIFT_WINDOWS; offset <= ALLOWED_DRIFT_WINDOWS; offset++) {
            long step = currentStep + offset;
            String expected = generateCodeForStep(keyBytes, step);
            if (constantTimeEquals(expected, normalized)) {
                return OptionalLong.of(step);
            }
        }
        return OptionalLong.empty();
    }

    public String buildOtpAuthUri(String issuer, String accountName, String base32Secret) {
        String encodedIssuer = URLEncoder.encode(issuer, StandardCharsets.UTF_8);
        String encodedLabel = URLEncoder.encode(issuer + ":" + accountName, StandardCharsets.UTF_8);
        return "otpauth://totp/" + encodedLabel
                + "?secret=" + base32Secret
                + "&issuer=" + encodedIssuer
                + "&algorithm=SHA1&digits=" + DIGITS
                + "&period=" + PERIOD_SECONDS;
    }

    private String generateCodeForStep(byte[] key, long step) {
        try {
            byte[] counter = ByteBuffer.allocate(8).putLong(step).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hmac = mac.doFinal(counter);

            int offset = hmac[hmac.length - 1] & 0x0F;
            int binary = ((hmac[offset] & 0x7F) << 24)
                    | ((hmac[offset + 1] & 0xFF) << 16)
                    | ((hmac[offset + 2] & 0xFF) << 8)
                    | (hmac[offset + 3] & 0xFF);
            int otp = binary % 1_000_000;
            return String.format("%0" + DIGITS + "d", otp);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Error calculando codigo TOTP", ex);
        }
    }

    private boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        int diff = 0;
        for (int i = 0; i < a.length(); i++) {
            diff |= a.charAt(i) ^ b.charAt(i);
        }
        return diff == 0;
    }

    private String encodeBase32(byte[] data) {
        StringBuilder out = new StringBuilder();
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                out.append(BASE32_ALPHABET.charAt((buffer >> (bitsLeft - 5)) & 0x1F));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            out.append(BASE32_ALPHABET.charAt((buffer << (5 - bitsLeft)) & 0x1F));
        }
        return out.toString();
    }

    private byte[] decodeBase32(String base32) {
        String clean = base32.trim().replace("=", "").replace(" ", "").toUpperCase();
        byte[] out = new byte[(clean.length() * 5) / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int count = 0;
        for (int i = 0; i < clean.length(); i++) {
            int val = BASE32_ALPHABET.indexOf(clean.charAt(i));
            if (val < 0) {
                throw new IllegalArgumentException("Caracter Base32 invalido en secreto TOTP");
            }
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                out[count++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return Arrays.copyOf(out, count);
    }
}
