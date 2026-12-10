package com.codepath.iam.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Cifra y descifra secretos TOTP en reposo usando AES-256-GCM con clave inyectada por entorno.
 */
@Service
public class TotpSecretCryptoService {

    private static final String PREFIX = "v1:";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;
    private static final int REQUIRED_KEY_BYTES = 32;

    private final SecretKey secretKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public TotpSecretCryptoService(@Value("${app.security.totp-encryption-key:}") String base64Key) {
        if (!StringUtils.hasText(base64Key)) {
            throw new IllegalStateException("Debe configurarse app.security.totp-encryption-key (32 bytes en Base64).");
        }
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("IAM_TOTP_ENCRYPTION_KEY no es Base64 valido.", ex);
        }
        if (keyBytes.length != REQUIRED_KEY_BYTES) {
            throw new IllegalStateException("IAM_TOTP_ENCRYPTION_KEY debe decodificar exactamente a 32 bytes (256 bits).");
        }
        this.secretKey = new SecretKeySpec(keyBytes, "AES");
    }

    public String encrypt(String plaintextSecret) {
        if (!StringUtils.hasText(plaintextSecret)) {
            throw new IllegalArgumentException("El secreto TOTP a cifrar no puede estar vacio.");
        }
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintextSecret.getBytes(StandardCharsets.UTF_8));

            ByteBuffer combined = ByteBuffer.allocate(iv.length + ciphertext.length);
            combined.put(iv);
            combined.put(ciphertext);
            return PREFIX + Base64.getEncoder().encodeToString(combined.array());
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Error cifrando secreto TOTP con AES-256-GCM", ex);
        }
    }

    public String decrypt(String encryptedPayload) {
        if (!StringUtils.hasText(encryptedPayload) || !encryptedPayload.startsWith(PREFIX)) {
            throw new IllegalStateException("Formato de secreto TOTP cifrado invalido.");
        }
        try {
            byte[] combined = Base64.getDecoder().decode(encryptedPayload.substring(PREFIX.length()));
            if (combined.length <= IV_LENGTH_BYTES) {
                throw new IllegalStateException("Carga cifrada TOTP corrupta.");
            }
            ByteBuffer buffer = ByteBuffer.wrap(combined);
            byte[] iv = new byte[IV_LENGTH_BYTES];
            buffer.get(iv);
            byte[] ciphertext = new byte[buffer.remaining()];
            buffer.get(ciphertext);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] plaintext = cipher.doFinal(ciphertext);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new IllegalStateException("No se pudo descifrar el secreto TOTP en reposo.", ex);
        }
    }
}
