package com.krikbuzz.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.ai.dto.AICallOptions;
import com.krikbuzz.ai.dto.AIResponse;
import com.krikbuzz.ai.exception.AIProviderUnavailableException;
import com.krikbuzz.ai.service.AIRouterService;
import com.krikbuzz.dto.InningsSummariesResponse;
import com.krikbuzz.dto.InningsSummaryDto;
import com.krikbuzz.dto.ScoreboardDto;
import com.krikbuzz.entity.InningsSummary;
import com.krikbuzz.exception.ResourceNotFoundException;
import com.krikbuzz.repository.InningsSummaryRepository;
import com.krikbuzz.repository.MatchRepository;
import com.krikbuzz.service.MatchQueryFacade.BatterStat;
import com.krikbuzz.service.MatchQueryFacade.BowlerStat;
import com.krikbuzz.service.MatchQueryFacade.InningsSnapshot;
import com.krikbuzz.websocket.MatchEventPublisher;
import com.krikbuzz.websocket.WsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Generates and persists exactly one grounded 3-highlight summary per completed innings.
 * - AI calls run strictly OUTSIDE any DB transaction.
 * - Atomic INSERT ... ON CONFLICT (match_id, cycle_number, innings) DO NOTHING guarantees
 *   at most one row and one WebSocket broadcast across concurrent threads/instances.
 */
@Service
public class InningsSummaryService {

    public static final String FALLBACK_PROVIDER = "FALLBACK";
    public static final int REQUIRED_HIGHLIGHTS = 3;
    private static final int MAX_HIGHLIGHT_LENGTH = 220;
    private static final int MAX_PROVIDER_LENGTH = 20;

    private static final Pattern LEADING_MARKER = Pattern.compile("^(?:[-*•]+|\\d+[.)])\\s*");
    private static final Pattern NUMBER_TOKEN = Pattern.compile("\\d+(?:\\.\\d+)?");

    private static final String SYSTEM_INSTRUCTION = """
            You are a concise cricket match summarizer.
            Write EXACTLY 3 short single-line highlight sentences summarizing the completed innings.
            Separate each highlight with a newline. Do NOT add titles, numbering, markdown, or extra lines.
            Use ONLY the verified numbers, player names, and facts provided in the prompt.
            Do NOT invent scores, wickets, player stats, records, or events not in the prompt.
            """;

    private static final AICallOptions SUMMARY_OPTIONS =
            AICallOptions.of(0.3, 512, SYSTEM_INSTRUCTION);

    private static final Logger log = LoggerFactory.getLogger(InningsSummaryService.class);

    private final MatchRepository matchRepository;
    private final MatchQueryFacade matchQueryFacade;
    private final InningsSummaryRepository summaryRepository;
    private final AIRouterService aiRouterService;
    private final MatchEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate txTemplate;

    public InningsSummaryService(
            MatchRepository matchRepository,
            MatchQueryFacade matchQueryFacade,
            InningsSummaryRepository summaryRepository,
            AIRouterService aiRouterService,
            MatchEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager
    ) {
        this.matchRepository = matchRepository;
        this.matchQueryFacade = matchQueryFacade;
        this.summaryRepository = summaryRepository;
        this.aiRouterService = aiRouterService;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    @Transactional(readOnly = true)
    public InningsSummariesResponse getSummaries(String matchId, Integer cycle) {
        if (!matchRepository.existsById(matchId)) {
            throw new ResourceNotFoundException("Match not found: " + matchId);
        }
        List<InningsSummary> entities = (cycle != null)
                ? summaryRepository.findByMatchIdAndCycleNumberOrderByInningsAsc(matchId, cycle)
                : summaryRepository.findByMatchIdOrderByCycleNumberAscInningsAsc(matchId);

        List<InningsSummaryDto> dtos = entities.stream()
                .map(InningsSummaryDto::from)
                .toList();
        return new InningsSummariesResponse(matchId, dtos);
    }

    /**
     * Generates AI highlights (with strict grounding validation and deterministic fallback)
     * and persists idempotently. Returns true ONLY if this call inserted the row.
     */
    public boolean generateAndSave(String matchId, int cycleNumber, int innings) {
        if (summaryRepository.existsByMatchIdAndCycleNumberAndInnings(matchId, cycleNumber, innings)) {
            return false;
        }

        InningsSnapshot snapshot = matchQueryFacade.loadInningsSnapshot(matchId, cycleNumber, innings);
        if (snapshot.isEmpty()) {
            log.debug("Skipping innings summary for empty snapshot matchId={} cycle={} innings={}",
                    matchId, cycleNumber, innings);
            return false;
        }

        List<String> highlights;
        String provider;
        try {
            AIResponse response = aiRouterService.generate(buildPrompt(snapshot), SUMMARY_OPTIONS);
            List<String> validated = parseAndValidateHighlights(response.text(), snapshot);
            if (validated != null) {
                highlights = validated;
                provider = normalizeProvider(response.provider());
            } else {
                log.info("AI innings summary failed grounding/format validation; using FALLBACK. "
                        + "matchId={} cycle={} innings={}", matchId, cycleNumber, innings);
                highlights = buildDeterministicFallback(snapshot);
                provider = FALLBACK_PROVIDER;
            }
        } catch (AIProviderUnavailableException ex) {
            log.debug("AI unavailable for innings summary matchId={} cycle={} innings={}; using FALLBACK.",
                    matchId, cycleNumber, innings);
            highlights = buildDeterministicFallback(snapshot);
            provider = FALLBACK_PROVIDER;
        } catch (RuntimeException ex) {
            log.warn("Unexpected AI error for innings summary matchId={} cycle={} innings={}; using FALLBACK: {}",
                    matchId, cycleNumber, innings, ex.getMessage());
            highlights = buildDeterministicFallback(snapshot);
            provider = FALLBACK_PROVIDER;
        }

        return saveIfAbsentAndBroadcast(matchId, cycleNumber, innings, highlights, provider);
    }

    private boolean saveIfAbsentAndBroadcast(
            String matchId,
            int cycleNumber,
            int innings,
            List<String> highlights,
            String provider
    ) {
        String highlightsJson;
        try {
            highlightsJson = objectMapper.writeValueAsString(highlights);
        } catch (JsonProcessingException ex) {
            log.error("Failed to serialize innings summary highlights for matchId={} cycle={} innings={}",
                    matchId, cycleNumber, innings, ex);
            return false;
        }

        Boolean inserted = txTemplate.execute(status -> {
            int rows = summaryRepository.insertIfAbsent(
                    UUID.randomUUID(),
                    matchId,
                    cycleNumber,
                    innings,
                    highlightsJson,
                    provider,
                    Instant.now()
            );
            if (rows == 1) {
                WsEvent event = WsEvent.inningsSummary(matchId, cycleNumber, innings, highlights, provider);
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        eventPublisher.publish(event);
                    }
                });
                return true;
            }
            return false;
        });
        return Boolean.TRUE.equals(inserted);
    }

    public static String buildPrompt(InningsSnapshot snapshot) {
        ScoreboardDto sb = snapshot.scoreboard();
        StringBuilder sbText = new StringBuilder();
        sbText.append("Match: ").append(snapshot.teamA()).append(" vs ").append(snapshot.teamB()).append('\n');
        sbText.append("Innings: ").append(snapshot.innings()).append('\n');
        sbText.append("Total: ").append(sb.totalRuns()).append('/').append(sb.wickets())
                .append(" in ").append(sb.overs()).append(" overs (Run Rate: ")
                .append(formatRate(sb.runRate())).append(")\n");
        if (snapshot.innings() == 1) {
            sbText.append("Target set: ").append(sb.totalRuns() + 1).append('\n');
        } else if (snapshot.targetRuns() != null) {
            sbText.append("Target: ").append(snapshot.targetRuns()).append('\n');
        }
        sbText.append("Extras: ").append(snapshot.extras().total())
                .append(" (wides ").append(snapshot.extras().wides())
                .append(", no-balls ").append(snapshot.extras().noBalls())
                .append(", byes ").append(snapshot.extras().byes())
                .append(", leg-byes ").append(snapshot.extras().legByes()).append(")\n");

        List<BatterStat> topBatters = MatchQueryFacade.findTopScorers(snapshot.batters());
        sbText.append("Top batter(s): ");
        for (int i = 0; i < topBatters.size(); i++) {
            BatterStat b = topBatters.get(i);
            if (i > 0) sbText.append("; ");
            sbText.append(b.name()).append(' ').append(b.runs()).append(" runs (")
                    .append(b.ballsFaced()).append(" balls, ").append(b.fours()).append(" fours, ")
                    .append(b.sixes()).append(" sixes)");
        }
        sbText.append('\n');

        List<BowlerStat> topBowlers = findTopBowlers(snapshot.bowlers());
        sbText.append("Best bowler(s): ");
        for (int i = 0; i < topBowlers.size(); i++) {
            BowlerStat bw = topBowlers.get(i);
            if (i > 0) sbText.append("; ");
            sbText.append(bw.name()).append(' ').append(bw.wickets()).append('/').append(bw.runsConceded())
                    .append(" (").append(ScoringEngine.formatOvers(bw.legalBalls())).append(" overs)");
        }
        return sbText.toString();
    }

    /**
     * Parses AI response into exactly 3 grounded highlights.
     * Returns null if format is invalid or any numeric token cannot be matched to verified facts.
     */
    public static List<String> parseAndValidateHighlights(String raw, InningsSnapshot snapshot) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        List<String> lines = new ArrayList<>();
        for (String line : raw.split("\\R")) {
            String cleaned = LEADING_MARKER.matcher(line.trim()).replaceFirst("").trim();
            if (cleaned.length() >= 2 && cleaned.startsWith("\"") && cleaned.endsWith("\"")) {
                cleaned = cleaned.substring(1, cleaned.length() - 1).trim();
            }
            if (!cleaned.isBlank()) {
                if (cleaned.length() > MAX_HIGHLIGHT_LENGTH) {
                    cleaned = cleaned.substring(0, MAX_HIGHLIGHT_LENGTH - 3).trim() + "...";
                }
                lines.add(cleaned);
            }
        }
        if (lines.size() != REQUIRED_HIGHLIGHTS) {
            return null;
        }

        Set<String> allowedNumbers = buildAllowedNumbers(snapshot);
        for (String highlight : lines) {
            Matcher matcher = NUMBER_TOKEN.matcher(highlight);
            while (matcher.find()) {
                String token = matcher.group();
                if (!allowedNumbers.contains(token)) {
                    return null;
                }
            }
        }
        return List.copyOf(lines);
    }

    public static List<String> buildDeterministicFallback(InningsSnapshot snapshot) {
        ScoreboardDto sb = snapshot.scoreboard();

        String h1;
        if (snapshot.innings() == 1) {
            h1 = "Innings 1 finished at " + sb.totalRuns() + "/" + sb.wickets()
                    + " in " + sb.overs() + " overs (RR " + formatRate(sb.runRate())
                    + "), setting a target of " + (sb.totalRuns() + 1) + ".";
        } else {
            String targetNote = snapshot.targetRuns() != null
                    ? " chasing " + snapshot.targetRuns()
                    : "";
            h1 = "Innings 2 finished at " + sb.totalRuns() + "/" + sb.wickets()
                    + " in " + sb.overs() + " overs (RR " + formatRate(sb.runRate()) + ")"
                    + targetNote + ".";
        }

        List<BatterStat> topBatters = MatchQueryFacade.findTopScorers(snapshot.batters());
        String h2;
        if (topBatters.isEmpty()) {
            h2 = "No batting contributions were recorded in this innings.";
        } else if (topBatters.size() == 1) {
            BatterStat b = topBatters.get(0);
            h2 = "Top scorer: " + b.name() + " with " + b.runs() + " runs off "
                    + b.ballsFaced() + " balls (" + b.fours() + " fours, " + b.sixes() + " sixes).";
        } else {
            String names = topBatters.stream().map(BatterStat::name).reduce((a, b) -> a + " & " + b).orElse("");
            h2 = "Joint top scorers: " + names + " with " + topBatters.get(0).runs() + " runs each.";
        }

        List<BowlerStat> topBowlers = findTopBowlers(snapshot.bowlers());
        String h3;
        if (topBowlers.isEmpty()) {
            h3 = "Extras contributed " + snapshot.extras().total() + " runs to the innings total.";
        } else {
            BowlerStat bw = topBowlers.get(0);
            h3 = "Bowling standout: " + bw.name() + " returned " + bw.wickets() + "/" + bw.runsConceded()
                    + " in " + ScoringEngine.formatOvers(bw.legalBalls())
                    + " overs; extras totaled " + snapshot.extras().total() + ".";
        }

        return List.of(h1, h2, h3);
    }

    private static List<BowlerStat> findTopBowlers(java.util.Map<String, BowlerStat> bowlers) {
        if (bowlers.isEmpty()) {
            return List.of();
        }
        return bowlers.values().stream()
                .sorted(Comparator.comparingInt(BowlerStat::wickets).reversed()
                        .thenComparingInt(BowlerStat::runsConceded)
                        .thenComparing(BowlerStat::name))
                .limit(2)
                .toList();
    }

    private static Set<String> buildAllowedNumbers(InningsSnapshot snapshot) {
        Set<String> allowed = new HashSet<>();
        ScoreboardDto sb = snapshot.scoreboard();
        addInt(allowed, 1);
        addInt(allowed, 2);
        addInt(allowed, snapshot.innings());
        addInt(allowed, sb.totalRuns());
        addInt(allowed, sb.totalRuns() + 1);
        addInt(allowed, sb.wickets());
        addInt(allowed, sb.legalBalls());
        addInt(allowed, sb.currentOver());
        addInt(allowed, sb.extras());
        allowed.add(sb.overs());
        allowed.add(formatRate(sb.runRate()));
        allowed.add(String.format(Locale.ROOT, "%.1f", sb.runRate()));
        addInt(allowed, (int) Math.round(sb.runRate()));
        if (snapshot.targetRuns() != null) {
            addInt(allowed, snapshot.targetRuns());
        }
        addInt(allowed, snapshot.extras().total());
        addInt(allowed, snapshot.extras().wides());
        addInt(allowed, snapshot.extras().noBalls());
        addInt(allowed, snapshot.extras().byes());
        addInt(allowed, snapshot.extras().legByes());

        for (BatterStat b : snapshot.batters().values()) {
            addInt(allowed, b.runs());
            addInt(allowed, b.ballsFaced());
            addInt(allowed, b.fours());
            addInt(allowed, b.sixes());
        }
        for (BowlerStat bw : snapshot.bowlers().values()) {
            addInt(allowed, bw.wickets());
            addInt(allowed, bw.runsConceded());
            addInt(allowed, bw.legalBalls());
            allowed.add(ScoringEngine.formatOvers(bw.legalBalls()));
        }
        return allowed;
    }

    private static void addInt(Set<String> set, int value) {
        set.add(String.valueOf(value));
    }

    private static String formatRate(double rate) {
        return String.format(Locale.ROOT, "%.2f", rate);
    }

    private static String normalizeProvider(String provider) {
        if (provider == null || provider.isBlank()) {
            return FALLBACK_PROVIDER;
        }
        String upper = provider.trim().toUpperCase(Locale.ROOT);
        return upper.length() > MAX_PROVIDER_LENGTH ? upper.substring(0, MAX_PROVIDER_LENGTH) : upper;
    }
}
