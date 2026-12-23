package com.krikbuzz.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProfanityFilterTest {

    private final ProfanityFilter filter = new ProfanityFilter();

    @Test
    void allowsNormalCricketChat() {
        assertThat(filter.isBlocked("What a great six by Virat!")).isFalse();
        assertThat(filter.isBlocked("Tough shot selection there, needs to rotate strike.")).isFalse();
        assertThat(filter.isBlocked("Classic cover drive!")).isFalse();
    }

    @Test
    void blocksAbuseObfuscationAndSpamLinks() {
        assertThat(filter.isBlocked("What an idiot!")).isTrue();
        assertThat(filter.isBlocked("sh1t shot")).isTrue();
        assertThat(filter.isBlocked("fuuuuck this")).isTrue();
        assertThat(filter.isBlocked("check out https://spam.example.com")).isTrue();
        assertThat(filter.isBlocked("join t.me/freebets")).isTrue();
    }
}
