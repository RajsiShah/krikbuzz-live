-- Krikbuzz Live — V2: Idempotent seed for the always-live demo match.

INSERT INTO matches (
    id,
    title,
    team_a,
    team_b,
    status,
    total_overs_limit,
    current_cycle,
    current_innings,
    target_runs,
    last_seq
)
VALUES (
    'demo',
    'India vs Australia — Live Demo',
    'India',
    'Australia',
    'LIVE',
    20,
    1,
    1,
    NULL,
    0
)
ON CONFLICT (id) DO NOTHING;
