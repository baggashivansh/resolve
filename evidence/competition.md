# Resolve — Evidence-Backed Consumer Complaints for India

Resolve helps someone reconstruct a delayed merchant refund or incorrect charge from evidence, review each suggested fact, and prepare a complaint package. It tracks what the merchant claimed separately from what the consumer can establish. Resolve does not submit claims.

## Eight lifecycle stages

| Stage | Objective, Codex contribution, decision and observable result | Evidence and limits |
|---|---|---|
| Understand | Used public research and repository inspection to define two India-focused grievances, alternatives, personas and measurable validation goals. | RES-01-001–004; foundation `d3b7601`. Two fictional journeys later passed. Primary interviews are pending. |
| Plan | Compared architectures, then specified a single-origin Spring/Next.js design, owner-scoped REST, PostgreSQL, dependency pins and release gates. | RES-02-001–002; `d3b7601`. Owner approval is recorded. Operational assumptions remain open. |
| Build | Implemented and reviewed private cases, text ingestion, source offsets, deterministic INR handling, manual fact review, complaint draft, ZIP and deletion. | RES-03-001–002, RES-07-002/004/005; `95f6e3a`, `f15e82e`. Journal and demo polish were subsequently verified in the working tree. |
| Test | Ran real PostgreSQL, loopback OIDC and Chromium. Corrected a multipart CSRF harness error and insufficient branch coverage using real boundary tests. Two fictional journeys produced 14 correct supported fact candidates with no incorrect or missed supported facts in those fixtures. | RES-05-004, RES-07-001/004/005. Synthetic fixtures are limited and are not human research. |
| Review | Reviewed source, debugged demo CSRF, audited artifacts and dependencies, and used local Sonar and Trivy. A stateless demo CSRF cookie replaced the exemption flagged in review. | RES-05-001–004, RES-07-004; `ee7da9b`. Native Git/JaCoCo is separate from Sonar-native changed-code measurement. |
| Document | Consolidated architecture, API, release commands, judge instructions and honest limitations in README and the canonical evidence. | RES-02-001, RES-07-003/006; `920b753` records closure. Instructions describe a synthetic runner. |
| Ship | Verified the local app and inspected ZIP archives. A PostgreSQL restore with a bad deletion watermark refused startup. Valid replay ran twice and preserved an unrelated case. | RES-07-001–006; `920b753`. No production deployment, provider-backed restore, or public publication was observed. |
| Automate | Authored and locally validated a pinned manual workflow. Manually invoked the repository evidence skill for workflow verification and evidence capture. | RES-08-001; `97b73ec`. GitHub Actions execution is pending. |

The public history is a sanitized derivative of genuine development history. These abbreviated Git references resolve in this publication repository: `d3b7601`, `95f6e3a`, `ee7da9b`, `f15e82e`, `97b73ec`, `920b753`, `c0542dd`, `c138479`. Original identifiers and private evidence records remain in the private development repository.

## Judging index

- **Lifecycle:** Eight stages above, including pending work.
- **Codex capability:** Repository inspection, terminal, implementation, testing, Chromium, debugging, source review, upstream research, Trivy, private Sonar, local Git, and manual skill use.
- **Model and reasoning:** Project-local turn metadata identified `gpt-6.2-sol` with `low` effort for matched historical turns. Actual selection rationales remain UNVERIFIED. Unmatched turns remain UNVERIFIED.
- **Craft:** Journal-enabled verification recorded 22 PostgreSQL integration passes, five Chromium passes, and 96.28% line / 83.44% branch coverage across cases and journal. Sonar recorded A/A/A and no unresolved issues. These are local measurements. The overall internal quality score remains UNVERIFIED.
- **Originality:** The product connects source excerpts and confirmed facts to a transparent export, with fictional refund and charge cases aimed at Indian consumers.

Sanitized task summaries include designing owner-scoped evidence handling, implementing deterministic extraction, fixing verified regressions, rehearsing deletion-aware restoration, and preparing a judge-run release. The records omit private prompts, session exports and raw logs.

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

Use fictional records only. Real provider sign-in, hosted infrastructure, real-data intake, primary participant research and remote CI remain pending.

## Verified synthetic source candidate

On December 11, 2026, an isolated source copy ran the README setup with Java 21, Node 24.24.0/npm 11.21.3, Maven 3.10.0 and disposable PostgreSQL 17.11. Home, Demo, Evidence and the six-fact demo API returned HTTP 200. Shutdown stopped the app, issuer and database. A fresh full check passed 22 PostgreSQL integration tests and five Chromium tests. The cases-and-journal scope measured 96.28% line and 83.44% branch coverage. Production JAR inspection confirmed that test authentication was excluded. The proposed source archive contains neither the JAR nor installed dependencies. RES-07-006 records this verification. Publication and licensing approval are pending.

## Evidence provenance

Evidence IDs are archival labels. The public stage summaries and measured outcomes are reproduced above. Private originals, prompts, model logs, local paths and the original-to-public commit mapping are withheld. Observed low effort is a recorded setting. Actual contemporaneous selection rationale remains UNVERIFIED, including where a retrospective engineering explanation would be plausible.
