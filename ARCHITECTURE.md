# Krikbuzz Live — Architecture

This document describes the **actual implemented architecture** of Krikbuzz Live as present in this repository. Every component, endpoint, table, constraint, and trade-off is derived directly from the codebase.

---

## 1. Project Overview

**Krikbuzz Live** is a mobile-first, real-time cricket match centre with AI-powered features. It provides:

- Live scoreboard and ball-by-ball feed delivered over a raw WebSocket endpoint (`/ws`) with race-safe reconnect replay.
- A continuously looping `demo` match simulator (`India vs Australia — Live Demo`) driven by an authoritative single-source scoring engine.
- Over-run predictions (`0-5`, `6-10`, `11+`) with pre-over locking, exactly-once scoring, and a live leaderboard.
- Real-time fan chat with rate limiting and fail-closed AI moderation.
- Asynchronous AI ball commentary with deterministic fallback and scheduled crash recovery.
- Grounded **Ask the Match AI** Q&A with deterministic stats, optional digit-free qualitative notes, and **Voice Input** via the browser Web Speech API.
- AI **Innings Summary** (3 grounded highlights) persisted once per completed innings.
- Optional **Redis Pub/Sub scaling & distributed rate limiting** (G1) behind a broker toggle.

---

## 2. High-Level Architecture

```mermaid
flowchart LR
    subgraph Client["React + TypeScript Client (Vite / Tailwind)"]
        UI["MatchCentrePage & Standalone Routes"]
        WS_HOOK["useMatchWebSocket"]
        VOICE["useVoiceInput (Web Speech API)"]
        API["Axios apiClient"]
    end

    subgraph Backend["Spring Boot 3.4.1 Backend (Java 21)"]
        CTRL["REST Controllers"]
        SEC["SecurityConfig + JwtAuthFilter"]
        WS["MatchWebSocketHandler + SubscriptionRegistry"]
        SIM["BallSimulatorService"]
        CORE["BallService + ScoringEngine"]
        PRED["PredictionService + PredictionScoringService"]
        CHAT["ChatService + ModerationService"]
        COMM["CommentaryService + RecoveryService"]
        SUMM["InningsSummaryService"]
        ASK["AskMatchService + MatchQueryFacade"]
        PUB["MatchEventPublisher (Local / Redis)"]
        RL["RateLimiterService (InMemory / Redis Lua)"]
        AI["AIRouterService"]
    end

    subgraph Data["Persistence & Optional Scaling"]
        PG[("PostgreSQL 16 (Flyway V1-V3)")]
        REDIS[("Redis 7 (Optional G1)")]
    end

    subgraph Providers["External / Local AI Providers"]
        GEM["Google Gemini REST API"]
        GROQ["Groq OpenAI-Compatible API"]
        OLL["Ollama (Optional Local)"]
    end

    API -->|HTTP + Bearer JWT| SEC --> CTRL
    WS_HOOK <-->|Raw WS /ws?matchId&since| WS
    VOICE --> UI

    CTRL --> CORE
    CTRL --> PRED
    CTRL --> CHAT
    CTRL --> ASK
    CTRL --> SUMM

    SIM --> CORE
    CORE -->|AFTER_COMMIT| PUB
    CORE -->|AFTER_COMMIT| PRED
    CORE -->|AFTER_COMMIT async| COMM
    CORE -->|AFTER_COMMIT async| SUMM

    CHAT --> RL
    ASK --> RL
    CHAT --> AI
    COMM --> AI
    SUMM --> AI
    ASK --> AI

    AI --> GEM
    AI -.->|fallback| GROQ
    AI -.->|optional| OLL

    PUB -->|local mode| WS
    PUB <-->|redis mode: krikbuzz:match:*| REDIS
    REDIS <-->|redis mode| WS
    RL <-->|redis mode: Lua ZSET| REDIS

    CORE --> PG
    PRED --> PG
    CHAT --> PG
    COMM --> PG
    SUMM --> PG
    ASK --> PG
```

---

## 3. Frontend Architecture

**Stack:** React 18, TypeScript, Vite 6, Tailwind CSS 3, Axios, React Router 6 (no Socket.IO).

### Directory Layout (`frontend/src/`)
- **`pages/`:**
  - `MatchCentrePage.tsx` — Unified mobile-first dashboard. Loads initial matches, balls, recent chat, and innings summaries **before** mounting `MatchCentreLive` so `useMatchWebSocket` initializes `lastSeqRef` to the exact bootstrap sequence.
  - Standalone routes: `ChatPage.tsx`, `LeaderboardPage.tsx`, `PredictionsPage.tsx`, `AskPage.tsx`, `LoginPage.tsx`, `SignupPage.tsx`. *(Note: `HomePage.tsx` exists as an unused Phase 1 file and is not wired into `AppRoutes.tsx`.)*
- **`routes/`:**
  - `AppRoutes.tsx` — Public routes (`/`, `/chat`, `/leaderboard`, `/login`, `/signup`), authenticated routes (`/ask`, `/account`), and role-restricted route (`/predictions`, `allowedRoles={['FAN']}`).
  - `ProtectedRoute.tsx` — UX route guard enforcing auth/role checks.
- **`components/`:**
  - `scoreboard/` — `LiveScoreboard.tsx`, `RecentBallsBar.tsx`
  - `feed/` — `BallFeed.tsx`, `BallItem.tsx`
  - `summary/` — `InningsSummaryCard.tsx`
  - `predictions/` — `PredictionPanel.tsx`
  - `leaderboard/` — `LeaderboardPanel.tsx`
  - `chat/` — `FanChatPanel.tsx`
  - `ask/` — `AskMatchPanel.tsx`, `VoiceMicButton.tsx`
  - `admin/` — `AdminSimulatePanel.tsx`
  - `layout/` — `ConnectionBanner.tsx`, `MainLayout.tsx`
  - `ui/` — `StateViews.tsx`
- **`hooks/`:**
  - `useMatchWebSocket.ts` — Native browser `WebSocket` client with exponential backoff + jitter (`500 ms` base, `15 s` max), typed event parsing (`ball`, `sync_complete`, `leaderboard_updated`, `chat`, `commentary`, `innings_summary`), and watermark advancement only after successful `onBall` handling.
  - `useVoiceInput.ts` — Browser Web Speech API hook (`SpeechRecognition` / `webkitSpeechRecognition`, `lang='en-IN'`, `maxLength=300`, graceful unmount abort and error mapping).
  - `useAuth.ts` — Auth context consumer.
- **`services/`:**
  - `apiClient.ts` — Axios instance (`baseURL = VITE_API_BASE_URL || 'http://localhost:8080'`, default `timeout: 5000 ms`, dedicated `AI_REQUEST_TIMEOUT_MS = 18_000` ms for synchronous AI-backed calls `sendChatMessage` and `askMatch`, automatic `Bearer` header injection, `401` logout handler excluding login/signup).
  - Feature services: `authService.ts`, `matchService.ts`, `predictionService.ts`, `chatService.ts`, `askService.ts`, `healthService.ts`.
- **`utils/`:**
  - `chatMerge.ts` — Deduplicates chat messages by `id` and sorts by `createdAt` ascending (tie-break by `id`).
  - `summaryMerge.ts` — Deduplicates innings summaries by `(matchId, cycleNumber, innings)` and sorts chronologically.
  - `ballDisplay.ts` — Display helpers for deliveries.

### Responsive Panel Lifecycle
`MatchCentreLive` uses a **single shared `activeTab` state** for both the mobile bottom navigation bar (`Feed | Predict | Table | Chat | Ask AI`) and desktop tab bar (`Predict | Table | Chat | Ask AI`), ensuring zero duplicate component instances or duplicate WebSocket connections.

---

## 4. Backend Architecture

**Stack:** Java 21, Spring Boot 3.4.1, Spring Web, Spring Security, Spring Data JPA/Hibernate, Spring Validation, Spring WebSocket, Spring Data Redis (optional at runtime), Spring Boot Actuator, Flyway, PostgreSQL 16, `jjwt 0.12.6`.

### Package Structure (`backend/src/main/java/com/krikbuzz/`)
- **`config/`:** `WebSocketConfig`, `CorsConfig`, `PasswordConfig`, `AdminSeeder`, `SchedulingConfig`, `RateLimiterConfig`, `RedisConfig`, `CommentaryExecutorConfig`, `InningsSummaryExecutorConfig`.
- **`security/`:** `JwtService`, `JwtAuthFilter`, `UserPrincipal`, `RestAuthEntryPoint` (`401`), `RestAccessDeniedHandler` (`403`), `SecurityConfig`.
- **`controller/`:** Thin REST adapters (`HealthController`, `AuthController`, `MatchController`, `PredictionController`, `LeaderboardController`, `ChatController`, `AskController`, `InningsSummaryController`).
- **`service/`:** Core domain logic (`ScoringEngine`, `CricketRoster`, `BallService`, `BallSimulatorService`, `MatchService`, `PredictionService`, `PredictionScoringService`, `LeaderboardService`, `ChatService`, `ModerationService`, `ProfanityFilter`, `RateLimiterService`, `InMemoryRateLimiter`, `RedisRateLimiter`, `CommentaryService`, `CommentaryEventListener`, `CommentaryRecoveryService`, `InningsSummaryService`, `InningsSummaryEventListener`, `MatchQueryFacade`, `AskMatchService`, `AuthService`).
- **`websocket/`:** `MatchWebSocketHandler`, `MatchHandshakeInterceptor`, `SubscriptionRegistry`, `BallReplayService`, `BallEventBroadcastListener`, `PredictionScoringListener`, `MatchEventPublisher`, `LocalMatchEventPublisher`, `RedisMatchEventPublisher`, `RedisMatchEventSubscriber`, `WsEvent`.
- **`ai/`:** Reusable provider-agnostic layer (`client/`: `AIProviderClient`, `GeminiAIClient`, `GroqAIClient`, `OllamaAIClient`, `AIErrorClassifier`; `config/`: `AIProperties`, `AIConfiguration`, `CommentaryProperties`, `CommentaryCutoffConfig`; `dto/`: `AICallOptions`, `AIResponse`; `exception/`: `AIProviderCallException`, `AIProviderUnavailableException`; `service/`: `AIRouterService`).
- **`entity/` & `repository/`:** 8 JPA entities mapped directly to Flyway V1–V3 schema with `spring.jpa.hibernate.ddl-auto: validate` and `spring.jpa.open-in-view: false`.

---

## 5. Database Design and Relationships

Schema is managed by **Flyway** (`classpath:db/migration`):
- `V1__init_schema.sql` — 7 core tables, constraints, and indexes (no `IF NOT EXISTS` so mismatches fail fast).
- `V2__seed_demo_match.sql` — Idempotent seed for match `id='demo'` (`India vs Australia — Live Demo`, `ON CONFLICT (id) DO NOTHING`).
- `V3__add_innings_summaries.sql` — `innings_summaries` table for G2.

```mermaid
erDiagram
    MATCHES ||--o{ BALLS : records
    MATCHES ||--o{ PREDICTIONS : accepts
    MATCHES ||--o{ USER_MATCH_SCORES : ranks
    MATCHES ||--o{ CHAT_MESSAGES : hosts
    MATCHES ||--o{ COMMENTARIES : narrates
    MATCHES ||--o{ INNINGS_SUMMARIES : summarizes
    USERS ||--o{ PREDICTIONS : submits
    USERS ||--o{ USER_MATCH_SCORES : earns
    USERS ||--o{ CHAT_MESSAGES : posts
    BALLS ||--|| COMMENTARIES : describes

    USERS {
        UUID id PK
        VARCHAR email UK
        VARCHAR password_hash
        VARCHAR name
        VARCHAR role "FAN | ADMIN"
        TIMESTAMPTZ created_at
    }
    MATCHES {
        VARCHAR id PK
        VARCHAR title
        VARCHAR team_a
        VARCHAR team_b
        VARCHAR status "LIVE | INNINGS_BREAK | COMPLETED"
        INT total_overs_limit
        INT current_cycle
        INT current_innings "1 | 2"
        INT target_runs
        BIGINT last_seq
    }
    BALLS {
        UUID id PK
        VARCHAR match_id FK
        INT cycle_number
        BIGINT seq UK "per match_id"
        INT innings "1 | 2"
        INT over_number
        INT ball_in_over
        VARCHAR batsman
        VARCHAR bowler
        INT runs_off_bat
        INT extra_runs
        VARCHAR extra_type "NONE|WIDE|NO_BALL|BYE|LEG_BYE"
        BOOLEAN is_wicket
        VARCHAR wicket_type
        BOOLEAN is_legal
    }
    PREDICTIONS {
        UUID id PK
        VARCHAR match_id FK
        INT cycle_number
        UUID user_id FK
        INT innings
        INT over_number
        VARCHAR bucket "0-5 | 6-10 | 11+"
        INT actual_runs
        INT points_awarded
        BOOLEAN scored
    }
    USER_MATCH_SCORES {
        VARCHAR match_id PK,FK
        UUID user_id PK,FK
        INT total_points
        INT predictions_scored
        INT exact_hits
        TIMESTAMPTZ last_scored_at
    }
    CHAT_MESSAGES {
        UUID id PK
        VARCHAR match_id FK
        UUID user_id FK
        VARCHAR user_name
        TEXT message_text
        VARCHAR moderation_status "APPROVED"
        VARCHAR moderation_provider
    }
    COMMENTARIES {
        UUID id PK
        UUID ball_id FK,UK
        VARCHAR match_id FK
        BIGINT seq
        TEXT text
        VARCHAR provider "GEMINI|GROQ|OLLAMA|FALLBACK"
    }
    INNINGS_SUMMARIES {
        UUID id PK
        VARCHAR match_id FK
        INT cycle_number
        INT innings "1 | 2"
        JSONB highlights
        VARCHAR provider
    }
```

### Key Indexes & Constraints
- `balls`: `uk_balls_match_seq (match_id, seq)` (also serves as the replay index) and `idx_balls_match_cycle_inn (match_id, cycle_number, innings, over_number)`.
- `predictions`: `uk_predictions_user_over (user_id, match_id, cycle_number, innings, over_number)` and partial index `idx_pred_unscored WHERE scored = FALSE`.
- `user_match_scores`: `idx_leaderboard (match_id, total_points DESC, exact_hits DESC, last_scored_at ASC)`.
- `chat_messages`: `idx_chat_match_time (match_id, created_at DESC)`.
- `commentaries`: `uk_commentaries_ball (ball_id)` and `idx_comm_match_seq (match_id, seq)`.
- `innings_summaries`: `uk_innings_summaries (match_id, cycle_number, innings)`.

---

## 6. Authentication and Authorization

- **Stateless JWT (`JwtService`, `JwtAuthFilter`):** Signed HS256 using `JWT_SECRET` (no hardcoded default), configurable expiration `JWT_EXPIRATION_MS` (default `86400000` ms / 24h).
- **Password hashing:** BCrypt (`PasswordConfig`).
- **Roles:** `FAN` and `ADMIN` (enforced via `CHECK (role IN ('FAN', 'ADMIN'))` in PostgreSQL and server-side rules in `SecurityConfig`).
- **Privilege escalation protection:** Public `POST /api/auth/signup` always assigns `FAN`. `AdminSeeder` provisions an initial `ADMIN` strictly from `ADMIN_EMAIL` / `ADMIN_PASSWORD` / `ADMIN_NAME` and never overwrites an existing user's role or credentials.
- **Endpoint access policy (`SecurityConfig`):**
  - Public: `/api/health`, `/actuator/health`, `/api/auth/signup`, `/api/auth/login`, `/ws`, and `GET` on `/api/matches`, `/api/matches/*/balls`, `/api/matches/*/leaderboard`, `/api/matches/*/chat`, `/api/matches/*/summaries`, `/api/leaderboard`, `/api/leaderboard/*`.
  - `ROLE_ADMIN` only: `POST /api/matches/*/simulate`.
  - `ROLE_FAN` only: `POST /api/matches/*/predictions`.
  - Authenticated (`FAN` or `ADMIN`): `POST /api/matches/*/chat`, `POST /api/matches/*/ask`, `GET /api/matches/*/predictions/me`, `GET /api/predictions/me`.
- **Error responses:** `RestAuthEntryPoint` (`401`) and `RestAccessDeniedHandler` (`403`).

---

## 7. Live Match Scoring and Simulation

- **Authoritative scoring (`ScoringEngine`):** Pure static functions shared across REST, simulator, WebSocket events, and `MatchQueryFacade`.
  - `isLegalDelivery(extraType)`: returns `false` for `WIDE` and `NO_BALL`.
  - `calculateBallTeamRuns`: `runs_off_bat + extra_runs`.
  - `formatOvers`: integer base-6 display (`legalBalls / 6 + "." + legalBalls % 6`, e.g., `15.2`).
  - `calculateRunRate`: `totalRuns / (legalBalls / 6.0)` rounded `HALF_UP` to 2 decimals (`0.0` when `legalBalls <= 0`).
  - `isInningsComplete`: `wickets >= 10`, `legalBalls >= totalOversLimit * 6`, or innings 2 reaches `targetRuns`.
- **Concurrency & monotonicity (`BallService`):**
  - Scheduled ticks (`BallSimulatorService`, gated by `app.simulator.enabled`, default `3000 ms`) call `simulateTickIfLeader(matchId)` using non-blocking `pg_try_advisory_xact_lock(hashtext('krikbuzz_sim_' || :matchId))` + `matchRepository.findByIdForUpdate(matchId)`.
  - Manual admin deliveries (`simulateManualDelivery`) acquire blocking `pg_advisory_xact_lock` on the same key so manual and automatic ticks never conflict.
  - `last_seq` increments monotonically forever across cycles; when a match completes, `current_cycle` increments and `current_innings` resets to `1` without resetting `seq`.
  - `BallCommittedEvent` is published inside the transaction and consumed strictly `AFTER_COMMIT` by downstream listeners.

---

## 8. WebSocket Communication and Reconnection

- **Raw endpoint:** `/ws?matchId=<id>&since=<seq>` registered in `WebSocketConfig` (origins from `app.cors.allowed-origins`). Handshake validation runs in `MatchHandshakeInterceptor`.
- **Event envelope (`WsEvent`):**
  - `ball` (`seq` set, includes full `BallDto` + authoritative `ScoreboardDto`)
  - `sync_complete` (`lastSeq`)
  - `leaderboard_updated` (`innings`, `completedOver`)
  - `chat` (`seq = null`, `message`)
  - `commentary` (`seq = null`, `ballId`, `ballSeq`, `text`)
  - `innings_summary` (`seq = null`, `cycleNumber`, `innings`, `highlights`, `provider`)
- **Race-safe `REPLAYING -> LIVE` protocol (`SubscriptionRegistry`):**
  1. Register the session **first** in `REPLAYING` mode with `lastSentSeq = since` (no global lock held during DB or network I/O).
  2. Incoming live events are appended to a per-session bounded buffer (`DEFAULT_MAX_BUFFER_SIZE = 500`).
  3. Query PostgreSQL for missed balls (`match_id = :matchId AND seq > :since ORDER BY seq ASC`) via `BallReplayService`.
  4. Send historical balls in strictly ascending `seq` order, updating `lastSentSeq`.
  5. Under the **per-session lock**, drain buffered events sorted by `seq` (nulls last), discarding any event with `seq != null && seq <= lastSentSeq`.
  6. Atomically transition mode to `LIVE` and emit `sync_complete` with the final `lastSeq`.
- **Overflow protection:** If the 500-event buffer fills during replay, the session transitions to `CLOSED`, buffer is cleared, and the socket closes with status `1013` so the client reconnects from its last processed `seq`.
- **Chat reconnect recovery (frontend):** Because `chat` events carry `seq = null`, both `MatchCentrePage` and `ChatPage` trigger `getRecentChat(matchId, 50)` inside `onSyncComplete` and merge results via `mergeChatMessages` with a monotonic request-ID guard.

---

## 9. Redis Pub/Sub and Distributed Rate Limiting

Controlled by `app.realtime.broker` (`local` default, or `redis`):

- **Local mode (`matchIfMissing = true`):**
  - `LocalMatchEventPublisher` dispatches directly to the local `SubscriptionRegistry`.
  - `RateLimiterConfig` creates two isolated `InMemoryRateLimiter` beans: `chatRateLimiter` (`@Primary`, `5 / 10s`) and `askRateLimiter` (`10 / 60s`).
  - `management.health.redis.enabled` defaults to `false`, so `/actuator/health` stays `UP` without Redis running.
- **Redis mode (`app.realtime.broker=redis`):**
  - `RedisConfig` subscribes a `RedisMessageListenerContainer` to `PatternTopic("krikbuzz:match:*")` (configurable `app.realtime.redis.auto-startup`, default `true`).
  - `RedisMatchEventPublisher` serializes `WsEvent` JSON and publishes **only** to `krikbuzz:match:{matchId}` — it deliberately does **not** also publish to the local `SubscriptionRegistry`, preventing duplicate delivery of `seq = null` events (`chat`, `commentary`, `leaderboard_updated`, `innings_summary`) via self-echo.
  - `RedisMatchEventSubscriber` deserializes messages and forwards them to the local `SubscriptionRegistry`.
  - `RedisRateLimiter` runs an atomic Lua sliding-window script over a Redis sorted set (`ZREMRANGEBYSCORE`, `ZCARD`, `ZRANGE`, `ZADD`, `PEXPIRE`) with isolated key prefixes (`krikbuzz:rl:chat:` for `5 / 10s`, `krikbuzz:rl:ask:` for `10 / 60s`).
- **Failure handling:**
  - `RedisMatchEventPublisher` catches serialization/runtime failures and logs a warning without failing simulation or REST APIs.
  - `RedisMatchEventSubscriber` drops empty/malformed payloads safely.
  - `RedisRateLimiter` fails open safely with a warning log if Redis is unreachable or returns an unexpected result.
- **Isolated local Redis:** Defined in `docker-compose.yml` as `krikbuzz-redis` (`redis:7-alpine`) bound to `127.0.0.1:6380:6379` in `krikbuzz_net`.

---

## 10. AI Integration and Provider Fallback

- **Abstraction (`com.krikbuzz.ai.*`):** `AIProviderClient` interface returning `AIResponse(provider, text, latencyMs)` for `generate(prompt, AICallOptions)`. All business services call `AIRouterService`, never vendor clients directly.
- **Provider priority:**
  1. `GeminiAIClient` — Google Gemini REST API (`/v1beta/models/{model}:generateContent`), API key sent in `x-goog-api-key` header. Default model: `gemini-3.8-flash`.
  2. `GroqAIClient` — Groq OpenAI-compatible REST API (`/openai/v1/chat/completions`), Bearer auth. Default model: `openai/gpt-oss-20b`. Sends `reasoning_effort: "low"` specifically for `openai/gpt-oss-20b` (omitted for other models). Logs sanitized `finish_reason` and numeric token usage at `DEBUG` on empty `message.content`.
  3. `OllamaAIClient` — Optional local provider (`OLLAMA_ENABLED=false` by default).
- **HTTP timeouts (`application.yml`):** `AI_CONNECT_TIMEOUT_MS=2000`, `AI_READ_TIMEOUT_MS=6000`.
- **Error classification (`AIErrorClassifier`):**
  - Retryable (triggers fallback): `429` (`RATE_LIMITED`), `401`/`403` (`AUTH_ERROR`), `404` (`MODEL_NOT_FOUND`), `>= 500` (`SERVER_ERROR`), timeouts (`TIMEOUT`), transport errors (`CONNECTION_ERROR`), empty/malformed responses.
  - Non-retryable (stops immediately): `400` and other non-auth/non-404 `4xx` (`CLIENT_ERROR`).
- **Output-token budgets (`AICallOptions`):**
  - `CommentaryService`: `256`
  - `ModerationService`: `256`
  - `AskMatchService`: `128`
  - `InningsSummaryService`: `512`

---

## 11. Predictions and Leaderboard

- **Eligibility & locking (`PredictionService`):**
  - Restricted to `ROLE_FAN` (`ADMIN` receives `403`).
  - Acquires `matchRepository.findByIdForUpdate(matchId)` — the **same** row lock used by `BallService` — preventing races against the first ball of the over.
  - Rejects when match is not `LIVE`, innings does not match `current_innings`, or **any** delivery (legal, wide, or no-ball) already exists for `(matchId, cycle, innings, overNumber)`.
  - Duplicate submissions return `409` (enforced by lookup + DB constraint `uk_predictions_user_over`).
- **Scoring (`PredictionScoringService`):**
  - Triggered by `PredictionScoringListener` (`AFTER_COMMIT` when `overCompleted == true`), plus startup crash recovery via `ApplicationReadyEvent`.
  - Runs in a `REQUIRES_NEW` transaction template using an atomic conditional update (`WHERE id = :id AND scored = false`) and upserts `user_match_scores` in the same transaction so points are never awarded twice.
  - Buckets (`0-5`, `6-10`, `11+`): ordinal diff `0` → `10` pts, diff `1` → `3` pts, diff `2` → `0` pts.
  - Broadcasts `WsEvent.leaderboardUpdated`.

---

## 12. Fan Chat and Moderation

- **Flow (`ChatService.sendMessage`):** Intentionally **not** `@Transactional` on the outer method so AI moderation never holds a DB connection.
  1. Check match exists (`404`).
  2. Consume `chatRateLimiter` (`5 / 10s` per user → `429` with `Retry-After`) before calling AI.
  3. Run `ModerationService.moderateOrThrow(text)`: deterministic `ProfanityFilter` first (`422`), then `AIRouterService` moderation prompt (`422` if disallowed, **`503` fail-closed** if all AI providers are unavailable).
  4. Persist `APPROVED` row in a short `TransactionTemplate` block and publish `WsEvent.chat` in `afterCommit()`.
- **History (`GET /api/matches/{id}/chat?limit=50`):** Returns latest messages (max `100`) reversed into chronological ascending order.

---

## 13. AI Commentary and Innings Summary

### Asynchronous Ball Commentary (`CommentaryService`)
- Controlled by `app.commentary.enabled` (`CommentaryEventListener` and `CommentaryRecoveryService`).
- Dispatched `AFTER_COMMIT` to dual bounded executors (`CommentaryExecutorConfig`, **never** `CallerRunsPolicy`):
  - `commentaryAiExecutor` (`core=2`, `max=2`, `queue=50`) — calls `AIRouterService` outside DB transactions.
  - `commentaryFallbackExecutor` (`core=1`, `max=1`, `queue=200`) — persists deterministic `FALLBACK` commentary on AI queue overflow.
- Atomic `INSERT ... ON CONFLICT (ball_id) DO NOTHING` guarantees 1 row and 1 `WsEvent.commentary` (`seq = null`) broadcast per ball.
- `CommentaryRecoveryService` runs on startup and every `30 s` (`pg_try_advisory_xact_lock('krikbuzz_comm_recovery')`) for balls `>= APP_COMMENTARY_CUTOFF_TIMESTAMP`. `CommentaryCutoffConfig` fails fast in the `prod` profile if the cutoff timestamp is unset or invalid.

### AI Innings Summary (`InningsSummaryService` — G2)
- `InningsSummaryEventListener` (`AFTER_COMMIT`) triggers only when `event.inningsCompleted() == true`, dispatching asynchronously to `inningsSummaryExecutor` (`core=1`, `max=2`, `queue=20`, no `CallerRunsPolicy`). Startup recovery queues missing summaries for `INNINGS_BREAK` / `COMPLETED` matches.
- Loads cycle- and innings-isolated stats via `MatchQueryFacade.loadInningsSnapshot(matchId, cycleNumber, innings)`.
- Validates AI output contains **exact 3 concise lines** (`<= 220` chars each) and every numeric token (`\d+(?:\.\d+)?`) exists in the snapshot's verified numeric set; otherwise stores a deterministic 3-highlight fallback (`provider = "FALLBACK"`).
- Atomic `INSERT INTO innings_summaries ... ON CONFLICT (match_id, cycle_number, innings) DO NOTHING` broadcasts `WsEvent.inningsSummary` (`seq = null`) only when `rows == 1`.

---

## 14. Ask the Match AI and Voice Input

- **Backend (`AskMatchService` + `MatchQueryFacade`):**
  - Protected by JWT and dedicated `askRateLimiter` (`10 / 60s` per user).
  - Outer method is **not** `@Transactional`.
  - Official cricket rules in `MatchQueryFacade`: batter runs from `runs_off_bat` only; balls faced excludes `WIDE`; bowler runs exclude `BYE`/`LEG_BYE`; bowler wickets exclude `RUN_OUT` and other non-bowler dismissals.
  - Direct deterministic intents (zero LLM calls): **batting team**, **bowling team**, **current/last bowler**, **current/last batter**, and ambiguous-player clarification.
  - Statistical intents (`top scorer`, `run rate`, `extras`, `recent`, player-specific batter/bowler stats, `wickets`, `overs`, `score/status/match`): deterministic Java fact + optional digit-free qualitative note from `AIRouterService` (rejected if it contains **any** digit `\d` or exceeds 140 chars).
  - Out-of-scope / speculative questions (e.g., `"who will win"`, weather, toss, pitch, umpire, stadium, career stats, prompt injections) return the exact refusal `"I don't have sufficient match data to answer this question."` without calling any LLM.
- **Voice Input (Bonus):**
  - `useVoiceInput.ts` + `VoiceMicButton.tsx` integrated into both `AskMatchPanel` and `AskPage`.
  - Uses browser-native Web Speech API (`lang='en-IN'`), auto-populates and submits spoken text to `POST /api/matches/{id}/ask`, and hides gracefully on unsupported browsers.

---

## 15. API Overview

### REST Endpoints
| Method | Path | Auth / Role | Controller |
|---|---|---|---|
| `GET` | `/api/health` | Public | `HealthController` |
| `GET` | `/actuator/health` (`/actuator/health/**`) | Public | Spring Actuator |
| `POST` | `/api/auth/signup` | Public (`FAN`) | `AuthController` |
| `POST` | `/api/auth/login` | Public | `AuthController` |
| `GET` | `/api/matches` | Public | `MatchController` |
| `GET` | `/api/matches/{id}/balls` | Public | `MatchController` |
| `POST` | `/api/matches/{id}/simulate` | `ADMIN` | `MatchController` |
| `POST` | `/api/matches/{id}/predictions` | `FAN` | `PredictionController` |
| `GET` | `/api/matches/{id}/predictions/me` | Authenticated | `PredictionController` |
| `GET` | `/api/predictions/me` | Authenticated | `PredictionController` |
| `GET` | `/api/matches/{id}/leaderboard` | Public | `LeaderboardController` |
| `GET` | `/api/leaderboard/{matchId}` | Public | `LeaderboardController` |
| `GET` | `/api/leaderboard` | Public | `LeaderboardController` |
| `GET` | `/api/matches/{id}/chat` | Public | `ChatController` |
| `POST` | `/api/matches/{id}/chat` | Authenticated | `ChatController` |
| `POST` | `/api/matches/{id}/ask` | Authenticated | `AskController` |
| `GET` | `/api/matches/{id}/summaries` | Public | `InningsSummaryController` |

### WebSocket Endpoint
- `WS /ws?matchId=<id>&since=<seq>` — Raw Spring WebSocket (`WebSocketConfig`).

---

## 16. Testing Strategy

- **Backend (`backend/src/test/java/com/krikbuzz/`, 30 test classes):**
  - Unit tests: `ScoringEngineTest`, `AuthServiceTest`, `JwtServiceTest`, `AskMatchServiceTest`, `CommentaryServiceTest`, `CommentaryCutoffConfigTest`, `InningsSummaryServiceTest`, `ModerationServiceTest`, `ProfanityFilterTest`, `PredictionScoringServiceTest`, `InMemoryRateLimiterTest`, `RedisRateLimiterTest`, `GeminiAIClientTest`, `GroqAIClientTest`, `AIRouterServiceTest`, `SubscriptionRegistryTest`, `RedisMatchEventPublisherTest`, `RedisMatchEventSubscriberTest`, `RealtimeBrokerModeContextTest`.
  - Integration tests (Spring Boot + PostgreSQL / MockMvc / WS): `SchemaRepositoryIntegrationTest`, `HealthControllerTest`, `AuthControllerIntegrationTest`, `MatchControllerIntegrationTest`, `BallServiceIntegrationTest`, `MatchWebSocketIntegrationTest`, `PredictionIntegrationTest`, `ChatControllerIntegrationTest`, `AskControllerIntegrationTest`, `CommentaryIntegrationTest`, `InningsSummaryIntegrationTest`.
  - Last verified run: **`112/112` passed, `0` failures, `0` errors**.
- **Load & Replay Testing (`load-tests/`):**
  - `ws-load-test.mjs` — Node.js 24 native WebSocket test (50 simultaneous clients, 10 forced disconnects & replay): verified **`0` missing, `0` duplicates, `0` out-of-order, `p95 = 9.16 ms`**.
  - `k6-ws-load-test.js` — Equivalent k6 script for environments with `k6` installed.
- **Frontend:**
  - Verified via `npm run build` (`tsc -b && vite build`). No Vitest/Jest component test runner is currently installed in `frontend/package.json`.

---

## 17. Technical Decisions and Trade-offs

| Decision | Trade-off |
|---|---|
| **Raw Spring WebSocket (`/ws`) over Socket.IO** | Matches the required `/ws?matchId&since` contract directly with lower overhead; client implements backoff/jitter and replay dedup directly. |
| **PostgreSQL advisory locks + `FOR UPDATE`** | Guarantees single-leader simulation and race-free prediction locking across instances without needing a separate lock service; slightly higher DB lock contention under extreme write rates. |
| **Redis-only publish in `redis` mode** | Eliminates double-delivery of `seq = null` events via self-echo; adds one local network hop on the publishing instance. |
| **Fail-closed chat moderation (`503`)** | Guarantees unmoderated text never reaches PostgreSQL or fans; trades chat availability during total AI outages. |
| **Fail-open Redis rate limiter** | Keeps chat/Ask AI available during transient Redis hiccups; temporarily suspends rate limiting until Redis recovers. |
| **Deterministic Ask AI + digit-free LLM note** | Makes fabricated or swapped numeric stats mathematically impossible; limits phrasing flexibility to supported keyword intents. |
| **Token-presence validation on Innings Summary** | Blocks invented numbers cheaply; does not semantically verify which player a valid number belongs to (deterministic fallback covers failures). |
| **Dual bounded executors (no `CallerRunsPolicy`)** | Protects the simulator/scoring thread from slow AI latency; under extreme sustained overflow, relies on the 30s recovery sweep for deterministic backfill. |

---

## 18. Current Limitations and Future Improvements

- **Live multi-instance Redis test pending:** G1 is implemented and covered by unit/context tests, but has not yet been executed end-to-end across two live Spring Boot processes connected to Redis.
- **Semantic grounding in Innings Summary:** Tighten prompt/post-validation (or generate highlight #1 deterministically) to avoid phrasing quirks such as referring to innings 1's target as chased.
- **AI provider cooldown / selective commentary:** Add a provider-level `429` cooldown circuit breaker in `AIRouterService` and restrict automatic commentary AI calls to high-impact balls (wickets, boundaries, over ends) to preserve free-tier API quota.
- **Cursor-based chat history:** `GET /api/matches/{id}/chat?limit=50` has no cursor, so a burst of >50 messages during a single disconnect can leave a gap older than the returned window.
- **Per-session WS serialization:** `MatchWebSocketHandler` serializes `WsEvent` inside each session's send callback; fine for 50 clients, should serialize once per broadcast at larger scale.
- **Frontend automated tests:** Add Vitest + React Testing Library for component and hook tests (`useMatchWebSocket`, `useVoiceInput`, `InningsSummaryCard`).
- **Deployment artifacts:** `backend/Dockerfile` and `backend/.dockerignore` are completed, committed, and smoke-tested (`SPRING_PROFILES_ACTIVE=prod`); `README.md` has been updated locally (not yet committed); cloud hosting setup and frontend SPA fallback configuration remain pending.
