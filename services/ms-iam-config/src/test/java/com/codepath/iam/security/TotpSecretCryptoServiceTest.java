package com.codepath.iam.security;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TotpSecretCryptoServiceTest {

    private static final String VALID_KEY_B64 = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void encryptAndDecryptRoundTripWithUniqueRandomIv() {
        TotpSecretCryptoService crypto = new TotpSecretCryptoService(VALID_KEY_B64);
        String plaintext = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP";

        String cipher1 = crypto.encrypt(plaintext);
        String cipher2 = crypto.encrypt(plaintext);

        assertThat(cipher1).startsWith("v1:");
        assertThat(cipher1).isNotEqualTo(plaintext);
        assertThat(cipher1).isNotEqualTo(cipher2);
        assertThat(crypto.decrypt(cipher1)).isEqualTo(plaintext);
        assertThat(crypto.decrypt(cipher2)).isEqualTo(plaintext);
    }

    @Test
    void rejectsTamperedCiphertextAndInvalidKeys() {
        TotpSecretCryptoService crypto = new TotpSecretCryptoService(VALID_KEY_B64);
        String encrypted = crypto.encrypt("JBSWY3DPEHPK3PXP");
        String tampered = encrypted.substring(0, encrypted.length() - 2) + "AA";

        assertThatThrownBy(() -> crypto.decrypt(tampered))
                .isInstanceOf(IllegalStateException.class);

        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        assertThatThrownBy(() -> new TotpSecretCryptoService(shortKey))
                .isInstanceOf(IllegalStateException.class);
    }
}
