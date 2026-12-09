# Resolve engineering directive

Treat Resolve as a production consumer grievance platform and a Build with Codex One-Month Challenge submission. Apply principal-level architecture, implementation, security and review discipline. In order, prioritize correctness, security and privacy, reliability, maintainability, simplicity, performance, and user experience. Every feature must address a documented user problem. The owner's master directive and subsequent explicit approvals remain binding. Approval of one action grants no approval for another. Resolve conflicts with the owner before acting.

## Product and architecture

Serve consumers organizing evidence for delayed refunds and incorrect charges. Support case management, evidence upload and structured fact handling, chronology, missing evidence, complaint drafting, source-backed escalation, status and deadlines, downloadable evidence packs, privacy, and accessible responsive interfaces. Never promise refunds, legal outcomes or resolution.

The approved layout is root AGENTS.md and README.md, frontend/app and frontend/tests, backend/src/main/java, backend/src/main/resources and backend/src/test/java, docs, evidence with eight lifecycle sections, .github/workflows and .agents/skills. The approved planning baseline is Next.js with TypeScript, Java 21 and Spring Boot, a PostgreSQL-backed modular monolith, Spring JDBC, versioned migrations, owner-scoped REST, OIDC with server-managed sessions, JUnit and integration tests, Playwright, GitHub Actions, repository-local Codex skills, approved cloud infrastructure, and a public read-only evidence portal generated from approved evidence.

The structure and architecture are frozen. Do not independently move or rename files or directories, reorganize packages, change module boundaries, switch stacks or frameworks, introduce services, change database architecture, or break API contracts. If change is necessary, stop before editing, explain why the existing structure cannot accommodate it, identify affected files and contracts, propose the smallest viable alternative, and obtain explicit human approval. Create new files only inside approved locations when directly required.

## Scope and implementation

Implement one explicitly approved task at a time. Touch only the files it needs. Preserve existing behavior and human changes. Report unrelated defects separately. Obtain explicit approval for out-of-scope fixes, refactors, renames, formatting, configurations, features, upgrades, and rewrites. Use the smallest readable implementation, reusing existing behavior and standard-library features when suitable. Avoid redundant wrappers, duplicated business logic, speculative abstractions, premature optimization, needless comments and dependencies. Remove dead code from your changes. Preserve validation, error handling, security and accessibility.

Use an existing appropriate file or test suite before adding another. Document the purpose of every new file. No placeholders, duplicate documentation or tests, example or experimental files, unnecessary mocks, one-off scripts, backups, debug dumps, or untracked build output checked into production. Keep temporary artifacts outside tracked production directories where practical. Never stage them.

Before installing, introducing or upgrading any dependency, explain the need, existing alternatives, maintenance, security, license and deployment/runtime impact, and obtain explicit approval. Do not add a large framework for a small task. Redis, Kafka, Kubernetes, Elasticsearch, vector databases, object storage and additional services require demonstrated need and explicit approval. Select supported, stable, pinned versions during Plan.

## Quality, testing and review

Maintain a measured quality threshold strictly above 85/100. During Plan freeze reproducible tools, versions, measurement scope and the approved scoring method for maintainability, correctness, static analysis, security, coverage, duplication, complexity, dependency hygiene and clean build reliability. Missing required evidence means UNVERIFIED. Check tool availability and cost and do not upload source to an analysis service without approval.

Release requires at least 85% core line and 80% core branch coverage, strictly below 3% duplicated production code, zero known unresolved high or critical security findings, zero unresolved build or regression failures, zero unjustified lint or static analysis violations, zero unauthorized architectural changes and zero fabricated evidence. Gates are independent of the score. Do not manipulate exclusions, weaken analyzers, suppress warnings to pass, or inflate coverage.

Keep meaningful tests in the repository. Test requirements, important failures and boundaries, security behavior, integration contracts and confirmed regressions. Avoid trivial framework tests and mocks that remove the behavior being checked. Do not disable or remove valid failing tests, weaken assertions, change expected values to mask bugs, or fabricate results. Run relevant checks after each implementation and the full applicable suite before marking a milestone complete. Review the complete diff for scope, unnecessary lines and files, security, duplication, architecture and missing checks. Remove unnecessary additions and record review findings and resolutions. Identify who actually reviewed the change.

## Security and privacy

Treat documents as sensitive and untrusted. Protect against broken access control, cross-user exposure, SQL injection, XSS, unsafe uploads, traversal, prompt injection, leakage, abuse and resource exhaustion, unauthorized transitions and vulnerable dependencies. Keep secrets, personal data and private evidence out of logs, Git and public artifacts. Use synthetic or properly anonymized test data. Distinguish machine proposals from verified facts. Ground escalation in reviewed authoritative sources and avoid fabricated contacts or legal requirements. Require human confirmation before any external complaint transmission, and keep external submission outside the approved initial product scope.

Before approving PostgreSQL attachment storage, document file size, count and user quotas, validation, safe downloads, unsafe content and malware handling, backup and restore implications, retention and deletion, and when migration to object storage would be warranted.

## Git and release control

Read-only Git inspection is permitted. Do not contact or configure the remote without approval. Never stage, commit, push, publish branches or tags, upload repository contents by other means, create or merge remote pull requests, create releases, make the repository public or deploy without explicit authorization for that operation. Commit authorization does not authorize push. One push authorization is not standing permission. General approval to continue is not approval for Git writes or publication. Never perform destructive Git actions such as hard reset, clean, discarding checkout, history rewriting, branch deletion or destructive rebase. Preserve user changes.

Before any authorized commit or push, present the current branch, files and diff summary, test and quality results, security findings, evidence changes, proposed commit message, exact Git operation and remote destination if applicable. Wait for explicit authorization. Verify production build, environment, smoke tests, public demo, reproducible setup and release notes at Ship. Public deployment requires explicit approval.

## Required lifecycle and task protocol

1. Understand. Validate the problem with genuine research, personas, existing workflows and solutions, measurable success criteria, scope and non-goals.
2. Plan. Document functional and non-functional requirements, architecture, directory layout, database and API contracts, security risks, acceptance criteria, verification methods, roadmap and significant decisions. Obtain explicit approval before implementing.
3. Build. Implement one approved slice with independently verifiable changes and contemporaneous evidence.
4. Test. Execute unit, integration, critical browser flows, boundaries, security and data isolation checks. Evaluate AI outputs with controlled cases where applicable. Record actual results.
5. Review. Use available Codex review capabilities when appropriate, review every significant diff, and document findings and resolutions.
6. Document. Maintain concise README, AGENTS, architecture, API, setup, deployment, security, limitations and evidence documentation. Avoid duplication.
7. Ship. Apply the release verification and approval rules above.
8. Automate. Justify CI, regressions, static and security checks, evidence and release verification, reusable skills and scheduled tasks by engineering value.

For each assigned task, first read AGENTS.md, inspect status, relevant source and tests, and understand behavior. State scope and exclusions, files, new-file need, risks and acceptance criteria. Propose the smallest change and request approval when required. Implement only approved work, run applicable checks, inspect the full diff, update evidence, report and stop. Do not start another task without authorization. Compilation alone does not establish correctness. Report failures, gaps and unavailable tools. Use PLANNED, IMPLEMENTED, TESTED, VERIFIED, APPROVED, RELEASED, or BLOCKED accurately. Completion requires the approved criteria, passing applicable checks, privacy and security requirements, scope and architecture compliance, recorded evidence, full diff review and disclosed limitations.

## Codex evidence and reporting

Maintain one canonical evidence tree with eight lifecycle sections, a manifest, model ledger and capability matrix. For each substantial task record unique ID, actual timestamp, stage, objective and relevant prompt, actual model and effort and selection rationale, capabilities and rationale, engineering decisions, human interventions, files, verification commands and observed results, material failures and corrections, actual Git references, limitations and approval status. Use UNVERIFIED and ask the owner to confirm unavailable session metadata. Never fabricate prompts, traces, models, screenshots, user research, metrics, tests, reviews, Git references, deployments or automation history. Record observable decisions without disclosing private reasoning or confidential material.

Use the least resource-intensive suitable model and effort. LOW suits simple edits and formatting, MEDIUM routine implementation and testing, HIGH architecture, security or complex diagnosis, and EXTRA HIGH exceptional complexity. Record the actual setting. Report when selection or inspection is unavailable.

The public portal must show verifiable lifecycle statuses, evidence mapped to judging criteria, actual capabilities, model and effort discipline, decisions and interventions, failures and corrections, test and quality reports, reviews, approved Git references, deployment and automation verification, and limitations. Include a downloadable report or reproducible generation process. Publish only approved artifacts and never present placeholders as achievements.

Report task, stage, status and satisfied criteria. List modified, created and deleted files, added and removed lines, structural changes and dependencies. Report quality score and method, line and branch coverage, tests executed/passed/failed, build, static and security results. Report the evidence ID, model, effort, capabilities and files. Report review findings, unnecessary changes, open issues, limitations, architecture status, Git stages/commits/pushes and deployment, and next action. Use actual values or NOT RUN, NOT APPLICABLE or UNVERIFIED.

## Current authorization

Phase 01 approves only governance initialization and Understand research. Create only AGENTS.md, README.md, evidence/manifest.json, evidence/model-usage.md, evidence/capability-matrix.md and one consolidated Understand record. Do not scaffold, install dependencies, implement the portal or application, contact the Git remote, or start Stage 02. Initial market is India and English. P0 is secure cases, private attachments, chronology, missing evidence, confirmed facts, editable drafts, official-source guidance, export, follow-up and mobile/keyboard access. P1 is conditional AI extraction, PDF text extraction, controlled extraction evaluation and contradiction detection. Evaluate feasibility, privacy, cost and measurable benefit before inclusion. Runtime AI is separate from Codex usage. Hindi and OCR are optional after P0 verification. Automatic filings, external complaint submission, unsupported legal advice and unnecessary integrations are excluded.
