package com.tourdulich.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordResetCodesTest {

    private Instant now = Instant.parse("2026-12-02T00:00:00Z");
    private final PasswordResetCodes codes = new PasswordResetCodes(new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    });

    private static String wrong(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    @Test
    void codeWorksOnceAndOnlyForItsOwner() {
        String code = codes.issue(1L).orElseThrow();
        assertThat(code).matches("\\d{6}");
        assertThat(codes.verify(2L, code)).isEmpty();
        assertThat(codes.verify(1L, code)).isPresent();
        assertThat(codes.verify(1L, code)).isEmpty();
    }

    @Test
    void ticketWorksOnceAndOnlyForItsOwner() {
        codes.issue(2L);
        String code = codes.issue(1L).orElseThrow();
        assertThat(codes.redeem(1L, code)).isFalse(); // chưa xác nhận mã thì không đổi được
        String ticket = codes.verify(1L, code).orElseThrow();
        assertThat(codes.redeem(2L, ticket)).isFalse();
        assertThat(codes.redeem(1L, "sai")).isFalse();
        assertThat(codes.redeem(1L, ticket)).isTrue();
        assertThat(codes.redeem(1L, ticket)).isFalse();
    }

    @Test
    void ticketExpires() {
        String ticket = codes.verify(1L, codes.issue(1L).orElseThrow()).orElseThrow();
        now = now.plus(Duration.ofMinutes(PasswordResetCodes.TTL_MINUTES));
        assertThat(codes.redeem(1L, ticket)).isFalse();
    }

    @Test
    void codeExpires() {
        String code = codes.issue(1L).orElseThrow();
        now = now.plus(Duration.ofMinutes(PasswordResetCodes.TTL_MINUTES));
        assertThat(codes.verify(1L, code)).isEmpty();
    }

    @Test
    void fiveWrongAttemptsCancelTheCode() {
        String code = codes.issue(1L).orElseThrow();
        for (int i = 0; i < PasswordResetCodes.MAX_ATTEMPTS; i++) {
            assertThat(codes.verify(1L, wrong(code))).isEmpty();
        }
        assertThat(codes.verify(1L, code)).isEmpty();
    }

    @Test
    void requestsAreThrottledPerAccount() {
        assertThat(codes.issue(1L)).isPresent();
        assertThat(codes.issue(1L)).isEmpty();
        for (int i = 1; i < PasswordResetCodes.MAX_PER_HOUR; i++) {
            now = now.plus(PasswordResetCodes.COOLDOWN);
            assertThat(codes.issue(1L)).isPresent();
        }
        now = now.plus(PasswordResetCodes.COOLDOWN);
        assertThat(codes.issue(1L)).isEmpty();
        now = now.plus(Duration.ofHours(1));
        assertThat(codes.issue(1L)).isPresent();
    }
}
