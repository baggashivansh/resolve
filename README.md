# Resolve

Resolve is a consumer grievance preparation project for India, initially in English. It will help people turn receipts, messages and payment records into a chronological, evidence-backed case for a delayed merchant refund or incorrect merchant charge.

The first workflow is intended to support private evidence, user-confirmed facts, a missing-evidence checklist, an editable complaint draft, official escalation sources, a reviewed export and follow-up tracking. The consumer decides what to share and submits complaints through the appropriate channel.

## Current status

The local case workspace supports private text evidence, source-linked fact review, a timeline, evidence suggestions, complaint drafting and a previewed ZIP export. The synthetic demo exercises the same extraction, drafting and archive logic without a consumer account. Use synthetic evidence exclusively while the operational release gates and primary user validation remain open.

## Local development

Use Java 21, Node 24.24.0, npm 11.21.3 and a disposable PostgreSQL 17.11 database. Set `SPRING_PROFILES_ACTIVE=local` for the disposable database and supply `RESOLVE_DB_URL`, `RESOLVE_DB_USER` and `RESOLVE_DB_PASSWORD` outside the repository. For a separately authorized OIDC tenant, set `RESOLVE_ORIGIN`, `RESOLVE_OIDC_ISSUER`, `RESOLVE_OIDC_CLIENT_ID` and `RESOLVE_OIDC_CLIENT_SECRET`. Register the exact callback `/login/oauth2/code/resolve` under the configured origin. For local HTTP only, use localhost with the default 127.0.0.1 bind address and set `RESOLVE_SECURE_COOKIE=false`.

```sh
npm --prefix frontend ci --ignore-scripts --strict-peer-deps
npm --prefix frontend run build
./backend/mvnw -f backend/pom.xml -Pquality clean verify
java -jar backend/target/resolve-0.1.0-SNAPSHOT.jar
```

Outside the `local` profile, startup with Flyway requires `RESOLVE_MIGRATION_USER` and `RESOLVE_MIGRATION_PASSWORD` for a role distinct from `RESOLVE_DB_USER`. Grant schema administration to the migration role and only the application’s required data access to the runtime role.

The application serves the home page, case workspace, `/demo/` and `/evidence/` on the same origin. At the default port, open `http://localhost:8080/`. The demo is synthetic and its ZIP is marked for demonstration only. Browser verification uses the test-only loopback issuer. With the disposable database configured, run `npm --prefix frontend exec -- playwright install chromium` and `npm --prefix frontend run test:e2e`. Run the browser suite after the Maven suite completes so the issuer port is free.

## Preparing a case

Add one UTF-8 `.txt` file or paste text. Each attachment is limited to 256 KiB, with at most 10 per case and 16 MiB per account. Use labels such as `Order reference: SAMPLE-100`, `Purchase amount: INR 499.90` and `Purchase date: 2026-11-12`. Ambiguous dates and unsupported layouts require manual entry. Confirm only details supported by your evidence. Correcting a suggestion keeps the rejected original and its source. Deleting an attachment also deletes its source-linked facts.

Review the timeline and preparation checklist, edit the complaint as needed and select evidence to share. Draft edits stay in the current browser view. Preview the selection before downloading. The ZIP contains the complaint, confirmed chronology, index and selected text files. Review the files for sensitive information before sharing. Resolve does not submit the package.

- [Engineering directive](AGENTS.md)
- [Evidence manifest](evidence/manifest.json)
