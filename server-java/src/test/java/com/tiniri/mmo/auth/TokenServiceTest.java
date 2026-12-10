package com.tiniri.mmo.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class TokenServiceTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private final TokenService tokens = new TokenService(SECRET);

    @Test
    void roundTrip() {
        assertThat(tokens.verify(tokens.issue(42))).hasValue(42);
        assertThat(tokens.verifyHeader("Bearer " + tokens.issue(7))).hasValue(7);
    }

    @Test
    void rejectsTamperedExpiredAndForeignTokens() {
        String token = tokens.issue(42);
        assertThat(tokens.verify(token.replaceFirst("^42", "43"))).isEmpty();
        assertThat(tokens.verify(tokens.issue(42, 1))).isEmpty();
        assertThat(new TokenService("another-secret-another-secret-123").verify(token)).isEmpty();
        assertThat(tokens.verify("garbage")).isEmpty();
        assertThat(tokens.verifyHeader(null)).isEmpty();
    }

    @Test
    void shortSecretsAreRejected() {
        assertThatThrownBy(() -> new TokenService("short")).isInstanceOf(IllegalStateException.class);
    }
}
