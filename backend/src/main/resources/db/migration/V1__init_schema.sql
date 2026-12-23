-- Krikbuzz Live — V1: Core Schema (7 tables)
-- Additive versioned Flyway migration (no IF NOT EXISTS to avoid hiding mismatches).

CREATE TABLE users (
    id            UUID         PRIMARY KEY,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    name          VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT chk_users_role CHECK (role IN ('FAN', 'ADMIN'))
);

CREATE TABLE matches (
    id                VARCHAR(64)  PRIMARY KEY,
    title             VARCHAR(160) NOT NULL,
    team_a            VARCHAR(80)  NOT NULL,
    team_b            VARCHAR(80)  NOT NULL,
    status            VARCHAR(20)  NOT NULL,
    total_overs_limit INT          NOT NULL DEFAULT 20,
    current_cycle     INT          NOT NULL DEFAULT 1,
    current_innings   INT          NOT NULL DEFAULT 1,
    target_runs       INT          NULL,
    last_seq          BIGINT       NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_matches_status CHECK (status IN ('LIVE', 'INNINGS_BREAK', 'COMPLETED')),
    CONSTRAINT chk_matches_overs_limit CHECK (total_overs_limit > 0),
    CONSTRAINT chk_matches_cycle CHECK (current_cycle >= 1),
    CONSTRAINT chk_matches_innings CHECK (current_innings IN (1, 2)),
    CONSTRAINT chk_matches_last_seq CHECK (last_seq >= 0)
);

CREATE TABLE balls (
    id           UUID         PRIMARY KEY,
    match_id     VARCHAR(64)  NOT NULL,
    cycle_number INT          NOT NULL DEFAULT 1,
    seq          BIGINT       NOT NULL,
    innings      INT          NOT NULL,
    over_number  INT          NOT NULL,
    ball_in_over INT          NOT NULL,
    batsman      VARCHAR(100) NOT NULL,
    bowler       VARCHAR(100) NOT NULL,
    runs_off_bat INT          NOT NULL DEFAULT 0,
    extra_runs   INT          NOT NULL DEFAULT 0,
    extra_type   VARCHAR(20)  NOT NULL DEFAULT 'NONE',
    is_wicket    BOOLEAN      NOT NULL DEFAULT FALSE,
    wicket_type  VARCHAR(40)  NULL,
    is_legal     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_balls_match FOREIGN KEY (match_id) REFERENCES matches (id),
    CONSTRAINT uk_balls_match_seq UNIQUE (match_id, seq),
    CONSTRAINT chk_balls_cycle CHECK (cycle_number >= 1),
    CONSTRAINT chk_balls_innings CHECK (innings IN (1, 2)),
    CONSTRAINT chk_balls_over CHECK (over_number >= 1),
    CONSTRAINT chk_balls_ball_in_over CHECK (ball_in_over >= 1),
    CONSTRAINT chk_balls_runs_off_bat CHECK (runs_off_bat >= 0),
    CONSTRAINT chk_balls_extra_runs CHECK (extra_runs >= 0),
    CONSTRAINT chk_balls_extra_type CHECK (extra_type IN ('NONE', 'WIDE', 'NO_BALL', 'BYE', 'LEG_BYE'))
);

-- Note: uk_balls_match_seq already creates a B-tree index on (match_id, seq).
CREATE INDEX idx_balls_match_cycle_inn
    ON balls (match_id, cycle_number, innings, over_number);

CREATE TABLE predictions (
    id             UUID        PRIMARY KEY,
    match_id       VARCHAR(64) NOT NULL,
    cycle_number   INT         NOT NULL DEFAULT 1,
    user_id        UUID        NOT NULL,
    innings        INT         NOT NULL,
    over_number    INT         NOT NULL,
    bucket         VARCHAR(10) NOT NULL,
    actual_runs    INT         NULL,
    points_awarded INT         NULL,
    scored         BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    scored_at      TIMESTAMPTZ NULL,
    CONSTRAINT fk_predictions_match FOREIGN KEY (match_id) REFERENCES matches (id),
    CONSTRAINT fk_predictions_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT uk_predictions_user_over UNIQUE (user_id, match_id, cycle_number, innings, over_number),
    CONSTRAINT chk_predictions_cycle CHECK (cycle_number >= 1),
    CONSTRAINT chk_predictions_innings CHECK (innings IN (1, 2)),
    CONSTRAINT chk_predictions_over CHECK (over_number >= 1),
    CONSTRAINT chk_predictions_bucket CHECK (bucket IN ('0-5', '6-10', '11+'))
);

CREATE INDEX idx_pred_unscored
    ON predictions (match_id, cycle_number, innings, over_number)
    WHERE scored = FALSE;

CREATE TABLE user_match_scores (
    match_id           VARCHAR(64) NOT NULL,
    user_id            UUID        NOT NULL,
    total_points       INT         NOT NULL DEFAULT 0,
    predictions_scored INT         NOT NULL DEFAULT 0,
    exact_hits         INT         NOT NULL DEFAULT 0,
    last_scored_at     TIMESTAMPTZ NULL,
    CONSTRAINT pk_user_match_scores PRIMARY KEY (match_id, user_id),
    CONSTRAINT fk_ums_match FOREIGN KEY (match_id) REFERENCES matches (id),
    CONSTRAINT fk_ums_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE INDEX idx_leaderboard
    ON user_match_scores (match_id, total_points DESC, exact_hits DESC, last_scored_at ASC);

CREATE TABLE chat_messages (
    id                  UUID         PRIMARY KEY,
    match_id            VARCHAR(64)  NOT NULL,
    user_id             UUID         NOT NULL,
    user_name           VARCHAR(100) NOT NULL,
    message_text        TEXT         NOT NULL,
    moderation_status   VARCHAR(20)  NOT NULL DEFAULT 'APPROVED',
    moderation_provider VARCHAR(20)  NOT NULL,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_chat_match FOREIGN KEY (match_id) REFERENCES matches (id),
    CONSTRAINT fk_chat_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_chat_moderation_status CHECK (moderation_status IN ('APPROVED'))
);

CREATE INDEX idx_chat_match_time
    ON chat_messages (match_id, created_at DESC);

CREATE TABLE commentaries (
    id         UUID        PRIMARY KEY,
    ball_id    UUID        NOT NULL,
    match_id   VARCHAR(64) NOT NULL,
    seq        BIGINT      NOT NULL,
    text       TEXT        NOT NULL,
    provider   VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_commentaries_ball FOREIGN KEY (ball_id) REFERENCES balls (id),
    CONSTRAINT fk_commentaries_match FOREIGN KEY (match_id) REFERENCES matches (id),
    CONSTRAINT uk_commentaries_ball UNIQUE (ball_id),
    CONSTRAINT chk_commentaries_provider CHECK (provider IN ('GEMINI', 'GROQ', 'OLLAMA', 'FALLBACK'))
);

CREATE INDEX idx_comm_match_seq
    ON commentaries (match_id, seq);
