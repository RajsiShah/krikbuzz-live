package com.krikbuzz.service;

import com.krikbuzz.dto.ChatHistoryResponse;
import com.krikbuzz.dto.ChatMessageDto;
import com.krikbuzz.entity.ChatMessage;
import com.krikbuzz.entity.Match;
import com.krikbuzz.entity.User;
import com.krikbuzz.exception.ResourceNotFoundException;
import com.krikbuzz.repository.ChatMessageRepository;
import com.krikbuzz.repository.MatchRepository;
import com.krikbuzz.repository.UserRepository;
import com.krikbuzz.websocket.MatchEventPublisher;
import com.krikbuzz.websocket.WsEvent;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Service
public class ChatService {

    private static final int DEFAULT_HISTORY_LIMIT = 50;
    private static final int MAX_HISTORY_LIMIT = 100;

    private final MatchRepository matchRepository;
    private final UserRepository userRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final RateLimiterService rateLimiterService;
    private final ModerationService moderationService;
    private final MatchEventPublisher eventPublisher;
    private final TransactionTemplate txTemplate;

    public ChatService(
            MatchRepository matchRepository,
            UserRepository userRepository,
            ChatMessageRepository chatMessageRepository,
            RateLimiterService rateLimiterService,
            ModerationService moderationService,
            MatchEventPublisher eventPublisher,
            PlatformTransactionManager transactionManager
    ) {
        this.matchRepository = matchRepository;
        this.userRepository = userRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.rateLimiterService = rateLimiterService;
        this.moderationService = moderationService;
        this.eventPublisher = eventPublisher;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * Deliberately NOT @Transactional on the outer method so the AI moderation HTTP call
     * never holds a PostgreSQL connection.
     */
    public ChatMessageDto sendMessage(String matchId, UUID userId, String rawText) {
        if (!matchRepository.existsById(matchId)) {
            throw new ResourceNotFoundException("Match not found: " + matchId);
        }

        String text = rawText.trim();

        // 1. Rate limit FIRST so spammers cannot exhaust AI quota (429).
        rateLimiterService.checkAndConsume(userId);

        // 2. Deterministic pre-filter + fail-closed AI moderation BEFORE persist/broadcast (422 / 503).
        String approvingProvider = moderationService.moderateOrThrow(text);

        // 3. Persist APPROVED message in a short DB transaction and publish AFTER_COMMIT.
        return txTemplate.execute(status -> {
            Match match = matchRepository.findById(matchId)
                    .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found."));

            ChatMessage entity = new ChatMessage();
            entity.setMatch(match);
            entity.setUser(user);
            entity.setUserName(user.getName());
            entity.setMessageText(text);
            entity.setModerationStatus("APPROVED");
            entity.setModerationProvider(approvingProvider);

            ChatMessage saved = chatMessageRepository.saveAndFlush(entity);
            ChatMessageDto dto = ChatMessageDto.from(saved);

            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    eventPublisher.publish(WsEvent.chat(matchId, dto));
                }
            });
            return dto;
        });
    }

    @Transactional(readOnly = true)
    public ChatHistoryResponse getRecentMessages(String matchId, int limit) {
        if (!matchRepository.existsById(matchId)) {
            throw new ResourceNotFoundException("Match not found: " + matchId);
        }
        int clamped = limit <= 0 ? DEFAULT_HISTORY_LIMIT : Math.min(limit, MAX_HISTORY_LIMIT);
        List<ChatMessage> desc = chatMessageRepository
                .findByMatchIdOrderByCreatedAtDesc(matchId, PageRequest.of(0, clamped));
        List<ChatMessage> asc = new ArrayList<>(desc);
        Collections.reverse(asc);
        return new ChatHistoryResponse(matchId, asc.stream().map(ChatMessageDto::from).toList());
    }
}
