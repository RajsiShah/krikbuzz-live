package com.krikbuzz.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "user_match_scores")
public class UserMatchScore {

    @EmbeddedId
    private UserMatchScoreId id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("matchId")
    @JoinColumn(name = "match_id", nullable = false)
    private Match match;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("userId")
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "total_points", nullable = false)
    private int totalPoints = 0;

    @Column(name = "predictions_scored", nullable = false)
    private int predictionsScored = 0;

    @Column(name = "exact_hits", nullable = false)
    private int exactHits = 0;

    @Column(name = "last_scored_at")
    private Instant lastScoredAt;

    public UserMatchScore() {
    }

    public UserMatchScore(Match match, User user) {
        this.id = new UserMatchScoreId(match.getId(), user.getId());
        this.match = match;
        this.user = user;
    }

    public UserMatchScoreId getId() {
        return id;
    }

    public void setId(UserMatchScoreId id) {
        this.id = id;
    }

    public Match getMatch() {
        return match;
    }

    public void setMatch(Match match) {
        this.match = match;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public int getTotalPoints() {
        return totalPoints;
    }

    public void setTotalPoints(int totalPoints) {
        this.totalPoints = totalPoints;
    }

    public int getPredictionsScored() {
        return predictionsScored;
    }

    public void setPredictionsScored(int predictionsScored) {
        this.predictionsScored = predictionsScored;
    }

    public int getExactHits() {
        return exactHits;
    }

    public void setExactHits(int exactHits) {
        this.exactHits = exactHits;
    }

    public Instant getLastScoredAt() {
        return lastScoredAt;
    }

    public void setLastScoredAt(Instant lastScoredAt) {
        this.lastScoredAt = lastScoredAt;
    }
}
