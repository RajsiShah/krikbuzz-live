package com.krikbuzz.service;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Deterministic pre-filter blocking obvious abusive terms and spam links before calling AI moderation.
 * Reduces unnecessary LLM API quota consumption and works even when AI providers are unavailable.
 */
@Component
public class ProfanityFilter {

    private static final List<String> BLOCKED_TERMS = List.of(
            "fuck", "shit", "bitch", "asshole", "bastard", "dick", "idiot", "moron",
            "motherfucker", "chutiya", "madarchod", "behenchod", "harami"
    );

    private static final Pattern BLOCKED_WORD_PATTERN = Pattern.compile(
            "\\b(" + String.join("|", BLOCKED_TERMS) + ")\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern SPAM_LINK_PATTERN = Pattern.compile(
            "(https?://\\S+|www\\.\\S+|t\\.me/\\S+)",
            Pattern.CASE_INSENSITIVE
    );

    public boolean isBlocked(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String normalized = normalize(text);
        if (BLOCKED_WORD_PATTERN.matcher(normalized).find()) {
            return true;
        }
        return SPAM_LINK_PATTERN.matcher(text).find();
    }

    private String normalize(String input) {
        String lowered = input.toLowerCase(Locale.ROOT)
                .replaceAll("([a-z0-9])!([a-z0-9])", "$1i$2")
                .replace('@', 'a')
                .replace('0', 'o')
                .replace('1', 'i')
                .replace('3', 'e')
                .replace('$', 's');
        // Collapse 3+ repeated characters (e.g., "fuuuck" -> "fuck") while preserving normal double letters like "ball"
        String collapsed = lowered.replaceAll("(.)\\1{2,}", "$1");
        return collapsed.replaceAll("[^a-z0-9\\s]", " ");
    }
}
