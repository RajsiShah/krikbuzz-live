# Krikbuzz Live

A mobile-first live cricket match centre with AI-powered commentary, grounded **Ask the Match** Q&A, real-time ball-by-ball WebSocket updates, over-run predictions, leaderboard, and moderated fan chat.

> **Current Stage:** **Phase 1 — Project Setup & Architecture** (baseline monorepo, starter frontend & backend, health check). No database tables, authentication, simulator, chat, or AI features are implemented yet.

---

## Technology Stack

### Frontend
- React 18 + TypeScript
- Vite
- Tailwind CSS
- Axios
- React Router

### Backend
- Java 21
- Spring Boot 3.4.x
- Spring Web, Spring Security, Spring Data JPA, Hibernate
- Spring Validation, Spring WebSocket, Spring Boot Actuator
- Maven

### Database (Schema in Phase 2)
- PostgreSQL
- Flyway (versioned migrations)

### Future Integrations (Not Yet Implemented)
- Google Gemini API (primary AI provider)
- Groq API (fallback AI provider)
- Redis Pub/Sub (optional multi-instance WebSocket scaling)

---

## Project Structure

```text
krikbuzz-live/
├── frontend/                  # React + TypeScript + Vite + Tailwind CSS
│   ├── public/
│   ├── src/
│   │   ├── assets/
│   │   ├── components/
│   │   ├── context/
│   │   ├── hooks/
│   │   ├── layouts/
│   │   ├── pages/
│   │   ├── routes/
│   │   ├── services/
│   │   ├── types/
│   │   ├── utils/
│   │   ├── App.tsx
│   │   ├── index.css
│   │   └── main.tsx
│   ├── .env.example
│   ├── index.html
│   ├── package.json
│   ├── tailwind.config.js
│   ├── tsconfig.json
│   └── vite.config.ts
├── backend/                   # Java 21 + Spring Boot 3.x + Maven
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/krikbuzz/
│   │   │   │   ├── config/
│   │   │   │   ├── controller/
│   │   │   │   ├── dto/
│   │   │   │   ├── entity/
│   │   │   │   ├── exception/
│   │   │   │   ├── repository/
│   │   │   │   ├── security/
│   │   │   │   ├── service/
│   │   │   │   ├── websocket/
│   │   │   │   └── KrikbuzzApplication.java
│   │   │   └── resources/
│   │   │       ├── db/migration/
│   │   │       └── application.yml
│   │   └── test/java/com/krikbuzz/
│   ├── .env.example
│   └── pom.xml
├── docs/                      # Project documentation
├── .gitignore
└── README.md
```

---

## Prerequisites

- **Java:** 21 (LTS)
- **Maven:** 3.9+
- **Node.js:** 20+ (LTS) and **npm** 10+
- **PostgreSQL:** 15+ (local install or Docker container)

---

## Environment Variable Setup

Never commit real `.env` files or credentials.

### Frontend
```powershell
Copy-Item frontend/.env.example frontend/.env
```
| Variable | Description | Example |
|---|---|---|
| `VITE_API_BASE_URL` | Backend base URL | `http://localhost:8080` |
| `VITE_WS_BASE_URL` | Future WebSocket URL | `ws://localhost:8080/ws` |

### Backend
```powershell
Copy-Item backend/.env.example backend/.env
```
Required to boot the backend against PostgreSQL:
| Variable | Description | Example |
|---|---|---|
| `SERVER_PORT` | HTTP server port | `8080` |
| `DATABASE_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://localhost:5435/krikbuzz` |
| `DATABASE_USERNAME` | PostgreSQL username | `krikbuzz_user` |
| `DATABASE_PASSWORD` | PostgreSQL password | `your_db_password` |
| `FLYWAY_ENABLED` | Toggle Flyway migrations | `true` |
| `APP_CORS_ALLOWED_ORIGINS` | Comma-separated allowed origins | `http://localhost:5173` |

Placeholder keys for future phases (`JWT_SECRET`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `GEMINI_API_KEY`, `GROQ_API_KEY`, `REDIS_URL`) are also listed in `backend/.env.example`.

---

## Local Development Commands

### Frontend
```powershell
cd frontend
npm install
npm run dev
```

Production build check:
```powershell
cd frontend
npm run build
```

### Local PostgreSQL (Docker Compose — Isolated Port 5435)
Create a local gitignored `.env` file in the project root with:
```text
POSTGRES_DB=krikbuzz
POSTGRES_USER=krikbuzz_user
POSTGRES_PASSWORD=<your-strong-local-password>
```
Then start only Krikbuzz Live's isolated PostgreSQL container (`127.0.0.1:5435->5432`, volume `krikbuzz_pg_data`, network `krikbuzz_net`):
```powershell
docker compose up -d postgres
docker compose ps
```

### Backend
Ensure `krikbuzz-postgres` is healthy and environment variables (`DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`) are exported in your shell (Spring Boot does not auto-load `.env` files):

```powershell
cd backend
$env:DATABASE_URL="jdbc:postgresql://localhost:5435/krikbuzz"
$env:DATABASE_USERNAME="krikbuzz_user"
$env:DATABASE_PASSWORD="<your-strong-local-password>"
mvn spring-boot:run
```

Run tests:
```powershell
cd backend
mvn test
```

---

## Local Development URLs

| Service | URL |
|---|---|
| Frontend (Vite) | `http://localhost:5173` |
| Backend API Health | `http://localhost:8080/api/health` |
| Spring Boot Actuator Health | `http://localhost:8080/actuator/health` |
