package com.tiniri.mmo.auth;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.OptionalLong;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.tiniri.mmo.config.TiniriProperties;

import org.springframework.stereotype.Component;

/** Stateless HMAC-signed bearer tokens: {@code <accountId>.<expiryEpochSec>.<signature>}. */
@Component
public class TokenService {

    private static final Duration TTL = Duration.ofHours(24);

    private final byte[] secret;

    public TokenService(TiniriProperties props) {
        this(props.tokenSecret());
    }

    public TokenService(String secret) {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("tiniri.token-secret must be at least 32 characters");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String issue(long accountId) {
        return issue(accountId, System.currentTimeMillis() / 1000 + TTL.toSeconds());
    }

    String issue(long accountId, long expiryEpochSec) {
        String payload = accountId + "." + expiryEpochSec;
        return payload + "." + sign(payload);
    }

    public OptionalLong verify(String token) {
        if (token == null) {
            return OptionalLong.empty();
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return OptionalLong.empty();
        }
        String payload = parts[0] + "." + parts[1];
        if (!MessageDigest.isEqual(sign(payload).getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8))) {
            return OptionalLong.empty();
        }
        try {
            long expiry = Long.parseLong(parts[1]);
            if (expiry < System.currentTimeMillis() / 1000) {
                return OptionalLong.empty();
            }
            return OptionalLong.of(Long.parseLong(parts[0]));
        } catch (NumberFormatException e) {
            return OptionalLong.empty();
        }
    }

    /** Extracts the account id from an {@code Authorization: Bearer ...} header value. */
    public OptionalLong verifyHeader(String header) {
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return OptionalLong.empty();
        }
        return verify(header.substring(7).trim());
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
