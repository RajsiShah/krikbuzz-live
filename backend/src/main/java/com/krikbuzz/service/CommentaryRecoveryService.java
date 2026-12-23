package com.krikbuzz.service;

import com.krikbuzz.ai.config.CommentaryProperties;
import com.krikbuzz.dto.BallDto;
import com.krikbuzz.repository.CommentaryRepository;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Mandatory startup + scheduled (30s) recovery sweep ensuring committed balls >= cutoff
 * always receive deterministic FALLBACK commentary even after crashes or double-queue overflow.
 */
@Service
@ConditionalOnProperty(name = "app.commentary.enabled", havingValue = "true", matchIfMissing = true)
public class CommentaryRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(CommentaryRecoveryService.class);

    private final CommentaryRepository commentaryRepository;
    private final CommentaryService commentaryService;
    private final EntityManager entityManager;
    private final Instant cutoffInstant;
    private final int batchSize;
    private final TransactionTemplate txTemplate;

    public CommentaryRecoveryService(
            CommentaryRepository commentaryRepository,
            CommentaryService commentaryService,
            EntityManager entityManager,
            @Qualifier("commentaryCutoffInstant") Instant cutoffInstant,
            CommentaryProperties properties,
            PlatformTransactionManager transactionManager
    ) {
        this.commentaryRepository = commentaryRepository;
        this.commentaryService = commentaryService;
        this.entityManager = entityManager;
        this.cutoffInstant = cutoffInstant;
        this.batchSize = properties.recoveryBatchSize();
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverOnStartup() {
        runSweepSafely("startup");
    }

    @Scheduled(
            fixedDelayString = "${app.commentary.recovery-interval-ms:30000}",
            initialDelay = 15_000L
    )
    public void recoverPeriodically() {
        runSweepSafely("scheduled");
    }

    public int recoverMissingCommentaries() {
        List<BallDto> missing = txTemplate.execute(status -> {
            Boolean acquired = (Boolean) entityManager
                    .createNativeQuery("SELECT pg_try_advisory_xact_lock(hashtext('krikbuzz_comm_recovery'))")
                    .getSingleResult();
            if (!Boolean.TRUE.equals(acquired)) {
                return List.of();
            }

            List<Object[]> rows = commentaryRepository.findBallsMissingCommentarySince(cutoffInstant, batchSize);
            List<BallDto> list = new ArrayList<>(rows.size());
            for (Object[] r : rows) {
                list.add(new BallDto(
                        (UUID) r[0],
                        (String) r[1],
                        ((Number) r[2]).longValue(),
                        ((Number) r[3]).intValue(),
                        ((Number) r[4]).intValue(),
                        ((Number) r[5]).intValue(),
                        (String) r[6],
                        (String) r[7],
                        ((Number) r[8]).intValue(),
                        ((Number) r[9]).intValue(),
                        (String) r[10],
                        (Boolean) r[11],
                        (String) r[12],
                        (Boolean) r[13],
                        toInstant(r[14])
                ));
            }
            return list;
        });

        if (missing == null || missing.isEmpty()) {
            return 0;
        }

        int recovered = 0;
        for (BallDto ball : missing) {
            if (commentaryService.saveDeterministicFallback(ball)) {
                recovered++;
            }
        }
        return recovered;
    }

    private void runSweepSafely(String trigger) {
        try {
            int recovered = recoverMissingCommentaries();
            if (recovered > 0) {
                log.info("Commentary {} recovery sweep backfilled {} missing ball(s) since cutoff={}.",
                        trigger, recovered, cutoffInstant);
            }
        } catch (RuntimeException ex) {
            log.warn("Commentary {} recovery sweep failed: {}", trigger, ex.getMessage());
        }
    }

    private Instant toInstant(Object value) {
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof Timestamp ts) {
            return ts.toInstant();
        }
        return Instant.now();
    }
}
