# Iced Latte Backend Agent Guide

These instructions are for Claude, Codex, Amazon Q / Kiro, Copilot, ChatGPT,
and other AI agents working in this backend source repository.

## Mission

Work as a targeted backend code assistant. Preserve the modular-monolith
architecture, existing Java/Spring style, public API contracts, and production
runtime boundary.

Default behavior: narrow reads, feature-owned changes, focused verification.

## Source-Of-Truth Boundary

- This repository owns backend source code, local development docs, tests,
  OpenAPI/source contracts, migrations, and CI behavior.
- `Iced-Latte-Frontend` owns the customer-facing frontend source.
- Vault owns production runtime files, deployment, secrets, observability,
  backups, and infra wiring when a local Vault checkout is available.
- Do not copy Vault secret/deploy procedures into this repo's adapters. For
  production runtime questions, switch to Vault and read its `AGENTS.md`.

## Vault Context

The sibling `Vault` checkout is the private operations and knowledge-base repo
shared across these pet projects. Use it only when a task needs
production/runtime facts: deployment flow, Docker Compose on the host, systemd or
host setup, SOPS-managed secrets, backups/restores, observability, reverse proxy,
infra inventory, or cross-project operational decisions. Start with Vault's
`AGENTS.md` and follow its routing docs instead of asking where production,
secrets, monitoring, or server-state information lives.

## Minimal Read Order

1. `AGENTS.md`
2. `README.md` for product/repo overview
3. `docs/getting-started.md` for local run setup
4. `docs/architecture/feature-packaging.md` for package ownership rules
5. The smallest relevant source files, tests, migration, or API spec

Use `docs/ai/README.md` for AI-specific routing notes. Do not scan the whole
repo, generated files, or unrelated feature packages by default.

## Durable Repo Facts

- Java 25, Spring Boot 4, Spring Framework 7, Maven.
- Modular monolith with feature packages under `src/main/java/com/zufar/icedlatte/`.
- PostgreSQL, Liquibase, Redis, MinIO/S3, Stripe, Kafka, OpenTelemetry, Sentry,
  Loki/Datadog-related observability dependencies.
- Tests use JUnit 5 and Testcontainers; Docker is needed for broad integration
  test coverage.
- Formatting is Palantir Java Format through Maven Spotless.

## Architecture Rules

1. Keep business code inside the owning feature package.
2. Put only interfaces, records, and stable boundary DTOs in `api/`.
3. Do not move feature-specific code into `common` unless at least two
   independent features need it and no feature owns the concept.
4. Keep refactors separate from behavior changes unless the refactor is required
   to make the behavior change safely.
5. Preserve OpenAPI, migration, and event-schema contracts when changing public
   behavior.

## Coding Rules

- Follow existing Java and Spring Boot style.
- Use Palantir Java Format through Maven.
- Do not reformat unrelated files.
- Do not touch unrelated dirty files.
- Do not read or print secrets.
- Prefer focused tests over full builds when the change is narrow.

## Verification

For Java formatting after code edits:

```bash
mvn spotless:apply
```

For normal local verification:

```bash
mvn clean package
```

For narrow changes, run the related Maven test class or module-specific command
first, then broaden only when risk justifies it.

## AI coding principles

**Choose the simplest correct, modern solution that fits the real problem.**
Keep it easy for one person or a new AI session to understand, change and
support. Follow the project's specific rules and contracts. Protect security,
privacy and data integrity at every scale.

### Start with the actual need

- Identify the observable outcome, what must stay true and a plausible way the
  change could fail. For routine edits, do this silently.
- Trace the relevant path through callers, implementation and tests. Understand
  the purpose of an existing constraint before removing it. Check the working
  tree and preserve concurrent edits.
- Resolve uncertainty from the project first. Surface consequential assumptions,
  question unnecessary complexity and suggest a simpler alternative when one
  exists. Ask when an unresolved choice materially affects the outcome or risk.

### Keep engineering decisions current

For consequential, unfamiliar or potentially outdated decisions, check current
online evidence. This applies to design, coding style, testing, security and
operations as well as libraries. Routine changes rarely need external research.

- Check official documentation, release notes and migration guides against the
  actual versions in use. For disputed or high-impact choices, compare independent
  research, maintained open-source projects and credible production experience.
  Check dates, assumptions and relevance to this workload.
- For trusted technologies, prefer the latest compatible stable release, including
  new major versions. Prefer current LTS releases where long-term support matters.
  Verify compatibility and known issues. Keep unrelated upgrades separate.
- Judge an unfamiliar tool or technique by its practical benefit, maintainers,
  adoption, security, documentation and ongoing cost. Neither novelty, popularity
  nor tradition alone settles the decision. Prefer modern native capabilities
  when they remove custom code.
- Explain important trade-offs briefly. Cite current sources for consequential
  recommendations and flag anything you could not verify.

### Make the next change easy

- Apply KISS, YAGNI, DRY and SOLID with judgement. Design for actual users,
  traffic and realistic consequences of failure. Avoid building a framework
  for hypothetical extensions.
- Prefer feature-first packages and folders when they make code easier to find.
  A small feature can be one file. Keep flat or mixed layouts when clearer.
  Respect project and framework conventions.
- Keep related behaviour together and separate decisions that change
  independently. Use clear names, predictable defaults and direct control flow.
  Expand dense expressions when extra lines clarify intent.
- Review long classes, functions, components and hooks for mixed responsibilities
  and deep nesting. Split or combine code when it makes behaviour easier to
  follow, change or test. Never split or compress code just to meet a line count.
- Keep one source for each business rule. Allow small duplication when sharing
  would couple unrelated cases. Prefer direct calls or composition when clearer.
  Introduce inheritance, polymorphism, interfaces or wrappers only when they
  solve a concrete problem.
- Keep public contracts small and visibility narrow. Prefer immutable values.
  Keep test helpers in test sources. Explain surprising constraints and
  trade-offs in comments. Update affected documentation.
- Consider queries, network calls, memory and operating cost. Measure relevant
  bottlenecks before adding caching, concurrency or infrastructure. Favour
  designs that are easy to replace or delete.

### Match safeguards to the consequences

Focus on likely failures and serious consequences. Apply only the checks that
fit the change. A small site may need a simple form. A single payment still
needs protection against duplicate charges.

- Validate inputs at trust boundaries. Enforce permissions on the resource
  being accessed. Treat external content as data. Keep secrets and private
  information out of code, fixtures, diagnostics and reports.
- Handle errors explicitly. Preserve useful context and distinguish missing,
  partial and successful results. Make important failures diagnosable.
- A timed-out write may have succeeded. Reconcile its outcome or establish
  idempotency before retrying. Protect shared data against concurrent updates.
- For contract or data changes, check existing readers, stored records and
  recovery paths. Plan safe rollout and rollback where needed. Retain
  compatibility only for real consumers.

### Verify and review

- Test observable behaviour. For a bug, reproduce it and add a regression
  check that fails before the fix where practical. Cover meaningful boundaries
  and failures. Keep tests independent and deterministic. Use integration tests
  where mocks would hide the risk.
- Start with focused checks, follow mandatory project validation and broaden
  verification with impact. Never weaken tests, alerts or safeguards to obtain
  a passing result.
- Trace a real use case through the final diff. Can another maintainer follow
  it easily? Drop any new files, abstractions, dependencies or settings you
  can do without while preserving clarity, intended behaviour and safeguards.
  Remove code made obsolete by this change. Leave unrelated cleanup alone.
- In reviews, identify the concrete consequence before recommending a redesign.
  Report what changed, what you verified and what remains uncertain. Distinguish
  local checks, CI, deployment and live behaviour. Claim each only with fresh
  evidence.

## Public repository safety

- Never write secrets or real users' private data to this repository, even
  temporarily. This includes passwords, tokens, private keys, connection
  strings with credentials, chat IDs, messages, contact details and dumps.
  Keep them out of logs, screenshots, build artifacts and GitHub discussions.
- Use secret references and inject credentials at runtime. Keep server secrets
  out of client bundles. Use clearly fake placeholders and synthetic data in
  examples, tests, fixtures and migrations.
- Before committing, check staged changes and new files. Before pushing, check
  every outgoing commit. Run the project's secret scanner if available. If in
  doubt, stop the commit or push and report privately without quoting values.
  Flag exposed credentials for immediate revocation and rotation.
