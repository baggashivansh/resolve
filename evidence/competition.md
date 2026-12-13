# Resolve — Evidence-Backed Consumer Complaints for India

Resolve helps someone reconstruct a delayed merchant refund or incorrect charge from evidence, review each suggested fact, and prepare a complaint package. It tracks what the merchant claimed separately from what the consumer can establish. Resolve does not submit claims.

## Eight lifecycle stages

| Stage | What I completed with Codex | Evidence and limits |
|---|---|---|
| Understand | Researched Indian refund and incorrect-charge workflows and evaluated two fictional grievances. The fixtures yielded 14 correct supported fact candidates with zero incorrect or missed supported facts. | RES-01-001–004, RES-07-001. [Synthetic browser scenarios](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/frontend/tests/resolve.spec.ts). Primary participant research remains pending. |
| Plan | Approved a single-origin Spring/Next.js architecture, owner-scoped REST contracts, PostgreSQL persistence, security boundaries and coverage gates. | RES-02-001–002. [Architecture and API summary](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/README.md), [engineering gates](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/AGENTS.md). |
| Build | Built evidence upload, source-linked fact review, exact INR handling, editable complaints and ZIP export. Added owner-scoped deletion and a durable deletion journal. | RES-03-001–002, RES-07-002/004/005. [Evidence and export commit](https://github.com/baggashivansh/resolve/commit/95f6e3a3811ac25d8d2be5623f61bce5e762cca31dbe7ece20a99cddd2a49e10), [deletion journal commit](https://github.com/baggashivansh/resolve/commit/c0542dd71a35abf703c7c21a81714fe8cd12ee5a801de760c438a827d84ee2fa). |
| Test | Fixed the multipart CSRF test harness and exercised the real browser upload. Hosted CI passed 22 PostgreSQL integration tests and five Chromium tests. | RES-05-004. [Upload regression](https://github.com/baggashivansh/resolve/blob/95f6e3a3811ac25d8d2be5623f61bce5e762cca31dbe7ece20a99cddd2a49e10/backend/src/test/java/in/resolve/cases/CaseApiIT.java), [CI job](https://github.com/baggashivansh/resolve/actions/runs/48778008117/job/149958839026). |
| Review | Replaced the demo CSRF exemption with stateless cookie protection. The final local production Sonar scan recorded A/A/A, 0.0% duplication and zero unresolved issues. Hosted scoped secret and dependency scans passed. | RES-05-004, RES-07-004. [Reviewed demo security configuration](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/backend/src/main/java/in/resolve/identity/SecurityConfig.java), [CI scan results](https://github.com/baggashivansh/resolve/actions/runs/48778008117/job/149958839026). Sonar-native changed-code attribution remains unverified. |
| Document | Documented the synthetic judge setup, shutdown, engineering rules and verification limits. | RES-02-001, RES-07-003/006. [README](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/README.md#run-the-synthetic-judge-demo), [AGENTS.md](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/AGENTS.md), [rc.3 evidence snapshot](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/evidence/competition.md). |
| Ship | Ran the judge setup from an isolated source copy and verified shutdown. Published rc.3 with the approved Apache-2.0 license and source notices. | RES-07-006. [Runnable source release](https://github.com/baggashivansh/resolve/releases/tag/v0.1.0-submission-rc.3), [license](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/LICENSE), [source notices](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/THIRD_PARTY_NOTICES.md). |
| Automate | Exercised the evidence skill during local workflow validation. The pinned workflow later completed on GitHub Actions. | RES-08-001. [Workflow](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/.github/workflows/verify.yml), [skill](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/.agents/skills/resolve-evidence/SKILL.md), [successful run](https://github.com/baggashivansh/resolve/actions/runs/48778008117). |

The public Git history is a sanitized derivative of genuine development history. The links below point to public commits, checked-in checks or hosted results. Historical evidence IDs identify the underlying records. Raw private sessions and provenance mappings remain private.

## How I used Codex

### 1. Fixing the multipart CSRF test harness

- **Objective.** I wanted a regression test that exercised the authenticated upload contract used by the browser.
- **Sanitized original prompt excerpt.** “Use existing test suites wherever practical.” “Do not manipulate tests or metrics.”
- **Codex and my decision.** I authorized integrated local verification and targeted corrections. Codex compared the failing test setup with the browser upload contract. The first tests used an incompatible multipart representation and put the CSRF token in form fields. Codex changed the suite to attach the file as a multipart file and send the token in the header. The integration test retained its HTTP 201 and version assertions, and Chromium exercised the real upload path. The correction therefore preserved the security contract and the assertions that verified it.
- **Observable result.** The initial multipart tests failed. The corrected local run passed 17 PostgreSQL integration tests and four Chromium tests.
- **Model:** `gpt-6.2-sol`. **Reasoning effort:** `low`. **Selection rationale:** UNVERIFIED. Evidence ID RES-05-004, matched in the historical model ledger.
- **Direct proof.** [Public implementation commit](https://github.com/baggashivansh/resolve/commit/95f6e3a3811ac25d8d2be5623f61bce5e762cca31dbe7ece20a99cddd2a49e10), [integration regression](https://github.com/baggashivansh/resolve/blob/95f6e3a3811ac25d8d2be5623f61bce5e762cca31dbe7ece20a99cddd2a49e10/backend/src/test/java/in/resolve/cases/CaseApiIT.java), [browser suite](https://github.com/baggashivansh/resolve/blob/95f6e3a3811ac25d8d2be5623f61bce5e762cca31dbe7ece20a99cddd2a49e10/frontend/tests/resolve.spec.ts).

### 2. Verifying a clean-copy source release

- **Objective.** I wanted judges to be able to start the demo from the release files alone. A build in the development tree could silently depend on untracked inputs or warm caches.
- **Sanitized original prompt excerpt.** “Verify the release from an isolated clean copy of the intended release files.”
- **Codex and my decision.** I chose a runnable synthetic source release so judges could use the demo without production hosting or owner credentials. Codex isolated the versioned source projection, used fresh npm and Maven caches, and followed the README with Java 21, Node 24.24.0, npm 11.21.3 and disposable PostgreSQL 17.11. It checked loopback binding for the app, database and test issuer, inspected the production JAR for test-authentication components, and verified Ctrl+C cleanup.
- **Observable result.** Home, Demo, Evidence and the six-fact synthetic API returned HTTP 200. All 22 PostgreSQL tests and five Chromium tests passed. JaCoCo measured 96.28% line and 83.44% branch coverage across cases and the deletion journal. The app, issuer and database stopped cleanly. This was the December 11 clean-copy check before the licensing finalization. The subsequent rc.3 publication added the approved source license and notices, and its uploaded archive matched the approved digest.
- **Model:** `gpt-6.2-sol`. **Reasoning effort:** `low`. **Selection rationale:** UNVERIFIED. Evidence ID RES-07-006.
- **Direct proof.** [Clean-copy candidate commit](https://github.com/baggashivansh/resolve/commit/986dba839242f379045dcb7baf6e245e1b55ddb3aa85d77f74aa4d92d996083a), [README judge setup](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/README.md#run-the-synthetic-judge-demo), [published rc.3](https://github.com/baggashivansh/resolve/releases/tag/v0.1.0-submission-rc.3).

### 3. Turning local verification into a hosted CI run

- **Objective.** I wanted another environment to verify the checkout, tests, packaged runtime and scoped security checks at an exact revision.
- **Sanitized original prompt excerpt.** “Verify workflow syntax and configuration locally.” “Validate the skill using an actual local engineering task.”
- **Codex and my decision.** I approved the local workflow and reusable skill first, then separately authorized one private GitHub Actions run on the approved sanitized revision. Codex pinned the actions, PostgreSQL image and verification tooling. The workflow uses manual dispatch on `main`, read-only contents permission and no persisted checkout credentials. Codex parsed the YAML with Ruby, checked the trigger, permissions and pins, and syntax-checked four Bash blocks. It manually applied the evidence skill to those checks and recorded results in the canonical entry, manifest and model ledger. The hosted run supplied execution evidence beyond those local checks.
- **Observable result.** **Verify Resolve** run **#1** (ID **48778008117**) completed successfully on December 11, 2026, via `workflow_dispatch` on `main` at `618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd`. Checkout, toolchain and evidence checks, build, distribution and runtime inspection, scoped source and dependency scans, and container shutdown passed. Logs show 22 PostgreSQL integration tests with zero failures, errors or skips, five Chromium passes and passing configured JaCoCo thresholds. Sonar and the separate local cases-plus-journal coverage measurement were outside the hosted workflow.
- **Model:** `gpt-6.2-sol`. **Reasoning effort:** `low`. **Selection rationale:** UNVERIFIED. Evidence ID RES-08-001 covers workflow authoring and local skill use. The separately matched publication turn also recorded `gpt-6.2-sol` at `low` effort. Its selection rationale is UNVERIFIED.
- **Direct proof.** [Workflow at the verified revision](https://github.com/baggashivansh/resolve/blob/618ff8e450be0942148e0d682451b1a61daaa80a640ac81b0099c6aea150f7bd/.github/workflows/verify.yml), [workflow and skill commit](https://github.com/baggashivansh/resolve/commit/97b73ece775a10d2954bd49cb71bcbcabda7f77b01bcb490e0f8ac762c102a52), [successful hosted run](https://github.com/baggashivansh/resolve/actions/runs/48778008117).

## Judging index

- **Lifecycle:** Eight stages above, including pending work.
- **Codex capability:** Repository inspection, terminal, implementation, testing, Chromium, debugging, source review, upstream research, Trivy, private Sonar, local Git, and manual skill use.
- **Model and reasoning:** Project-local turn metadata identified `gpt-6.2-sol` with `low` effort for matched historical turns. Actual selection rationales remain UNVERIFIED. Unmatched turns remain UNVERIFIED.
- **Craft:** Journal-enabled verification recorded 22 PostgreSQL integration passes, five Chromium passes, and 96.28% line / 83.44% branch coverage across cases and journal. Sonar recorded A/A/A and no unresolved issues. These are local measurements. The overall internal quality score remains UNVERIFIED.
- **Originality:** The product connects source excerpts and confirmed facts to a transparent export, with fictional refund and charge cases aimed at Indian consumers.

Documentation update metadata (December 12, 2026) — model identifier recorded as `codex-auto-review`, reasoning effort `low`, selection rationale UNVERIFIED. The runtime context does not identify the underlying model.

## Three-minute walkthrough

- **0:00–0:25:** Show the refund problem on Home. Point out the anonymous sample, then open the fictional private workspace using the README instructions.
- **0:25–1:15:** Create a delayed-refund case. Paste the fixture below. Show suggested amounts and dates visibly linked to exact source excerpts. Confirm the order, purchase date and amount, then correct the merchant response.
- **1:15–2:00:** Show the timeline, missing refund reference and missing proof of credit. A merchant saying a refund was issued is a claim. Show the draft and edit one line.
- **2:00–3:00:** Select the evidence, preview and download the ZIP, and show the complaint, chronology, source and index. Close on the evidence page and explain the local privacy and restore tests and the remaining release limits.

```text
Order reference: JUDGE-FICTIONAL-101
Purchase date: 2026-11-12
Cancellation date: 2026-11-13
Purchase amount: INR 499.90
Merchant response: Checking the refund status
Refund issued: Merchant says it issued the refund
```

## Product demonstration evidence

**RES-DEMO-001 · Document, Ship and Automate · December 12, 2026.** I requested a three-minute judge walkthrough using fictional evidence and the existing product. I kept the feature freeze and required separate approval for uploads or deployment. The public evidence baseline for the demonstration is [the approved documentation commit](https://github.com/baggashivansh/resolve/commit/2d064ec8448aa83c85279c760478078e82eb73e97438322b07c08f98d6da1441).

- **Document.** Codex used Playwright with installed Chrome to capture a real synthetic refund case and public GitHub pages. It assembled selected shots with local macOS speech synthesis, captions and AVFoundation. The 180-second master is 1920 × 1080 at 30 fps.
- **Ship.** The browser created a fictional case, pasted evidence, confirmed and corrected source-linked facts, reviewed the timeline and missing evidence, edited the complaint and downloaded an actual Resolve ZIP. Verification included decoding the exported video, inspecting frames across the timeline, decoding the audio without sample clipping and testing ZIP integrity. The packet contains a complaint, chronology, selected evidence and index.
- **Automate.** Playwright drove the case workflow and captured real screens. Local tooling timed the narration and assembled the MP4. Resolve, the test issuer and disposable PostgreSQL ran on loopback and were shut down after capture. No hosted automation run is claimed for media production.

**Model:** UNVERIFIED. **Reasoning effort:** UNVERIFIED. **Selection rationale:** UNVERIFIED. Artifact inventory includes the MP4, caption file, transcript, thumbnail, product screenshots and fictional complaint packet. The owner authorized publication of the static presentation on Cloudflare Pages. This synthetic demonstration does not establish independent participant findings.

Anonymous verification matched the homepage and all eight assets to the approved local package. Signed-out Chrome checks at 1440, 390 and 320 pixels confirmed 180-second 1080p video playback, decoded narration, all 29 caption cues, screenshot rendering and a byte-identical complaint ZIP. No console errors were observed.

- [Static product showcase and narrated walkthrough](https://resolve-showcase.pages.dev/#demo)
- [English captions](https://resolve-showcase.pages.dev/assets/resolve-demo.vtt)
- [Fictional complaint packet exported by Resolve](https://resolve-showcase.pages.dev/assets/resolve-fictional-complaint.zip)

## Published release and remaining limits

The public [rc.3 release](https://github.com/baggashivansh/resolve/releases/tag/v0.1.0-submission-rc.3) contains a 51-file synthetic source archive with the approved Apache-2.0 license and applicable source notices. The uploaded and anonymously downloaded archive matched SHA-256 `a59b94df7256305bbf9bf4093093e2b1ca06de7b64e27380899c4d41b432da4b`. The source archive excludes the built JAR and installed dependencies.

Use fictional records only. Production deployment, real consumer data intake, production Auth0 and ingress verification, and provider-backed restoration remain open. Primary participant research remains pending. Overall internal engineering quality and Sonar-native changed-code attribution remain UNVERIFIED.

## rc.4 final security and regression case study

**RES-05-005 · Build, Test, Review and Ship · December 13, 2026 IST.** The owner approved a targeted correction after a simulated incorrect-charge reviewer reproduced a financial discrepancy. The checklist identified two different payments, but the draft presented both as ordinary reviewed details. A new integration regression failed with INR 1,299.00 and INR 1,499.00 in the unqualified draft. The fix reused the checklist’s conflicting fact IDs, retained both values and their provenance, and moved them into an unresolved amount section in the generated complaint, preview and ZIP. Editable drafts remain supported.

Codex added thread-safe fixed windows keyed by the signed-in account or the demo socket peer. Each of six buckets is bounded to 4,096 live identities. At capacity new identities get HTTP 429 with Retry-After, and already-admitted identities keep their own quota. Origin, CSRF and authorization still run before quota admission. The demo ignores client forwarding headers. A server-side byte limit supplements the declared-length check. The final regression sends real HTTP/1.1 requests with no declared body length: valid JSON returns 200, an ordinary invalid fixture selection returns 422, and the padded invalid selection returns 413 with request_too_large before business validation.

The original 10-request upload and export defaults interrupted legitimate verification sequences. Uploads now have 20 requests per minute and preview/export share 15. Case details and refreshes share the 120-request read budget. The other budgets are 30 per minute for the demo and ordinary mutations and 10 for case creation. No distributed limiter, proxy trust configuration or ingress control was added.

The final clean source build passed 25 PostgreSQL integration tests, two limiter unit tests and five Playwright tests using installed Chrome. ESLint, TypeScript, static export, Maven packaging and configured JaCoCo gates passed. Cases measured 97.60% line and 87.94% branch. Cases plus deletion journal measured 96.20% and 84.65%. Full Java measured 93.23% and 79.28%. The JAR matched 42 static files, contained 68 verified runtime libraries, and excluded test authentication and builder dependencies. Scoped checks found zero source secrets, zero npm audit findings and zero high or critical results in the packaged Java inventory. Fresh Sonar, duplication, and aggregate quality remain UNVERIFIED.

Both final synthetic browser journeys completed. The refund ZIP retained the exact amount, original evidence bytes and merchant-claim attribution. The incorrect-charge flow retained both disputed amounts and the warning, exported only selected evidence, and removed source-linked amounts when their attachment was deleted. Owner isolation remains covered by PostgreSQL integration tests with separate synthetic subjects. The browser journeys are AI-simulated. Primary human research remains pending.

The resumed hardening session displayed `codex-auto-review` with `low` reasoning effort. The underlying model is UNVERIFIED. The owner's request for high effort cited financial accuracy, authentication, authorization, abuse prevention, concurrency, resource management and cross-layer risk. That rationale describes the owner's selection request. The execution record supports the observed low setting. The measurements above are local rc.4 results. The existing video records rc.3. The video still has a seeking limitation. Production Auth0, provider-backed restore, ingress and real-data use remain unverified.


### Published rc.4 verification

The first hosted attempt stopped at Maven Wrapper download. The single authorized rerun passed on `fab465f0db67441ff334fb4a3e96e1dd285403588f433285d14ed65d00b29604`: 25 PostgreSQL integration tests, two limiter unit tests, and five browser tests. Packaging, configured coverage gates, distribution inspection, and scoped security scans passed. Sonar ratings, duplication, changed-code attribution and the internal aggregate remain UNVERIFIED for rc.4. [Hosted attempt 2](https://github.com/baggashivansh/resolve/actions/runs/49113064306/attempts/2).

The anonymously downloaded [rc.4 source archive](https://github.com/baggashivansh/resolve/releases/tag/v0.1.0-submission-rc.4) matched SHA-256 `7a9059083e1927a6dd39eaf22812b72d07efcc5f2e8d8238058d08e27cbd9412`. The rc.3 archive and run remain historical evidence.
