-- Krikbuzz Live — V3: Innings Summaries table (G2 good-to-have).

CREATE TABLE innings_summaries (
    id           UUID        PRIMARY KEY,
    match_id     VARCHAR(64) NOT NULL,
    cycle_number INT         NOT NULL,
    innings      INT         NOT NULL,
    highlights   JSONB       NOT NULL,
    provider     VARCHAR(20) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_innings_summaries_match FOREIGN KEY (match_id) REFERENCES matches (id),
    CONSTRAINT uk_innings_summaries UNIQUE (match_id, cycle_number, innings),
    CONSTRAINT chk_innings_summaries_cycle CHECK (cycle_number >= 1),
    CONSTRAINT chk_innings_summaries_innings CHECK (innings IN (1, 2))
);
