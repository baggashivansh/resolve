# Resolve

Resolve helps people in India prepare evidence-backed complaints about delayed merchant refunds and incorrect charges. It links suggested facts to their sources, organizes confirmed details into a timeline, and exports a reviewable complaint packet. The consumer decides what to share.

## Product demonstration

The three-minute walkthrough follows a fictional refund case from pasted evidence and source-linked review to an editable complaint and downloadable ZIP. The footage uses the running application and includes AI-assisted narration and captions.

[![Resolve three-minute product walkthrough](https://resolve-showcase.pages.dev/assets/resolve-demo-thumbnail.png)](https://resolve-showcase.pages.dev/#demo)

- [Watch the three-minute walkthrough](https://resolve-showcase.pages.dev/#demo)
- [Source-linked fact review](https://resolve-showcase.pages.dev/assets/source.png) · [Confirmed timeline](https://resolve-showcase.pages.dev/assets/timeline.png) · [Export preview](https://resolve-showcase.pages.dev/assets/preview.png)
- [Download the fictional complaint packet](https://resolve-showcase.pages.dev/assets/resolve-fictional-complaint.zip)
- [Read the walkthrough and Codex evidence](evidence/competition.md#three-minute-walkthrough)
- [Run the existing synthetic source release](https://github.com/baggashivansh/resolve/releases/tag/v0.1.0-submission-rc.3)
- [See the successful release verification run](https://github.com/baggashivansh/resolve/actions/runs/48778008117)

## Current status

The local case workspace supports private text evidence, source-linked fact review, a timeline, evidence suggestions, complaint drafting and a previewed ZIP export. The synthetic demo exercises the same extraction, drafting and archive logic without a consumer account. Use synthetic evidence exclusively while the operational release gates and primary user validation remain open.

## Run the synthetic judge demo

Prerequisites: Java 21, Node 24.24.0 with npm 11.21.3, PostgreSQL 17.11 client and server tools, Bash, OpenSSL, and access to npm and Maven artifact registries on the first build. Run from the extracted source root. Ports 55433, 18080, and 18081 must be free. PostgreSQL is initialized as the current non-root OS user. This setup uses fictional data and a loopback-only test issuer.

```bash
(
  set -euo pipefail
  test "$(node --version)" = v24.24.0
  test "$(npm --version)" = 11.21.3
  npm --prefix frontend ci --ignore-scripts --strict-peer-deps
  NEXT_TELEMETRY_DISABLED=1 npm --prefix frontend run build
  judge_dir="$(mktemp -d "${TMPDIR:-/tmp}/resolve-judge.XXXXXX")"
  initdb -D "$judge_dir/db" --auth-local=peer --auth-host=scram-sha-256 --no-locale --encoding=UTF8
  pg_ctl -D "$judge_dir/db" -l "$judge_dir/postgres.log" -o "-h 127.0.0.1 -p 55433 -k '$judge_dir' -c shared_buffers=32MB -c max_connections=16" -w start
  trap 'pg_ctl -D "$judge_dir/db" -m fast -w stop' EXIT
  mkdir -m 700 "$judge_dir/journal"
  export RESOLVE_DB_USER="$(id -un)" RESOLVE_DB_PASSWORD="$(openssl rand -hex 24)"
  export RESOLVE_DB_URL=jdbc:postgresql://127.0.0.1:55433/resolve_judge SPRING_PROFILES_ACTIVE=local
  export RESOLVE_BIND_ADDRESS=127.0.0.1 RESOLVE_RETENTION_ENABLED=false
  export RESOLVE_DELETION_DIRECTORY="$judge_dir/journal"
  createdb -h "$judge_dir" -p 55433 resolve_judge
  printf "ALTER ROLE CURRENT_USER PASSWORD '%s';\n" "$RESOLVE_DB_PASSWORD" |
    psql -X -h "$judge_dir" -p 55433 -d resolve_judge -q -v ON_ERROR_STOP=1
  ./backend/mvnw -B -ntp -f backend/pom.xml test-compile spring-boot:test-run -Dspring-boot.run.main-class=testsupport.BrowserLauncher
)
```

Open [Home](http://localhost:18080/), the [anonymous demo](http://localhost:18080/demo/), or [Engineering Evidence](http://localhost:18080/evidence/). The optional private synthetic workspace uses `synthetic-shopper` and `synthetic-local-only` on the local demo sign-in screen. No Auth0 tenant or owner credentials are needed. Press Ctrl+C in the launcher terminal to stop the app and issuer and run the PostgreSQL cleanup trap. If interrupted before cleanup, stop the exact disposable cluster with `pg_ctl -D "<judge_dir>/db" -m fast -w stop`.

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
- [Competition evidence](evidence/competition.md)
