package com.gympro.api.memberinvite;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM encryption for invitation tokens at rest. The raw token is a
 * bearer secret; storing it encrypted (rather than plaintext) lets staff
 * re-copy an existing invite link without exposing tokens in the database.
 *
 * Disabled when {@code app.invite-token-key} is blank — encrypt() returns null
 * and callers must fall back to token rotation (resend). The key is a
 * base64-encoded 32-byte value supplied via APP_INVITE_TOKEN_KEY; never
 * committed to the repository for production.
 */
@Component
public class InviteTokenCipher {

    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_LENGTH = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec key;

    public InviteTokenCipher(@Value("${app.invite-token-key:}") String keyBase64) {
        byte[] raw = null;
        if (keyBase64 != null && !keyBase64.isBlank()) {
            try {
                raw = Base64.getDecoder().decode(keyBase64.trim());
            } catch (IllegalArgumentException e) {
                raw = null;
            }
        }
        this.key = raw != null && raw.length == 32 ? new SecretKeySpec(raw, "AES") : null;
    }

    public boolean isEnabled() { return key != null; }

    /** Returns base64(iv || ciphertext) or null when encryption is disabled. */
    public String encrypt(String plain) {
        if (key == null || plain == null) return null;
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            return null;
        }
    }

    public String decrypt(String enc) {
        if (key == null || enc == null || enc.isBlank()) return null;
        try {
            byte[] all = Base64.getDecoder().decode(enc.trim());
            if (all.length <= GCM_IV_LENGTH) return null;
            byte[] iv = new byte[GCM_IV_LENGTH];
            byte[] ct = new byte[all.length - GCM_IV_LENGTH];
            System.arraycopy(all, 0, iv, 0, iv.length);
            System.arraycopy(all, GCM_IV_LENGTH, ct, 0, ct.length);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
            return new String(c.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
