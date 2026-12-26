# Krikbuzz Live

A mobile-first live cricket match centre with real-time WebSocket ball-by-ball updates, over-run predictions, leaderboard, moderated fan chat, AI commentary, grounded **Ask the Match AI** (with **Voice Input**), and automatic **AI Innings Summaries**.

See [ARCHITECTURE.md](./ARCHITECTURE.md) for system diagrams, ER/data model, race-safe replay protocol, concurrency locking, AI fallback design, and trade-offs.

---

## Live Demo

> **Live URL:** _TODO — add deployed frontend URL after Phase 14 deployment_
>
> | Service | URL |
> |---|---|
> | Frontend (Web App) | `https://<your-frontend-domain>` _(pending deploy)_ |
> | Backend API Health | `https://<your-backend-domain>/api/health` _(pending deploy)_ |
> | Actuator Health | `https://<your-backend-domain>/actuator/health` _(pending deploy)_ |
> | WebSocket Endpoint | `wss://<your-backend-domain>/ws?matchId=demo&since=0` _(pending deploy)_ |

---

## Feature Status

| ID | Feature | Status | Notes |
|---|---|---|---|
| **M1** | Authentication & Roles (`FAN` / `ADMIN`) | **Complete** | BCrypt + HS256 JWT; public signup forces `FAN`; env-driven `AdminSeeder`; `401`/`403` RBAC |
| **M2** | Live Feed, Scoreboard & Simulator | **Complete** | Authoritative `ScoringEngine`, monotonic `seq`, base-6 overs (`15.2`), wide/no-ball rules, 3s looping `demo` match |
| **M3** | Raw WebSocket & Reconnect Replay | **Complete** | `/ws?matchId=demo&since=<seq>`, `REPLAYING` → 500-event buffer → DB replay → locked drain → `LIVE` + `sync_complete` |
| **M4** | Predictions & Leaderboard | **Complete** | `0-5`, `6-10`, `11+`, pre-over `FOR UPDATE` lock, `409` duplicates, `10/3/0` scoring, `REQUIRES_NEW` exactly-once upsert |
| **M5** | Live Fan Chat & AI Moderation | **Complete** | Real-time broadcast, `5/10s` rate limit (`429`), profanity filter (`422`), fail-closed AI moderation (`503`), `onSyncComplete` recovery |
| **M6-A** | Async AI Ball Commentary | **Complete** | Dual bounded executors (no `CallerRunsPolicy`), `ON CONFLICT (ball_id) DO NOTHING`, deterministic `FALLBACK`, 30s recovery + `prod` cutoff |
| **M6-B** | Ask the Match AI (Zero-Hallucination) | **Complete** | SQL-grounded `MatchQueryFacade`, direct zero-LLM intents (batting/bowling team, current bowler/batter), digit-free optional AI note, exact refusal |
| **G1** | Redis Pub/Sub & Distributed Rate Limiting | **Implemented (local verified)** | Toggle via `APP_REALTIME_BROKER=redis`, `krikbuzz:match:*` Pub/Sub, Lua ZSET rate limiter; unit/context tests passed *(live 2-instance Redis check pending)* |
| **G2** | AI Innings Summary | **Complete** | 3 grounded highlights at `inningsCompleted`, numeric check + `FALLBACK`, `ON CONFLICT (match_id, cycle_number, innings) DO NOTHING` |
| **Bonus** | Voice-Based Ask the Match | **Complete** | Browser Web Speech API (`en-IN`) mic button in both `AskMatchPanel` & `AskPage` (best in Chrome/Edge) |

---

## Test Login Instructions

No real passwords or secrets are committed to this repository.

- **`FAN` Account (Self-Service Signup):**
  1. Open the app → **Sign up** (`/signup`).
  2. Enter any name, email, and password.
  3. Public signup always assigns role **`FAN`** (allows predictions, chat, Ask AI, and voice Ask).
- **`ADMIN` Account (Environment-Seeded):**
  - Configure `ADMIN_EMAIL`, `ADMIN_PASSWORD`, and `ADMIN_NAME` in your backend environment (never committed to Git).
  - On startup, `AdminSeeder` provisions that `ADMIN` account only if the email does not already exist (never overwrites an existing user).
  - Use it at `/login` to access the **Admin Simulate** panel (`POST /api/matches/demo/simulate`).
- **Role Restrictions to Verify:**
  - `FAN` calling `POST /api/matches/demo/simulate` → `403 Forbidden`
  - `ADMIN` calling `POST /api/matches/demo/predictions` → `403 Forbidden`

---

## Technology Stack

- **Frontend:** React 18, TypeScript, Vite 6, Tailwind CSS 3, Axios, React Router 6, Web Speech API (native browser `WebSocket`, no Socket.IO)
- **Backend:** Java 21, Spring Boot 3.4.1, Spring Web, Spring Security, `jjwt 0.12.6`, Spring Data JPA/Hibernate, Spring Validation, Spring WebSocket, Spring Data Redis (optional), Spring Boot Actuator, Maven
- **Database:** PostgreSQL 16 + Flyway (`V1__init_schema.sql`, `V2__seed_demo_match.sql`, `V3__add_innings_summaries.sql`)
- **AI Layer:** Google Gemini REST API (`gemini-3.8-flash`, primary) → Groq OpenAI-compatible API (`openai/gpt-oss-20b`, fallback) → Ollama (optional local)
- **Scaling & Load Testing:** Redis 7 Pub/Sub + Lua ZSET rate limiting (`app.realtime.broker=redis`), Node.js native WebSocket load tester & k6 script
- **Containerization:** Multi-stage `backend/Dockerfile` (`maven:3.9-eclipse-temurin-21` → `eclipse-temurin:21-jre-alpine`, non-root `spring` user)

---

## Project Structure

```text
krikbuzz-live/
├── frontend/                  # React + TypeScript + Vite + Tailwind CSS
│   ├── public/
│   ├── src/
│   │   ├── components/        # scoreboard, feed, summary, predictions, leaderboard, chat, ask (+ VoiceMicButton), admin, layout, ui
│   │   ├── context/           # AuthContext
│   │   ├── hooks/             # useAuth, useMatchWebSocket, useVoiceInput
│   │   ├── layouts/           # MainLayout
│   │   ├── pages/             # MatchCentrePage, ChatPage, LeaderboardPage, PredictionsPage, AskPage, LoginPage, SignupPage
│   │   ├── routes/            # AppRoutes, ProtectedRoute
│   │   ├── services/          # apiClient (5s default / 18s AI timeout), auth, match, prediction, chat, ask, health
│   │   ├── types/
│   │   └── utils/             # ballDisplay, chatMerge, summaryMerge
│   ├── .env.example
│   └── package.json
├── backend/                   # Java 21 + Spring Boot 3.4.1 + Maven
│   ├── src/main/java/com/krikbuzz/
│   │   ├── ai/                # Provider-agnostic AI client, router, error classifier, cutoff config
│   │   ├── config/            # WebSocket, CORS, Redis, rate limiters, executors, AdminSeeder, scheduling
│   │   ├── controller/        # Thin REST controllers
│   │   ├── dto/
│   │   ├── entity/
│   │   ├── exception/
│   │   ├── repository/
│   │   ├── security/          # SecurityConfig, JwtService, JwtAuthFilter, 401/403 handlers
│   │   ├── service/           # ScoringEngine, Ball/Simulator, Prediction, Chat, Moderation, Commentary, Summary, Ask
│   │   └── websocket/         # MatchWebSocketHandler, SubscriptionRegistry, replay, Local/Redis publishers
│   ├── src/main/resources/
│   │   ├── application.yml
│   │   └── db/migration/      # V1__init_schema.sql, V2__seed_demo_match.sql, V3__add_innings_summaries.sql
│   ├── src/test/java/com/krikbuzz/   # 30 unit & integration test classes
│   ├── .dockerignore
│   ├── .env.example
│   ├── Dockerfile
│   └── pom.xml
├── load-tests/                # ws-load-test.mjs (Node 24) & k6-ws-load-test.js
├── ARCHITECTURE.md            # Diagrams, ER model, design trade-offs
├── docker-compose.yml         # Isolated PostgreSQL 16 (5435) & Redis 7 (6380)
├── .gitignore
└── README.md
```

---

## Prerequisites

- **Java:** 21 (LTS)
- **Maven:** 3.9+
- **Node.js:** 20+ (Node 24 recommended to run `load-tests/ws-load-test.mjs` natively) & **npm** 10+
- **Docker:** For local PostgreSQL (and optional Redis / backend container builds)

---

## Environment Variable Setup (`.env.example` Guide)

Never commit real `.env` files, API keys, or passwords.

### Frontend (`frontend/.env.example`)
```powershell
Copy-Item frontend/.env.example frontend/.env
```
| Variable | Required | Default | Description |
|---|---|---|---|
| `VITE_API_BASE_URL` | Prod | `http://localhost:8080` | Backend HTTP/HTTPS base URL |
| `VITE_WS_BASE_URL` | Prod | `ws://localhost:8080/ws` | Backend WS/WSS endpoint |

### Backend (`backend/.env.example`)
```powershell
Copy-Item backend/.env.example backend/.env
```
| Variable | Required | Default | Description |
|---|---|---|---|
| `SERVER_PORT` | No | `8080` | HTTP server port (`PORT` overrides inside Docker) |
| `DATABASE_URL` | **Yes** | — | PostgreSQL JDBC URL (e.g., `jdbc:postgresql://localhost:5435/krikbuzz`) |
| `DATABASE_USERNAME` | **Yes** | — | PostgreSQL username |
| `DATABASE_PASSWORD` | **Yes** | — | PostgreSQL password |
| `FLYWAY_ENABLED` | No | `true` | Runs Flyway `V1`–`V3` on startup |
| `APP_CORS_ALLOWED_ORIGINS` | Prod | `http://localhost:5173` | Comma-separated allowed origins (REST + WebSocket) |
| `JWT_SECRET` | **Yes** | — | HS256 secret (≥ 32 bytes / 256 bits) |
| `JWT_EXPIRATION_MS` | No | `86400000` | JWT lifetime in ms (24 hours) |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` / `ADMIN_NAME` | For Admin UI | blank / `Admin` | Optional env-seeded `ADMIN` account |
| `APP_SIMULATOR_ENABLED` | No | `true` | Enables continuous `demo` ball simulator |
| `APP_SIMULATOR_MATCH_ID` | No | `demo` | Match ID driven by simulator |
| `APP_SIMULATOR_INTERVAL_MS` | No | `3000` | Delay between simulated deliveries (ms) |
| `GEMINI_API_KEY` | For live AI | blank | Google AI Studio key (`x-goog-api-key` header) |
| `GEMINI_MODEL` | No | `gemini-3.8-flash` | Primary Gemini model ID |
| `GROQ_API_KEY` | Recommended | blank | Groq fallback API key |
| `GROQ_MODEL` | No | `openai/gpt-oss-20b` | Fallback Groq model ID (`reasoning_effort: "low"` applied automatically) |
| `OLLAMA_ENABLED` / `OLLAMA_BASE_URL` / `OLLAMA_MODEL` | No | `false` / `http://localhost:11434` / blank | Optional local dev LLM |
| `AI_CONNECT_TIMEOUT_MS` / `AI_READ_TIMEOUT_MS` | No | `2000` / `6000` | Per-provider HTTP timeouts (ms) |
| `APP_COMMENTARY_ENABLED` | No | `true` | Enables async ball commentary + recovery sweep |
| `APP_COMMENTARY_CUTOFF_TIMESTAMP` | **Yes in `prod`** | blank (warns in dev) | Fixed ISO-8601 UTC instant (e.g., `2026-12-22T16:40:00Z`) |
| `APP_COMMENTARY_RECOVERY_INTERVAL_MS` / `BATCH_SIZE` | No | `30000` / `100` | Recovery sweep cadence and batch limit |
| `APP_REALTIME_BROKER` | No | `local` | `local` (default) or `redis` (G1 Pub/Sub + Lua rate limit) |
| `REDIS_URL` | If `redis` | `redis://localhost:6380` | Redis connection URL |
| `APP_REDIS_HEALTH_ENABLED` | If `redis` | `false` | Enables Actuator Redis health check |

### Root `.env` (for `docker-compose.yml`)
```env
POSTGRES_DB=krikbuzz
POSTGRES_USER=krikbuzz_user
POSTGRES_PASSWORD=<your-strong-local-password>
```

---

## Local Setup & Run Commands

### 1. Start PostgreSQL (and optional Redis)
```powershell
docker compose up -d postgres
docker compose ps
# Optional G1 Redis (127.0.0.1:6380):
# docker compose up -d redis
```

### 2. Start Backend
Spring Boot does not auto-load `.env` files — export variables from `backend/.env` into the process first:
```powershell
cd backend
Get-Content ".env" | ForEach-Object {
    $line = $_.Trim()
    if ($line -and -not $line.StartsWith('#') -and $line -match '^([^#=]+)=(.*)$') {
        [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim(), 'Process')
    }
}
mvn spring-boot:run
```

### 3. Start Frontend
```powershell
cd frontend
npm install
npm run dev
```

### 4. Local URLs
| Service | URL |
|---|---|
| Frontend (Vite) | `http://localhost:5173` |
| Backend API Health | `http://localhost:8080/api/health` |
| Actuator Health | `http://localhost:8080/actuator/health` |
| Raw WebSocket | `ws://localhost:8080/ws?matchId=demo&since=0` |

---

## Testing & Verification

```powershell
# Backend unit & integration tests (PostgreSQL running)
cd backend
mvn test

# Frontend TypeScript check & production build
cd frontend
npm run build

# 50-client simultaneous WebSocket load & reconnect-replay test (backend running)
node load-tests/ws-load-test.mjs
# (k6 equivalent also included at load-tests/k6-ws-load-test.js)

# Backend Docker container build
docker build -t krikbuzz-backend:test ./backend
```

**Latest Verified Results:**
- **Backend (`mvn test`):** `112/112` passed, `0` failures, `0` errors
- **Frontend (`npm run build`):** `126` modules transformed, `exit 0`
- **WebSocket Load Test (`50` clients, `10` forced reconnectors):** `0` missing, `0` duplicates, `0` out-of-order, `p50 = 4.06 ms`, `p95 = 9.16 ms`, `max = 12.98 ms`
- **Docker Smoke Test (`krikbuzz-backend:test`, `SPRING_PROFILES_ACTIVE=prod`):** `/actuator/health` → `200 UP`, `/api/health` → `200 ok` in `9.834s`

---

## AI Usage Log

This project used AI coding assistance as an engineering pair-programmer while keeping architecture approval, code review, live testing, and security checks human-controlled.

| Area | AI Assistance Used For | Human Review & Verification |
|---|---|---|
| **Planning & Architecture** | Drafting `PROJECT_PLAN.md`, `ARCHITECTURE.md`, Mermaid diagrams, phased audits before implementation | Reviewed schema, constraints, trade-offs, and read-only audit checklists before approving each phase |
| **Backend Implementation** | Scaffolding Spring Boot layers (Flyway V1–V3, JWT/RBAC, `ScoringEngine`, `SubscriptionRegistry`, Redis G1, async commentary, G2 summary, `AskMatchService`) | Reviewed diffs/boundaries, verified `ddl-auto=validate`, ran `112/112` backend tests and live API/RBAC checks |
| **AI Provider Integration** | Implementing `AIRouterService` (Gemini → Groq → Ollama), diagnosing retired `404` model IDs, adding `404 → MODEL_NOT_FOUND` fallback, fixing `openai/gpt-oss-20b` `EMPTY_RESPONSE` via token budgets + `reasoning_effort: "low"` | Supplied own API keys via gitignored `.env`, verified live fallback & rate-limit behavior in logs and UI |
| **Frontend & Voice Bonus** | Building React/TS mobile-first Match Centre, `useMatchWebSocket`, chat reconnect merge, `InningsSummaryCard`, and `useVoiceInput` / `VoiceMicButton` | Ran `npm run build`, tested live UI + voice mic in Chrome, verified zero-hallucination refusal |
| **Testing & Containerization** | Writing unit/integration tests, `ws-load-test.mjs`, `backend/Dockerfile` & `.dockerignore` | Verified 50-client WS load test results, `docker build` success, `prod` container smoke test, and clean `.gitignore` / secret scans before commits |
