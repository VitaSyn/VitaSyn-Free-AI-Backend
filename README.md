# VitaSyn Java API

The API runs on Java 17 / Spring Boot and stores users, OTP challenges, and assessment reports in PostgreSQL through JDBC. Flyway applies the schema on startup. The service fails startup if the database or JWT signing secret is missing; it does not use an in-memory fallback or a development signing key.

## Local run

From the `backend` directory, create a private local environment file from the example and edit it:

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
notepad .env
```

The application loads `.env` automatically for local runs. The file is ignored by Git and Docker; do not commit it. Use `KEY=value` lines without `export` or surrounding quotes. Replace the example database URL and credentials with your PostgreSQL or Neon connection details, and replace `JWT_SECRET` with a random value of at least 32 bytes. Neon JDBC URLs should use `sslmode=verify-full`.

Then start the API:

```powershell
mvn spring-boot:run
```

For example, PostgreSQL JDBC URLs look like `jdbc:postgresql://host:5432/database?sslmode=verify-full`. TLS with certificate and hostname validation is required by default (`DB_SSLMODE=verify-full`); a local development database can opt out explicitly with `DB_SSLMODE=disable`. Environment variables take precedence over `.env`. Keep credentials in the ignored `.env` file locally or your deployment's secret manager; never put them in source control.

## Render and Neon

Deploy the repository using the root `render.yaml`. Create a Neon PostgreSQL project, convert its URL to JDBC form (`jdbc:postgresql://<host>/<database>?sslmode=verify-full`), and set `DATABASE_URL`, `DATABASE_USERNAME`, and `DATABASE_PASSWORD` in the Render service environment. TLS certificate and hostname validation are required by default. Generate `JWT_SECRET` with at least 32 cryptographically random bytes. Set `CORS_ORIGINS` to the exact production frontend origin(s), comma-separated.

`pgAdmin` is a database client, not a database host. To connect it to Neon, create a PostgreSQL server entry using Neon's host, database, username and password, and enable SSL with `require`. Do not put Neon credentials in the frontend.

Set `GEMINI_API_KEY` and `GEMINI_MODEL` to enable AI reports. Image verification requires an accessible Ollama service and `OLLAMA_BASE_URL` / `OLLAMA_VISION_MODEL`. Phone OTP requires Twilio credentials; email OTP and password recovery require SMTP credentials (`SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`, and `SMTP_ENABLED=true`). OTP routes return a service-unavailable response when delivery is not configured. Login codes expire after two minutes; password-reset codes expire after five minutes. Failed codes have a five-attempt limit and OTP issuance is throttled.

The frontend's `VITE_API_URL` must be the Render API origin, and that exact frontend origin must be included in `CORS_ORIGINS`. Frontend bearer tokens are kept in per-tab session storage and expire after two hours by default.

The first Flyway migration creates a fresh PostgreSQL schema. Existing MongoDB records are not automatically copied; export/import and a controlled data migration are needed before switching a production frontend to this API.
