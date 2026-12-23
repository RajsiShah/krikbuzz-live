package com.krikbuzz.service;

import com.krikbuzz.dto.CreatePredictionRequest;
import com.krikbuzz.dto.PredictionDto;
import com.krikbuzz.dto.PredictionsResponse;
import com.krikbuzz.entity.Match;
import com.krikbuzz.entity.MatchStatus;
import com.krikbuzz.entity.Prediction;
import com.krikbuzz.entity.PredictionBucket;
import com.krikbuzz.entity.User;
import com.krikbuzz.exception.BadRequestException;
import com.krikbuzz.exception.ConflictException;
import com.krikbuzz.exception.ResourceNotFoundException;
import com.krikbuzz.repository.BallRepository;
import com.krikbuzz.repository.MatchRepository;
import com.krikbuzz.repository.PredictionRepository;
import com.krikbuzz.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class PredictionService {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private final MatchRepository matchRepository;
    private final BallRepository ballRepository;
    private final PredictionRepository predictionRepository;
    private final UserRepository userRepository;

    public PredictionService(
            MatchRepository matchRepository,
            BallRepository ballRepository,
            PredictionRepository predictionRepository,
            UserRepository userRepository
    ) {
        this.matchRepository = matchRepository;
        this.ballRepository = ballRepository;
        this.predictionRepository = predictionRepository;
        this.userRepository = userRepository;
    }

    /**
     * Submits a prediction under the same match row lock (FOR UPDATE) used by BallService,
     * preventing races against the first delivery of the over (including wides/no-balls).
     */
    @Transactional
    public PredictionDto submitPrediction(String matchId, UUID userId, CreatePredictionRequest request) {
        Match match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));

        if (match.getStatus() != MatchStatus.LIVE) {
            throw new ConflictException("Predictions are closed while match status is " + match.getStatus() + ".");
        }

        if (request.innings() != match.getCurrentInnings()) {
            throw new ConflictException(
                    "Predictions are only allowed for the current innings (" + match.getCurrentInnings() + ").");
        }

        if (request.over() < 1 || request.over() > match.getTotalOversLimit()) {
            throw new BadRequestException(
                    "Over must be between 1 and " + match.getTotalOversLimit() + ".");
        }

        int cycle = match.getCurrentCycle();
        int innings = request.innings();
        int overNumber = request.over();

        // Authoritative check: ANY delivery (legal, wide, or no-ball) means the over has started.
        if (ballRepository.existsByMatchIdAndCycleNumberAndInningsAndOverNumber(matchId, cycle, innings, overNumber)) {
            throw new ConflictException("Over " + overNumber + " has already started; predictions are locked.");
        }

        if (predictionRepository.findByUserIdAndMatchIdAndCycleNumberAndInningsAndOverNumber(
                userId, matchId, cycle, innings, overNumber).isPresent()) {
            throw new ConflictException("You have already submitted a prediction for this over.");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        Prediction prediction = new Prediction();
        prediction.setMatch(match);
        prediction.setCycleNumber(cycle);
        prediction.setUser(user);
        prediction.setInnings(innings);
        prediction.setOverNumber(overNumber);
        prediction.setBucket(PredictionBucket.fromValue(request.bucket()));
        prediction.setScored(false);

        try {
            prediction = predictionRepository.saveAndFlush(prediction);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("You have already submitted a prediction for this over.");
        }

        return PredictionDto.from(prediction);
    }

    @Transactional(readOnly = true)
    public PredictionsResponse getMyPredictionsForMatch(String matchId, UUID userId, int page, int size) {
        validatePagination(page, size);
        if (!matchRepository.existsById(matchId)) {
            throw new ResourceNotFoundException("Match not found: " + matchId);
        }
        Page<Prediction> result = predictionRepository
                .findByUserIdAndMatchIdOrderByCreatedAtDesc(userId, matchId, PageRequest.of(page, size));
        return toResponse(result);
    }

    @Transactional(readOnly = true)
    public PredictionsResponse getMyPredictions(UUID userId, String matchId, int page, int size) {
        validatePagination(page, size);
        Page<Prediction> result;
        if (matchId != null && !matchId.isBlank()) {
            String trimmed = matchId.trim();
            if (!matchRepository.existsById(trimmed)) {
                throw new ResourceNotFoundException("Match not found: " + trimmed);
            }
            result = predictionRepository
                    .findByUserIdAndMatchIdOrderByCreatedAtDesc(userId, trimmed, PageRequest.of(page, size));
        } else {
            result = predictionRepository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size));
        }
        return toResponse(result);
    }

    static void validatePagination(int page, int size) {
        if (page < 0) {
            throw new BadRequestException("Query parameter 'page' must be >= 0.");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("Query parameter 'size' must be between 1 and " + MAX_PAGE_SIZE + ".");
        }
    }

    private PredictionsResponse toResponse(Page<Prediction> page) {
        return new PredictionsResponse(
                page.getContent().stream().map(PredictionDto::from).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }
}
