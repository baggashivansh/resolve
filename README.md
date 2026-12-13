<h1 align="center">Resolve</h1>
<p align="center"><strong>Evidence-backed consumer complaints for India.</strong></p>
<p align="center"><em>From scattered evidence to a stronger complaint.</em></p>
<p align="center">Resolve helps consumers organize evidence, verify source-linked facts, reconstruct timelines, and prepare reviewable complaint packets for delayed merchant refunds and incorrect charges.</p>

<p align="center">
  <a href="evidence/competition.md"><img alt="Built with Codex" src="https://img.shields.io/badge/Built_with-Codex-29483e"></a>
  <a href="https://github.com/baggashivansh/resolve/actions/runs/49113064306/attempts/2"><img alt="GitHub Actions verification passed" src="https://img.shields.io/badge/Verification-passed-236c4f"></a>
  <a href="LICENSE"><img alt="Apache 2.0 license" src="https://img.shields.io/badge/License-Apache--2.0-455766"></a>
  <a href="https://github.com/baggashivansh/resolve/releases/tag/v0.1.0-submission-rc.4"><img alt="Published release v0.1.0-submission-rc.4" src="https://img.shields.io/badge/Release-rc.4-455766"></a>
</p>

<p align="center">
  <a href="https://resolve-showcase.pages.dev/">Product Showcase</a> ·
  <a href="https://resolve-showcase.pages.dev/#demo">Watch Demo</a> ·
  <a href="evidence/competition.md">Codex Evidence</a> ·
  <a href="https://github.com/baggashivansh/resolve/releases/tag/v0.1.0-submission-rc.4">Runnable Release</a>
</p>

## Product demonstration

[![Resolve product demonstration thumbnail](https://resolve-showcase.pages.dev/assets/resolve-demo-thumbnail.png)](https://resolve-showcase.pages.dev/#demo)

The three-minute rc.3 walkthrough follows a fictional refund case from raw evidence to a complaint ZIP. The video includes AI-assisted English narration and captions.

**32 passing rc.4 tests in hosted CI** · **96.20% core line / 84.65% core branch coverage locally** · **8 documented lifecycle stages**

## rc.4 release verification

The rc.4 release flags unresolved charge amounts in generated complaints and exports. It also adds instance-local API quotas and a 32 KiB JSON body limit that applies without a declared length. Local verification passed 25 PostgreSQL integration tests, two limiter unit tests, and five Chrome browser tests. Cases and the deletion journal measured 96.20% line and 84.65% branch coverage. Fresh Sonar measurements and the internal aggregate quality score remain UNVERIFIED.

[Download rc.4](https://github.com/baggashivansh/resolve/releases/tag/v0.1.0-submission-rc.4) · [Hosted rc.4 verification](https://github.com/baggashivansh/resolve/actions/runs/49113064306/attempts/2). [Read the rc.4 correction and final verification evidence](evidence/competition.md#rc4-final-security-and-regression-case-study).

## The problem

When a refund stalls or a merchant charge is wrong, receipts, messages, and transaction records rarely tell the story in order. Preparing a complaint means reconciling dates and exact amounts, deciding what each document supports, and finding the records that are still missing.

## How Resolve works

1. **Collect evidence.** Paste text or upload a UTF-8 text file. Deterministic rules extract candidate facts and retain their source excerpts.
2. **Review what the evidence supports.** Confirm or correct candidates, including exact INR amounts. Corrections keep the original candidate and its source available. A merchant’s claim that it initiated a refund does not establish that the money arrived.
3. **Reconstruct the timeline.** Review confirmed events in order, see where dates are uncertain, and check for missing items such as a refund reference or proof of credit.
4. **Prepare the packet.** Edit the generated complaint, select supporting evidence, and preview the ZIP before downloading. The consumer decides what to share.

## Inside the case workspace

### Trace a suggested fact

[![Suggested charge with its INR amount and source excerpt](https://resolve-showcase.pages.dev/assets/source.png)](https://resolve-showcase.pages.dev/assets/source.png)

Review the exact excerpt behind the suggestion before confirming it.

### Reconstruct the timeline

[![Confirmed purchase and cancellation timeline](https://resolve-showcase.pages.dev/assets/timeline.png)](https://resolve-showcase.pages.dev/assets/timeline.png)

See confirmed events, source links, and the remaining evidence gaps together.

### Review the export

[![Complaint draft and selected evidence in the export preview](https://resolve-showcase.pages.dev/assets/preview.png)](https://resolve-showcase.pages.dev/assets/preview.png)

Check the complaint and selected evidence before downloading. [Download the fictional complaint packet](https://resolve-showcase.pages.dev/assets/resolve-fictional-complaint.zip).

## Architecture

```mermaid
flowchart TD
    UI["Browser: Next.js static export and TypeScript"]
    subgraph App["Spring Boot modular monolith"]
        Access["Spring Security: OIDC session and owner-scoped access"]
        Evidence["Text evidence and deterministic extraction"]
        Review["Fact review, timeline and missing evidence"]
        Draft["Complaint generation"]
        Export["Preview-bound ZIP export"]
        Data["Spring JDBC persistence"]
        Delete["Case and account deletion"]
    end
    DB[("PostgreSQL")]
    Journal["Deletion intent journal"]
    UI -->|Same-origin REST| Access
    Access --> Evidence & Review & Draft & Export & Delete
    Evidence --> Review --> Draft --> Export
    Evidence & Review & Export & Delete --> Data
    Data --> DB
    Delete --> Journal
```

Spring Boot serves the static frontend and REST API on one origin. Server-managed OIDC sessions establish identity, and owner-scoped queries enforce access to private cases. A test-only loopback issuer supports the synthetic setup.

Text extraction and complaint generation are deterministic. Monetary values use exact decimals. The export preview binds the current case version, selected evidence, and edited complaint to the ZIP. Durable deletion intent supports replay during restore; provider-backed restoration remains unverified.

### Technology stack

- **Frontend** — Next.js 16.5.1 static export, React, TypeScript and CSS.
- **Backend and persistence** — Java 21, Spring Boot 4.2.0, Spring JDBC, PostgreSQL and Flyway.
- **Authentication** — Spring Security, OIDC authorization code flow, server-managed sessions and CSRF protection.
- **Testing and quality** — JUnit, PostgreSQL integration tests, Playwright/Chromium, JaCoCo, ESLint, TypeScript checks, SonarQube and Trivy.
- **Automation and showcase** — GitHub Actions, repository-local Codex evidence skill, and Cloudflare Pages for the static presentation.

## Built with Codex

**Understand → Plan → Build → Test → Review → Document → Ship → Automate**

Codex helped inspect the repository and research the problem, turn requirements into scoped implementation and tests, debug browser and backend failures, review code and scan artifacts, document a reproducible release, and automate verification. The evidence skill helped record observed results and gaps.

- **Multipart CSRF test harness** — Matched the test request to the browser’s multipart and CSRF-header contract while keeping the security assertions.
- **Clean-copy release verification** — Ran the published setup from isolated source with fresh caches and checked startup, the synthetic workflow, packaging, and shutdown.
- **Hosted GitHub Actions** — Turned the locally validated, pinned workflow into a successful run against the approved release revision.

[Read the lifecycle evidence, case studies, and observed model metadata](evidence/competition.md#how-i-used-codex).

## Engineering verification

- **Hosted rc.4 verification:** 25 PostgreSQL integration tests, two limiter unit tests, and five Playwright tests passed. Coverage gates, packaging, distribution inspection, and scoped scans passed. [Verify Resolve attempt 2](https://github.com/baggashivansh/resolve/actions/runs/49113064306/attempts/2).
- **Hosted rc.3 verification:** 22 PostgreSQL integration tests and five Chromium tests passed, along with configured coverage gates, production artifact inspection, and scoped secret and dependency scans. [Verify Resolve run #1](https://github.com/baggashivansh/resolve/actions/runs/48778008117).
- **Historical rc.3 local measurements:** JaCoCo measured 96.28% line and 83.44% branch coverage across cases and the deletion journal. Separate whole-code Sonar analysis recorded A/A/A for maintainability, reliability, and security, with 0.0% production duplication.
- **Open measurements:** Sonar-native changed-code attribution and the aggregate internal engineering quality score remain **UNVERIFIED**.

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

## Security and limitations

Use fictional data only. The public Cloudflare Pages site is a static showcase. It runs no Resolve backend and accepts no consumer records. There is no verified production deployment or automatic complaint submission. Production authentication and ingress verification, provider-backed restoration, and primary participant research remain open.

## Repository guide

```text
frontend/app/           Static pages and case workspace
frontend/tests/         Playwright browser tests
backend/src/main/      Spring application, configuration and migrations
backend/src/test/      Integration tests and test-only launcher
evidence/              Competition evidence and manifest
.github/workflows/     Hosted verification workflow
.agents/skills/        Reusable Codex evidence skill
```

[Engineering directive](AGENTS.md) · [Competition evidence](evidence/competition.md) · [Verification workflow](.github/workflows/verify.yml) · [Codex evidence skill](.agents/skills/resolve-evidence/SKILL.md) · [Runnable release](https://github.com/baggashivansh/resolve/releases/tag/v0.1.0-submission-rc.4)

Built by Shivansh Bagga for the Build with Codex One-Month Challenge. Released under the [Apache-2.0 license](LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md).
