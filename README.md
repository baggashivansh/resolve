# Resolve

Resolve is a consumer grievance preparation project for India, initially in English. It will help people turn receipts, messages and payment records into a chronological, evidence-backed case for a delayed merchant refund or incorrect merchant charge.

The first workflow is intended to support private evidence, user-confirmed facts, a missing-evidence checklist, an editable complaint draft, official escalation sources, a reviewed export and follow-up tracking. The consumer decides what to share and submits complaints through the appropriate channel.

## Current status

The Stage 02 plan is approved. The local M1 foundation supports signing in, creating and updating private cases, and viewing the public evidence index. Quality and release verification remain open. Stage 01 primary validation is pending.

## Local development

Use Java 21, Node 24.24.0, npm 11.21.3 and a disposable PostgreSQL 17.11 database. Set `SPRING_PROFILES_ACTIVE=local` for the disposable database and supply `RESOLVE_DB_URL`, `RESOLVE_DB_USER` and `RESOLVE_DB_PASSWORD` outside the repository. For a separately authorized OIDC tenant, set `RESOLVE_ORIGIN`, `RESOLVE_OIDC_ISSUER`, `RESOLVE_OIDC_CLIENT_ID` and `RESOLVE_OIDC_CLIENT_SECRET`. Register the exact callback `/login/oauth2/code/resolve` under the configured origin. For local HTTP only, use localhost with the default 127.0.0.1 bind address and set `RESOLVE_SECURE_COOKIE=false`.

```sh
npm --prefix frontend ci --ignore-scripts --strict-peer-deps
npm --prefix frontend run build
./backend/mvnw -f backend/pom.xml -Pquality clean verify
java -jar backend/target/resolve-0.1.0-SNAPSHOT.jar
```

Outside the `local` profile, startup with Flyway requires `RESOLVE_MIGRATION_USER` and `RESOLVE_MIGRATION_PASSWORD` for a role distinct from `RESOLVE_DB_USER`. Grant schema administration to the migration role and only the application’s required data access to the runtime role.

The application serves the home page and `/evidence/` on the same origin. Browser verification uses the test-only loopback issuer. With the disposable database configured, run `npm --prefix frontend exec -- playwright install chromium` and `npm --prefix frontend run test:e2e`. Run the browser suite after the Maven suite completes so the issuer port is free.

- [Engineering directive](AGENTS.md)
- [Evidence manifest](evidence/manifest.json)
