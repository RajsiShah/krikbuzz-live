package com.krikbuzz.ai.config;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommentaryCutoffConfigTest {

    @Test
    void parsesValidExplicitCutoff() {
        CommentaryProperties props = new CommentaryProperties(true, "2026-12-22T06:40:00Z", 30_000L, 100);
        Instant resolved = CommentaryCutoffConfig.resolveCutoff(props, true);
        assertThat(resolved).isEqualTo(Instant.parse("2026-12-22T06:40:00Z"));
    }

    @Test
    void failsFastInProdWhenCutoffMissingOrBlank() {
        CommentaryProperties missing = new CommentaryProperties(true, "", 30_000L, 100);
        assertThatThrownBy(() -> CommentaryCutoffConfig.resolveCutoff(missing, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_COMMENTARY_CUTOFF_TIMESTAMP");
    }

    @Test
    void failsFastOnInvalidFormatInAllProfiles() {
        CommentaryProperties invalid = new CommentaryProperties(true, "not-a-timestamp", 30_000L, 100);
        assertThatThrownBy(() -> CommentaryCutoffConfig.resolveCutoff(invalid, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Invalid APP_COMMENTARY_CUTOFF_TIMESTAMP");
    }

    @Test
    void skipsValidationWhenDisabledForTests() {
        CommentaryProperties disabled = new CommentaryProperties(false, "invalid", 30_000L, 100);
        assertThat(CommentaryCutoffConfig.resolveCutoff(disabled, true)).isEqualTo(Instant.EPOCH);
    }
}
